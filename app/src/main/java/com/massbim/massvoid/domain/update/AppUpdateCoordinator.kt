package com.massbim.massvoid.domain.update

import android.content.Context
import android.content.Intent
import com.massbim.core.network.update.GitHubUpdateClient
import com.massbim.core.network.update.GitHubUpdateConfig
import com.massbim.core.network.update.ReleaseUpdateInfo
import com.massbim.core.network.update.SemVerComparator
import com.massbim.core.update.ApkInstaller
import com.massbim.core.update.ApkVerificationResult
import com.massbim.core.update.InstallSessionStartResult
import com.massbim.core.update.SafeApkDownloader
import com.massbim.core.update.SafeDownloadResult
import com.massbim.core.update.UpdateCheckResult
import com.massbim.core.update.UpdateChecker
import com.massbim.core.update.UpdateInstallResult
import com.massbim.massvoid.BuildConfig
import com.massbim.massvoid.R
import com.massbim.massvoid.core.util.FileSafeguards
import com.massbim.massvoid.data.preferences.MassVoidPreferencesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface UpdateUiState {
    data object Hidden : UpdateUiState

    data class Available(
        val release: ReleaseUpdateInfo,
    ) : UpdateUiState

    data class Downloading(
        val release: ReleaseUpdateInfo,
        val progressPercent: Int,
    ) : UpdateUiState

    data class Verifying(
        val release: ReleaseUpdateInfo,
    ) : UpdateUiState

    data class PermissionRequired(
        val release: ReleaseUpdateInfo,
        val verifiedApkFile: File,
    ) : UpdateUiState

    data class ReadyToInstall(
        val release: ReleaseUpdateInfo,
        val verifiedApkFile: File,
        val autoInstallLaunched: Boolean = false,
    ) : UpdateUiState

    data class Error(
        val message: String,
        val release: ReleaseUpdateInfo?,
    ) : UpdateUiState
}

sealed interface ManualUpdateCheckStatus {
    data object Idle : ManualUpdateCheckStatus
    data object Checking : ManualUpdateCheckStatus
    data object UpToDate : ManualUpdateCheckStatus
    data class UpdateAvailable(val versionTag: String) : ManualUpdateCheckStatus
    data class Error(val message: String) : ManualUpdateCheckStatus
}

/**
 * Koordinator pembaruan aplikasi berbasis API publik `com.massbim.core.update.*` (`android-core:v0.5.1`).
 *
 * - Jalur utama: GitHub REST API + ETag melalui [UpdateChecker.check].
 * - Jalur fallback otomatis: `version.json` kanonik 8 field (ADR-05) via `enableVersionJsonFallback = true`.
 * - Unduhan, checksum SHA-256, dan verifikasi sertifikat/versi dijalankan oleh [SafeApkDownloader].
 * - Instalasi memakai sesi `PackageInstaller` via [ApkInstaller] tanpa `UPDATE_PACKAGES_WITHOUT_USER_ACTION`.
 */
class AppUpdateCoordinator(
    private val appContext: Context,
    private val preferencesRepository: MassVoidPreferencesRepository,
    private val sessionState: UpdateSessionState = UpdateSessionState(),
    private val updateChecker: suspend (
        config: GitHubUpdateConfig,
        cachedEtag: String?,
        cachedReleaseJson: String?,
    ) -> UpdateCheckResult = { config, etag, releaseJson ->
        UpdateChecker.check(
            config = config,
            cachedEtag = etag,
            cachedReleaseJson = releaseJson,
            enableVersionJsonFallback = true,
        )
    },
) {
    private val updateConfig = GitHubUpdateConfig(
        owner = "bimofakot",
        repo = "mass-void",
        apkNamePrefix = "MassVoid-v",
        userAgentAppName = "MassVoid-Android",
        currentVersionName = BuildConfig.VERSION_NAME,
    )

    private val _updateUiState = MutableStateFlow<UpdateUiState>(UpdateUiState.Hidden)
    val updateUiState: StateFlow<UpdateUiState> = _updateUiState.asStateFlow()

    private val _manualCheckStatus = MutableStateFlow<ManualUpdateCheckStatus>(ManualUpdateCheckStatus.Idle)
    val manualCheckStatus: StateFlow<ManualUpdateCheckStatus> = _manualCheckStatus.asStateFlow()

    private val _pendingInstallConfirmIntent = MutableStateFlow<Intent?>(null)
    val pendingInstallConfirmIntent: StateFlow<Intent?> = _pendingInstallConfirmIntent.asStateFlow()

    @Volatile
    private var downloadJob: Job? = null

    @Volatile
    private var installResultsJob: Job? = null

    @Volatile
    private var coldStartCheckAttempted = false

    @Volatile
    private var activeInstallRelease: ReleaseUpdateInfo? = null

    private fun resolveUpdatesDir(): File = File(appContext.cacheDir, UPDATES_SUBDIR)

    /**
     * Harus dipanggil sebelum/saat sesi instalasi dijalankan karena [ApkInstaller.installResults]
     * menggunakan `SharedFlow(replay = 0)`.
     */
    fun observeInstallResults(scope: CoroutineScope) {
        if (installResultsJob?.isActive == true) return
        installResultsJob = scope.launch {
            ApkInstaller.installResults.collect { result ->
                when (result) {
                    is UpdateInstallResult.PendingUserAction -> {
                        _pendingInstallConfirmIntent.value = result.confirmIntent
                    }
                    is UpdateInstallResult.Success -> {
                        _pendingInstallConfirmIntent.value = null
                        activeInstallRelease = null
                        _updateUiState.value = UpdateUiState.Hidden
                    }
                    is UpdateInstallResult.Failure -> {
                        _pendingInstallConfirmIntent.value = null
                        val release = activeInstallRelease
                        activeInstallRelease = null
                        _updateUiState.value = UpdateUiState.Error(
                            message = result.message?.takeIf { it.isNotBlank() }
                                ?: appContext.getString(
                                    R.string.update_error_install_cancelled_or_failed,
                                    result.status,
                                ),
                            release = release,
                        )
                    }
                }
            }
        }
    }

    fun consumePendingInstallConfirmIntent() {
        _pendingInstallConfirmIntent.value = null
    }

    suspend fun cleanupStaleUpdatesOnStartup() {
        withContext(Dispatchers.IO) {
            SafeApkDownloader.cleanupDirectory(directory = resolveUpdatesDir(), keepFileName = null)
        }
    }

    suspend fun checkOnColdStartIfNeeded() {
        if (coldStartCheckAttempted) return
        coldStartCheckAttempted = true

        val cached = preferencesRepository.readCachedReleaseMetadata()
        val result = updateChecker(
            updateConfig,
            cached.etag,
            cached.releaseJson,
        )

        when (result) {
            is UpdateCheckResult.UpdateAvailable -> {
                persistCacheIfPrimary(result.fromFallback, result.etag, result.rawReleaseJson)
                showAutoPromptIfEligible(result.release)
            }
            is UpdateCheckResult.UpToDate -> {
                persistCacheIfPrimary(result.fromFallback, result.etag, result.rawReleaseJson)
            }
            is UpdateCheckResult.NotModified -> {
                val cachedRelease = evaluateCachedRelease(cached.releaseJson)
                if (cachedRelease != null) {
                    showAutoPromptIfEligible(cachedRelease)
                }
            }
            is UpdateCheckResult.IncompleteRelease,
            is UpdateCheckResult.Failed -> Unit
        }
    }

    suspend fun checkManually(): ManualUpdateCheckStatus {
        _manualCheckStatus.value = ManualUpdateCheckStatus.Checking
        val cached = preferencesRepository.readCachedReleaseMetadata()
        val result = updateChecker(
            updateConfig,
            null,
            cached.releaseJson,
        )

        val finalStatus = when (result) {
            is UpdateCheckResult.UpdateAvailable -> {
                persistCacheIfPrimary(result.fromFallback, result.etag, result.rawReleaseJson)
                _updateUiState.value = UpdateUiState.Available(result.release)
                ManualUpdateCheckStatus.UpdateAvailable(result.release.versionTag)
            }
            is UpdateCheckResult.UpToDate -> {
                persistCacheIfPrimary(result.fromFallback, result.etag, result.rawReleaseJson)
                ManualUpdateCheckStatus.UpToDate
            }
            is UpdateCheckResult.NotModified -> {
                val cachedRelease = evaluateCachedRelease(cached.releaseJson)
                if (cachedRelease != null) {
                    _updateUiState.value = UpdateUiState.Available(cachedRelease)
                    ManualUpdateCheckStatus.UpdateAvailable(cachedRelease.versionTag)
                } else {
                    ManualUpdateCheckStatus.UpToDate
                }
            }
            is UpdateCheckResult.IncompleteRelease -> ManualUpdateCheckStatus.Error(result.reason)
            is UpdateCheckResult.Failed -> ManualUpdateCheckStatus.Error(result.message)
        }

        _manualCheckStatus.value = finalStatus
        return finalStatus
    }

    private fun showAutoPromptIfEligible(release: ReleaseUpdateInfo) {
        if (sessionState.shouldShowAutoPrompt(release.versionTag) &&
            _updateUiState.value is UpdateUiState.Hidden
        ) {
            _updateUiState.value = UpdateUiState.Available(release)
        }
    }

    private fun evaluateCachedRelease(cachedReleaseJson: String?): ReleaseUpdateInfo? {
        if (cachedReleaseJson.isNullOrBlank()) return null
        val parsed = GitHubUpdateClient.parseReleaseJson(
            rawJson = cachedReleaseJson,
            config = updateConfig,
        ) ?: return null
        if (parsed.versionTag.isBlank() || parsed.apkDownloadUrl.isBlank()) return null
        val isNewer = SemVerComparator.isNewerVersion(
            candidateVersion = parsed.versionTag,
            currentVersion = updateConfig.currentVersionName,
        )
        return parsed.takeIf { isNewer }
    }

    private suspend fun persistCacheIfPrimary(
        fromFallback: Boolean,
        etag: String?,
        rawReleaseJson: String?,
    ) {
        if (!fromFallback && !rawReleaseJson.isNullOrBlank()) {
            preferencesRepository.saveCachedReleaseMetadata(
                etag = etag,
                releaseJson = rawReleaseJson,
            )
        }
    }

    fun postponeInSession() {
        val current = _updateUiState.value
        val versionTag = when (current) {
            is UpdateUiState.Available -> current.release.versionTag
            is UpdateUiState.Error -> current.release?.versionTag
            else -> null
        }
        if (versionTag != null) {
            sessionState.postponeForCurrentSession(versionTag)
        }
        _pendingInstallConfirmIntent.value = null
        activeInstallRelease = null
        _updateUiState.value = UpdateUiState.Hidden
    }

    fun dismissDialog() {
        val current = _updateUiState.value
        if (current is UpdateUiState.Available) {
            sessionState.postponeForCurrentSession(current.release.versionTag)
        }
        _pendingInstallConfirmIntent.value = null
        activeInstallRelease = null
        _updateUiState.value = UpdateUiState.Hidden
    }

    fun startDownloadAndVerify(
        scope: CoroutineScope,
        release: ReleaseUpdateInfo,
    ) {
        downloadJob?.cancel()
        downloadJob = scope.launch {
            _updateUiState.value = UpdateUiState.Downloading(release = release, progressPercent = 0)
            val updatesDir = resolveUpdatesDir()

            val result = try {
                SafeApkDownloader.downloadAndVerify(
                    context = appContext,
                    config = updateConfig,
                    release = release,
                    destinationDir = updatesDir,
                    allowSameVersion = false,
                    onProgressPercent = { percent ->
                        val clamped = percent.coerceIn(0, 100)
                        if (clamped >= 100) {
                            _updateUiState.value = UpdateUiState.Verifying(release = release)
                        } else {
                            _updateUiState.value = UpdateUiState.Downloading(
                                release = release,
                                progressPercent = clamped,
                            )
                        }
                    },
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (throwable: Throwable) {
                _updateUiState.value = UpdateUiState.Error(
                    message = throwable.localizedMessage
                        ?: appContext.getString(R.string.update_error_download_verify_failed),
                    release = release,
                )
                return@launch
            }

            when (result) {
                is SafeDownloadResult.Success -> {
                    val apkFile = result.apkFile
                    if (!isStrictlyInsideDir(updatesDir, apkFile)) {
                        val _ = FileSafeguards.safeDelete(apkFile)
                        _updateUiState.value = UpdateUiState.Error(
                            message = appContext.getString(R.string.update_error_invalid_apk_location),
                            release = release,
                        )
                        return@launch
                    }

                    val canInstall = runCatching {
                        ApkInstaller.canRequestPackageInstalls(appContext)
                    }.getOrDefault(false)

                    _updateUiState.value = if (canInstall) {
                        UpdateUiState.ReadyToInstall(release = release, verifiedApkFile = apkFile)
                    } else {
                        UpdateUiState.PermissionRequired(release = release, verifiedApkFile = apkFile)
                    }
                }

                is SafeDownloadResult.ChecksumMismatch -> {
                    _updateUiState.value = UpdateUiState.Error(
                        message = appContext.getString(R.string.update_error_checksum_mismatch),
                        release = release,
                    )
                }

                is SafeDownloadResult.ChecksumUnavailable -> {
                    _updateUiState.value = UpdateUiState.Error(
                        message = result.message.ifBlank {
                            appContext.getString(R.string.update_error_checksum_unavailable)
                        },
                        release = release,
                    )
                }

                is SafeDownloadResult.ApkVerificationFailed -> {
                    _updateUiState.value = UpdateUiState.Error(
                        message = formatVerificationFailure(result.result),
                        release = release,
                    )
                }

                is SafeDownloadResult.DownloadFailed -> {
                    _updateUiState.value = UpdateUiState.Error(
                        message = result.message.ifBlank {
                            appContext.getString(R.string.update_error_download_failed)
                        },
                        release = release,
                    )
                }
            }
        }
    }

    fun startInstallSession(
        scope: CoroutineScope,
        release: ReleaseUpdateInfo,
        apkFile: File,
    ) {
        // Jamin collector SharedFlow(replay = 0) sudah aktif sebelum sesi dimulai.
        observeInstallResults(scope)

        val updatesDir = resolveUpdatesDir()
        if (!apkFile.exists() || !isStrictlyInsideDir(updatesDir, apkFile)) {
            _updateUiState.value = UpdateUiState.Error(
                message = appContext.getString(R.string.update_error_verified_apk_missing),
                release = release,
            )
            return
        }

        activeInstallRelease = release
        val currentState = _updateUiState.value
        if (currentState is UpdateUiState.ReadyToInstall && !currentState.autoInstallLaunched) {
            _updateUiState.value = currentState.copy(autoInstallLaunched = true)
        }
        when (val startResult = ApkInstaller.installApk(appContext, apkFile)) {
            is InstallSessionStartResult.Started -> Unit
            is InstallSessionStartResult.PermissionRequired -> {
                _updateUiState.value = UpdateUiState.PermissionRequired(
                    release = release,
                    verifiedApkFile = apkFile,
                )
            }
            is InstallSessionStartResult.Failed -> {
                activeInstallRelease = null
                _updateUiState.value = UpdateUiState.Error(
                    message = startResult.message.ifBlank {
                        appContext.getString(R.string.update_error_install_session_failed)
                    },
                    release = release,
                )
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        _pendingInstallConfirmIntent.value = null
        activeInstallRelease = null
        _updateUiState.value = UpdateUiState.Hidden
    }

    fun recheckInstallPermissionAfterSettings() {
        val current = _updateUiState.value as? UpdateUiState.PermissionRequired ?: return
        val canInstall = runCatching {
            ApkInstaller.canRequestPackageInstalls(appContext)
        }.getOrDefault(false)
        if (canInstall) {
            _updateUiState.value = UpdateUiState.ReadyToInstall(
                release = current.release,
                verifiedApkFile = current.verifiedApkFile,
            )
        }
    }

    private fun isStrictlyInsideDir(baseDir: File, candidate: File): Boolean {
        return runCatching {
            val baseCanonical = com.massbim.massvoid.domain.WhitelistMatcher.toCanonicalPath(baseDir)
            val targetCanonical = com.massbim.massvoid.domain.WhitelistMatcher.toCanonicalPath(candidate)
            targetCanonical != baseCanonical &&
                com.massbim.massvoid.domain.PathSecurityGuards.isWithinRoot(targetCanonical, baseCanonical)
        }.getOrDefault(false)
    }

    private fun formatVerificationFailure(result: ApkVerificationResult): String {
        return when (result) {
            is ApkVerificationResult.DowngradeNotAllowed ->
                appContext.getString(
                    R.string.update_error_downgrade_not_allowed,
                    result.candidateVersionCode,
                    result.installedVersionCode,
                )
            is ApkVerificationResult.MissingSigningCertificates ->
                appContext.getString(R.string.update_error_missing_signing_certs)
            is ApkVerificationResult.PackageNameMismatch ->
                appContext.getString(
                    R.string.update_error_package_mismatch,
                    result.actual,
                    result.expected,
                )
            is ApkVerificationResult.SigningCertificateMismatch ->
                appContext.getString(R.string.update_error_signing_mismatch)
            is ApkVerificationResult.UnreadableApk ->
                appContext.getString(R.string.update_error_unreadable_apk)
            is ApkVerificationResult.Valid ->
                appContext.getString(R.string.update_error_invalid_apk)
        }
    }

    companion object {
        private const val UPDATES_SUBDIR = "updates"
    }
}
