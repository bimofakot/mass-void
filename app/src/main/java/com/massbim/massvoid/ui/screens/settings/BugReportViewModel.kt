package com.massbim.massvoid.ui.screens.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.massbim.core.common.crash.CrashRecoveryManager
import com.massbim.core.network.report.BugReportConfig
import com.massbim.core.network.report.BugReportEmailIntentFactory
import com.massbim.core.network.report.BugReportRepository
import com.massbim.core.network.report.BugReportSubmissionRequest
import com.massbim.core.network.report.BugReportSubmitOutcome
import com.massbim.core.network.report.BugReportValidationResult
import com.massbim.core.network.report.CompressedBugAttachment
import com.massbim.core.ui.report.BugReportAttachmentItem
import com.massbim.core.ui.report.BugReportCategoryOption
import com.massbim.core.ui.report.BugReportFormState
import com.massbim.massvoid.BuildConfig
import com.massbim.massvoid.R
import com.massbim.massvoid.core.util.LocaleFormatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private val DEFAULT_CATEGORIES = listOf(
    BugReportCategoryOption(id = "bug", label = "Bug / Error"),
    BugReportCategoryOption(id = "ui", label = "Tampilan & UI"),
    BugReportCategoryOption(id = "performance", label = "Performa"),
    BugReportCategoryOption(id = "suggestion", label = "Saran Fitur"),
    BugReportCategoryOption(id = "other", label = "Lainnya"),
)

class BugReportViewModel(
    private val appContext: Context,
) : ViewModel() {

    private val config = BugReportConfig(
        appName = "MassVoid",
        fileProviderAuthority = "${appContext.packageName}.fileprovider",
    )

    private val repository = BugReportRepository(
        context = appContext,
        config = config,
    )

    private val compressedAttachments = mutableListOf<CompressedBugAttachment>()
    private var pendingCrashLogText: String = ""
    private var cooldownJob: Job? = null
    private var lastSubmitAtMillis: Long = 0L

    private val _uiState = MutableStateFlow(
        BugReportFormState(
            categories = DEFAULT_CATEGORIES,
            selectedCategoryId = DEFAULT_CATEGORIES.first().id,
            message = "",
            replyEmail = "",
            minWords = BugReportRepository.MIN_WORDS,
            wordCount = 0,
            maxAttachments = BugReportRepository.MAX_IMAGES,
            attachments = emptyList(),
            includeDiagnostics = true,
            hasPendingCrashReport = false,
            includeCrashLog = false,
            isCompressingImages = false,
            isSubmitting = false,
            cooldownRemainingSec = 0,
            successMessage = null,
            errorMessage = null,
            showEmailFallback = false,
        ),
    )
    val uiState: StateFlow<BugReportFormState> = _uiState.asStateFlow()

    init {
        refreshPendingCrashReport()
    }

    fun refreshPendingCrashReport() {
        viewModelScope.launch(Dispatchers.IO) {
            val report = CrashRecoveryManager.readPendingCrashReport(appContext.filesDir)
            val summary = report?.summaryText?.trim().orEmpty()
            pendingCrashLogText = summary
            val hasReport = summary.isNotEmpty()
            _uiState.update { current ->
                current.copy(
                    hasPendingCrashReport = hasReport,
                    includeCrashLog = if (hasReport) current.includeCrashLog else false,
                )
            }
        }
    }

    fun onCategorySelected(categoryId: String) {
        _uiState.update { it.copy(selectedCategoryId = categoryId, errorMessage = null) }
    }

    fun onMessageChange(message: String) {
        val count = BugReportRepository.countWords(message)
        _uiState.update {
            it.copy(
                message = message,
                wordCount = count,
                errorMessage = null,
                successMessage = null,
            )
        }
    }

    fun onReplyEmailChange(replyEmail: String) {
        _uiState.update {
            it.copy(
                replyEmail = replyEmail,
                errorMessage = null,
                successMessage = null,
            )
        }
    }

    fun onIncludeDiagnosticsChange(include: Boolean) {
        _uiState.update { it.copy(includeDiagnostics = include) }
    }

    fun onIncludeCrashLogChange(include: Boolean) {
        _uiState.update {
            it.copy(includeCrashLog = include && it.hasPendingCrashReport)
        }
    }

    fun addPhotoUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val remainingSlots = BugReportRepository.MAX_IMAGES - compressedAttachments.size
        if (remainingSlots <= 0) {
            _uiState.update {
                it.copy(
                    errorMessage = appContext.getString(
                        R.string.bug_report_max_attachments,
                        BugReportRepository.MAX_IMAGES,
                    ),
                )
            }
            return
        }

        val targetUris = uris.take(remainingSlots)
        viewModelScope.launch {
            _uiState.update { it.copy(isCompressingImages = true, errorMessage = null) }
            var failedCount = 0
            for (uri in targetUris) {
                val hint = resolveDisplayName(uri)
                val compressed = runCatching {
                    repository.compressUriAttachment(appContext, uri, hint)
                }.getOrNull()
                if (compressed != null) {
                    val _ = compressedAttachments.add(compressed)
                } else {
                    failedCount++
                }
            }
            val uiItems = compressedAttachments.map { it.toUiItem() }
            _uiState.update { current ->
                current.copy(
                    attachments = uiItems,
                    isCompressingImages = false,
                    errorMessage = if (failedCount > 0) {
                        appContext.getString(R.string.bug_report_attach_failed)
                    } else {
                        null
                    },
                )
            }
        }
    }

    fun removeAttachment(attachmentId: String) {
        val removed = compressedAttachments.filter { it.id == attachmentId }
        if (removed.isEmpty()) return
        val _ = compressedAttachments.removeAll(removed)
        repository.cleanupAttachments(removed)
        _uiState.update { current ->
            current.copy(
                attachments = compressedAttachments.map { it.toUiItem() },
                errorMessage = null,
            )
        }
    }

    fun submitReport() {
        val current = _uiState.value
        if (current.isSubmitting || current.isCompressingImages) return

        val remainingCooldown = BugReportRepository.calculateRemainingCooldownSec(
            lastSentAtMillis = lastSubmitAtMillis,
            nowMillis = System.currentTimeMillis(),
        )
        if (remainingCooldown > 0) {
            _uiState.update { it.copy(cooldownRemainingSec = remainingCooldown) }
            startCooldownTimer()
            return
        }

        val validation = BugReportRepository.validateReportInput(
            message = current.message,
            replyEmail = current.replyEmail,
            attachmentCount = compressedAttachments.size,
        )
        if (validation is BugReportValidationResult.Invalid) {
            _uiState.update {
                it.copy(
                    errorMessage = validation.message,
                    showEmailFallback = false,
                )
            }
            return
        }

        val request = buildSubmissionRequest(current)
        val includedCrashLog = request.includeCrashLog && !request.crashLogText.isNullOrBlank()

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSubmitting = true,
                    errorMessage = null,
                    successMessage = null,
                    showEmailFallback = false,
                )
            }

            val outcome = repository.submitReport(request)
            when (outcome) {
                is BugReportSubmitOutcome.Sent -> {
                    lastSubmitAtMillis = System.currentTimeMillis()
                    val oldAttachments = compressedAttachments.toList()
                    compressedAttachments.clear()
                    withContext(Dispatchers.IO) {
                        repository.cleanupAttachments(oldAttachments)
                        if (includedCrashLog) {
                            CrashRecoveryManager.clearPendingCrashReport(appContext.filesDir)
                        }
                    }
                    if (includedCrashLog) {
                        pendingCrashLogText = ""
                    }
                    val successText = outcome.serverMessage.ifBlank {
                        appContext.getString(R.string.bug_report_sent_success)
                    }
                    _uiState.update { state ->
                        state.copy(
                            message = "",
                            wordCount = 0,
                            attachments = emptyList(),
                            hasPendingCrashReport = pendingCrashLogText.isNotEmpty(),
                            includeCrashLog = false,
                            isSubmitting = false,
                            cooldownRemainingSec = (BugReportRepository.COOLDOWN_MILLIS / 1000L).toInt(),
                            successMessage = successText,
                            errorMessage = null,
                            showEmailFallback = false,
                        )
                    }
                    startCooldownTimer()
                }

                is BugReportSubmitOutcome.Failed -> {
                    _uiState.update { state ->
                        state.copy(
                            isSubmitting = false,
                            errorMessage = outcome.message.ifBlank {
                                appContext.getString(R.string.bug_report_send_failed)
                            },
                            showEmailFallback = outcome.recommendEmailFallback,
                        )
                    }
                }
            }
        }
    }

    fun buildFallbackEmailIntent(context: Context): Intent {
        val request = buildSubmissionRequest(_uiState.value)
        return BugReportEmailIntentFactory.buildFallbackEmailIntent(
            context = context,
            config = config,
            request = request,
        )
    }

    fun clearStatusBanner() {
        _uiState.update { it.copy(successMessage = null, errorMessage = null) }
    }

    private fun buildSubmissionRequest(state: BugReportFormState): BugReportSubmissionRequest {
        val categoryLabel = state.categories
            .firstOrNull { it.id == state.selectedCategoryId }
            ?.label
            ?: "Kendala Umum"

        val includeCrash = state.includeCrashLog && pendingCrashLogText.isNotBlank()
        val diagnosticsText = if (state.includeDiagnostics) {
            buildDiagnosticsSummary()
        } else {
            ""
        }

        return BugReportSubmissionRequest(
            categoryLabel = categoryLabel,
            message = state.message.trim(),
            replyEmail = state.replyEmail.trim(),
            includeDiagnostics = state.includeDiagnostics,
            diagnosticsSummary = diagnosticsText,
            includeCrashLog = includeCrash,
            crashLogText = if (includeCrash) pendingCrashLogText else "",
            attachments = compressedAttachments.toList(),
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
        )
    }

    private fun buildDiagnosticsSummary(): String {
        val manufacturer = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        val deviceName = listOf(manufacturer, model).filter { it.isNotEmpty() }.joinToString(" ")
        return buildString {
            appendLine("App: Mass Void v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})")
            appendLine("Package: ${appContext.packageName}")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            if (deviceName.isNotEmpty()) {
                appendLine("Perangkat: $deviceName")
            }
            append("Locale: ${Locale.getDefault().toLanguageTag()}")
        }
    }

    private suspend fun resolveDisplayName(uri: Uri): String = withContext(Dispatchers.IO) {
        val queried = runCatching {
            appContext.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
        }.getOrNull()
        queried?.takeIf { it.isNotBlank() } ?: "lampiran.jpg"
    }

    private fun CompressedBugAttachment.toUiItem(): BugReportAttachmentItem {
        val sizeText = LocaleFormatters.formatFileSizeDisplay(appContext, sizeBytes)
        val subtitle = if (widthPx > 0 && heightPx > 0) {
            "$sizeText • ${widthPx}×${heightPx}"
        } else {
            sizeText
        }
        return BugReportAttachmentItem(
            id = id,
            displayName = displayName,
            subtitle = subtitle,
        )
    }

    private fun startCooldownTimer() {
        cooldownJob?.cancel()
        cooldownJob = viewModelScope.launch {
            while (true) {
                val remaining = BugReportRepository.calculateRemainingCooldownSec(
                    lastSentAtMillis = lastSubmitAtMillis,
                    nowMillis = System.currentTimeMillis(),
                )
                _uiState.update { it.copy(cooldownRemainingSec = remaining) }
                if (remaining <= 0) break
                delay(1_000L)
            }
        }
    }

    override fun onCleared() {
        cooldownJob?.cancel()
        repository.clearAllUploadTemp()
        super.onCleared()
    }

    class Factory(private val appContext: Context) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return BugReportViewModel(appContext.applicationContext) as T
        }
    }
}
