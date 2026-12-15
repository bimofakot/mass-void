package com.massvoid.massbim.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.massvoid.massbim.MassVoidApp
import com.massvoid.massbim.R
import com.massvoid.massbim.core.util.AppIconManager
import com.massvoid.massbim.core.util.LauncherIconStyle
import com.massvoid.massbim.core.util.OemBatteryAdvice
import com.massvoid.massbim.core.util.OemBatteryDetector
import com.massvoid.massbim.core.util.StorageOverviewSnapshot
import com.massvoid.massbim.data.local.dao.CleanupSummaryTuple
import com.massvoid.massbim.data.local.entity.WhitelistEntity
import com.massvoid.massbim.data.preferences.MassVoidPreferencesRepository
import com.massvoid.massbim.data.preferences.UserPreferencesState
import com.massvoid.massbim.data.repository.AddWhitelistOutcome
import com.massvoid.massbim.data.repository.StorageAuditRepository
import com.massvoid.massbim.data.repository.WhitelistRepository
import com.massvoid.massbim.domain.BackupErrorReason
import com.massvoid.massbim.domain.BackupParseResult
import com.massvoid.massbim.domain.MassVoidBackupPayload
import com.massvoid.massbim.domain.SafUriResolver
import com.massvoid.massbim.domain.SettingsBackupManager
import com.massvoid.massbim.domain.WhitelistMatcher
import com.massvoid.massbim.domain.scanner.DetectedStorageVolume
import com.massvoid.massbim.domain.scanner.ScanProgressState
import com.massvoid.massbim.domain.scanner.SpaceAuditResult
import com.massvoid.massbim.domain.scanner.SpaceScanCoordinator
import com.massvoid.massbim.domain.scanner.StorageVolumeDetector
import com.massvoid.massbim.service.ScanForegroundService
import com.massvoid.massbim.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.StandardCharsets

sealed interface StorageDashboardUiState {
    data object Loading : StorageDashboardUiState
    data class Ready(
        val snapshot: StorageOverviewSnapshot,
        val cleanupSummary: CleanupSummaryTuple,
    ) : StorageDashboardUiState
    data class Error(val message: String) : StorageDashboardUiState
}

data class UiSnackbarMessage(
    @param:StringRes val messageRes: Int,
    val formatArgs: List<Any> = emptyList(),
)

class MainViewModel(
    private val preferencesRepository: MassVoidPreferencesRepository,
    private val storageAuditRepository: StorageAuditRepository,
    private val whitelistRepository: WhitelistRepository,
    private val scanCoordinator: SpaceScanCoordinator,
    private val appContext: Context,
    private val minimumSupportedSdk: Int = Build.VERSION_CODES.O,
) : ViewModel() {

    val isDeviceSdkSupported: Boolean = Build.VERSION.SDK_INT >= minimumSupportedSdk

    val preferencesState: StateFlow<UserPreferencesState> = preferencesRepository.preferencesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = UserPreferencesState(isLoaded = false),
        )

    val whitelistEntries: StateFlow<List<WhitelistEntity>> = whitelistRepository.observeWhitelist()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    val scanProgressState: StateFlow<ScanProgressState> = scanCoordinator.progressState
    val spaceAuditResult: StateFlow<SpaceAuditResult?> = scanCoordinator.auditResult

    private val _detectedVolumes = MutableStateFlow<List<DetectedStorageVolume>>(emptyList())
    val detectedVolumes: StateFlow<List<DetectedStorageVolume>> = _detectedVolumes.asStateFlow()

    private val _selectedVolumeId = MutableStateFlow("primary")
    val selectedVolumeId: StateFlow<String> = _selectedVolumeId.asStateFlow()

    private val _oemBatteryAdvice = MutableStateFlow<OemBatteryAdvice?>(null)
    val oemBatteryAdvice: StateFlow<OemBatteryAdvice?> = _oemBatteryAdvice.asStateFlow()
    private var oemAdviceDismissed = false

    private val _rawOverview = MutableStateFlow<StorageOverviewSnapshot?>(null)
    private val _overviewError = MutableStateFlow<String?>(null)
    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _pendingRestorePayload = MutableStateFlow<MassVoidBackupPayload?>(null)
    val pendingRestorePayload: StateFlow<MassVoidBackupPayload?> = _pendingRestorePayload.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<UiSnackbarMessage>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<UiSnackbarMessage> = _snackbarEvents.asSharedFlow()

    val storageDashboardState: StateFlow<StorageDashboardUiState> = combine(
        _rawOverview,
        _overviewError,
        storageAuditRepository.observeCleanupSummary(),
    ) { snapshot, error, summary ->
        when {
            error != null -> StorageDashboardUiState.Error(error)
            snapshot != null -> StorageDashboardUiState.Ready(snapshot, summary)
            else -> StorageDashboardUiState.Loading
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = StorageDashboardUiState.Loading,
    )

    init {
        if (isDeviceSdkSupported) {
            refreshStorageStats()
        }
    }

    fun refreshStorageStats() {
        viewModelScope.launch {
            _isRefreshing.value = true
            _overviewError.value = null
            runCatching {
                val overview = storageAuditRepository.fetchStorageOverview()
                val volumes = withContext(Dispatchers.IO) {
                    StorageVolumeDetector.detectVolumes(appContext)
                }
                val advice = if (oemAdviceDismissed) {
                    null
                } else {
                    withContext(Dispatchers.IO) {
                        OemBatteryDetector.inspectBatteryRestrictions(appContext)
                    }
                }
                Triple(overview, volumes, advice)
            }.onSuccess { (snapshot, volumes, advice) ->
                _rawOverview.value = snapshot
                _detectedVolumes.value = volumes
                if (volumes.none { it.id == _selectedVolumeId.value } && volumes.isNotEmpty()) {
                    _selectedVolumeId.value = volumes.first().id
                }
                _oemBatteryAdvice.value = advice
            }.onFailure { throwable ->
                _overviewError.value = throwable.message ?: "Gagal membaca statistik penyimpanan."
            }
            _isRefreshing.value = false
        }
    }

    fun selectStorageVolume(volumeId: String) {
        _selectedVolumeId.value = volumeId
    }

    fun dismissOemBatteryAdvice() {
        oemAdviceDismissed = true
        _oemBatteryAdvice.value = null
    }

    fun startSpaceAudit(overrideRoot: File? = null) {
        if (scanCoordinator.scanMutex.isLocked.value) return
        val volumes = _detectedVolumes.value
        val activeVolume = volumes.firstOrNull { it.id == _selectedVolumeId.value }
            ?: volumes.firstOrNull()
        if (activeVolume == null) {
            refreshStorageStats()
            return
        }

        val serviceStarted = ScanForegroundService.startScan(
            context = appContext,
            volumeId = activeVolume.id,
            overrideRootPath = overrideRoot?.absolutePath,
        )
        if (!serviceStarted) {
            scanCoordinator.launchFallbackInScope(
                scope = viewModelScope,
                volume = activeVolume,
                overrideRoot = overrideRoot,
            )
        }
    }

    fun startSpaceAuditFromSafUri(uri: Uri) {
        viewModelScope.launch {
            val resolved = withContext(Dispatchers.IO) {
                takePersistableSafPermission(uri)
                SafUriResolver.resolveTreeUri(appContext, uri)
            }
            if (resolved == null) {
                emitSnackbar(R.string.whitelist_saf_unresolvable)
                return@launch
            }
            startSpaceAudit(overrideRoot = File(resolved.canonicalPath))
        }
    }

    fun stopSpaceAudit() {
        ScanForegroundService.stopScan(appContext)
        scanCoordinator.cancelActiveScan()
        emitSnackbar(R.string.home_audit_cancelled)
    }

    fun acceptConsent() {
        viewModelScope.launch {
            preferencesRepository.acceptConsent()
        }
    }

    fun completePermissionPrompt() {
        viewModelScope.launch {
            preferencesRepository.markPermissionPromptHandled()
            refreshStorageStats()
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            preferencesRepository.setThemeMode(mode)
        }
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setDynamicColorEnabled(enabled)
        }
    }

    fun setLauncherIconStyle(style: LauncherIconStyle) {
        viewModelScope.launch {
            AppIconManager.switchIcon(appContext, style)
            preferencesRepository.setLauncherIconStyle(style)
        }
    }

    fun addWhitelistFromSafUri(uri: Uri) {
        viewModelScope.launch {
            val resolved = withContext(Dispatchers.IO) {
                takePersistableSafPermission(uri)
                SafUriResolver.resolveTreeUri(appContext, uri)
            }
            if (resolved == null) {
                emitSnackbar(R.string.whitelist_saf_unresolvable)
                return@launch
            }
            when (
                val outcome = whitelistRepository.addFolder(
                    rawPath = resolved.canonicalPath,
                    displayName = resolved.displayName,
                    treeUriString = resolved.treeUriString,
                )
            ) {
                is AddWhitelistOutcome.Added -> {
                    emitSnackbar(R.string.whitelist_added_snackbar, listOf(outcome.entry.displayName))
                }
                is AddWhitelistOutcome.Duplicate -> {
                    emitSnackbar(R.string.whitelist_duplicate_snackbar, listOf(outcome.existing.displayName))
                }
                is AddWhitelistOutcome.InvalidPath -> {
                    emitSnackbar(R.string.whitelist_saf_unresolvable)
                }
            }
        }
    }

    fun addWhitelistFromInternalPicker(directory: File) {
        viewModelScope.launch {
            val canonicalPath = withContext(Dispatchers.IO) {
                WhitelistMatcher.toCanonicalPath(directory)
            }
            val displayName = WhitelistMatcher.extractFolderDisplayName(canonicalPath)
            when (
                val outcome = whitelistRepository.addFolder(
                    rawPath = canonicalPath,
                    displayName = displayName,
                    treeUriString = null,
                )
            ) {
                is AddWhitelistOutcome.Added -> {
                    emitSnackbar(R.string.whitelist_added_snackbar, listOf(outcome.entry.displayName))
                }
                is AddWhitelistOutcome.Duplicate -> {
                    emitSnackbar(R.string.whitelist_duplicate_snackbar, listOf(outcome.existing.displayName))
                }
                is AddWhitelistOutcome.InvalidPath -> {
                    emitSnackbar(R.string.whitelist_saf_unresolvable)
                }
            }
        }
    }

    fun removeWhitelistEntry(entry: WhitelistEntity) {
        viewModelScope.launch {
            val removed = whitelistRepository.removeFolder(entry.id)
            if (removed) {
                emitSnackbar(R.string.whitelist_removed_snackbar, listOf(entry.displayName))
            }
        }
    }

    fun exportSettingsBackup(destinationUri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val whitelistSnapshot = whitelistRepository.getAllSnapshot()
                    val payload = SettingsBackupManager.buildPayload(
                        preferences = preferencesState.value,
                        whitelistEntries = whitelistSnapshot,
                    )
                    val serializedJson = SettingsBackupManager.serialize(payload)
                    val outputStream = appContext.contentResolver.openOutputStream(destinationUri)
                        ?: error("Output stream tidak tersedia")
                    outputStream.use { stream ->
                        stream.write(serializedJson.toByteArray(StandardCharsets.UTF_8))
                        stream.flush()
                    }
                }
            }
            if (result.isSuccess) {
                emitSnackbar(R.string.settings_backup_export_success)
            } else {
                val detail = result.exceptionOrNull()?.localizedMessage ?: "I/O error"
                emitSnackbar(R.string.settings_backup_export_error, listOf(detail))
            }
        }
    }

    fun inspectImportBackupUri(sourceUri: Uri) {
        viewModelScope.launch {
            val readResult = withContext(Dispatchers.IO) {
                runCatching {
                    val inputStream = appContext.contentResolver.openInputStream(sourceUri)
                        ?: error("Input stream tidak tersedia")
                    inputStream.bufferedReader(StandardCharsets.UTF_8).use { reader ->
                        reader.readText()
                    }
                }
            }
            val rawJson = readResult.getOrNull()
            if (rawJson == null) {
                emitSnackbar(R.string.settings_backup_import_error_read)
                return@launch
            }

            when (val parseResult = SettingsBackupManager.deserialize(rawJson)) {
                is BackupParseResult.Success -> {
                    _pendingRestorePayload.value = parseResult.payload
                }
                is BackupParseResult.Failure -> {
                    val messageRes = when (parseResult.reason) {
                        BackupErrorReason.CORRUPT_OR_INVALID_JSON -> R.string.settings_backup_import_error_corrupt
                        BackupErrorReason.INVALID_APP_ID -> R.string.settings_backup_import_error_app_id
                        BackupErrorReason.UNSUPPORTED_SCHEMA_VERSION -> R.string.settings_backup_import_error_schema
                    }
                    emitSnackbar(messageRes)
                }
            }
        }
    }

    fun dismissPendingRestore() {
        _pendingRestorePayload.value = null
    }

    fun confirmApplyPendingRestore() {
        val payload = _pendingRestorePayload.value ?: return
        _pendingRestorePayload.value = null

        viewModelScope.launch {
            val targetThemeMode = ThemeMode.fromKey(payload.settings.themeMode)
            val targetLauncherStyle = LauncherIconStyle.fromKeyOrAlias(payload.settings.selectedLauncherAlias)
            val currentLauncherStyle = preferencesState.value.launcherIconStyle

            preferencesRepository.applyRestoredSettings(
                themeMode = targetThemeMode,
                dynamicColorEnabled = payload.settings.dynamicColorEnabled,
                launcherIconStyle = targetLauncherStyle,
            )

            if (targetLauncherStyle != currentLauncherStyle) {
                AppIconManager.switchIcon(appContext, targetLauncherStyle)
            }

            val restoredWhitelistCount = whitelistRepository.upsertFromBackup(payload.whitelist)
            emitSnackbar(R.string.settings_backup_import_success, listOf(restoredWhitelistCount))
        }
    }

    fun showSnackbarMessage(@StringRes messageRes: Int, formatArgs: List<Any> = emptyList()) {
        emitSnackbar(messageRes, formatArgs)
    }

    private fun emitSnackbar(@StringRes messageRes: Int, formatArgs: List<Any> = emptyList()) {
        val emitted = _snackbarEvents.tryEmit(UiSnackbarMessage(messageRes, formatArgs))
        if (!emitted) {
            viewModelScope.launch {
                _snackbarEvents.emit(UiSnackbarMessage(messageRes, formatArgs))
            }
        }
    }

    private fun takePersistableSafPermission(uri: Uri) {
        val resolver = appContext.contentResolver
        val rwFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        val rwTaken = runCatching {
            resolver.takePersistableUriPermission(uri, rwFlags)
        }.isSuccess
        if (!rwTaken) {
            runCatching {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }.getOrNull()
        }
    }

    class Factory(
        private val app: MassVoidApp,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(
                preferencesRepository = app.preferencesRepository,
                storageAuditRepository = app.storageAuditRepository,
                whitelistRepository = app.whitelistRepository,
                scanCoordinator = app.scanCoordinator,
                appContext = app.applicationContext,
            ) as T
        }
    }
}
