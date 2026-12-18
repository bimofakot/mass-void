package com.massbim.massvoid.domain.update

import android.content.Context
import com.massbim.massvoid.BuildConfig
import com.massbim.massvoid.core.util.FileSafeguards
import com.massbim.massvoid.data.preferences.MassVoidPreferencesRepository
import com.massbim.massvoid.data.remote.GitHubReleaseCheckResult
import com.massbim.massvoid.data.remote.GitHubUpdateClient
import com.massbim.massvoid.data.remote.ReleaseUpdateInfo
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

class AppUpdateCoordinator(
    private val appContext: Context,
    private val preferencesRepository: MassVoidPreferencesRepository,
    private val sessionState: UpdateSessionState = UpdateSessionState(),
) {
    private val _updateUiState = MutableStateFlow<UpdateUiState>(UpdateUiState.Hidden)
    val updateUiState: StateFlow<UpdateUiState> = _updateUiState.asStateFlow()

    private val _manualCheckStatus = MutableStateFlow<ManualUpdateCheckStatus>(ManualUpdateCheckStatus.Idle)
    val manualCheckStatus: StateFlow<ManualUpdateCheckStatus> = _manualCheckStatus.asStateFlow()

    @Volatile
    private var downloadJob: Job? = null

    @Volatile
    private var coldStartCheckAttempted = false

    suspend fun cleanupStaleUpdatesOnStartup() {
        withContext(Dispatchers.IO) {
            val _ = ApkUpdateVerifier.cleanupStaleUpdates(appContext.cacheDir)
        }
    }

    suspend fun checkOnColdStartIfNeeded() {
        if (coldStartCheckAttempted) return
        coldStartCheckAttempted = true

        // Jalankan pengecekan senyap di background agar tidak mengganggu pengguna offline
        val outcome = fetchLatestReleaseWithEtag()
        val release = when (outcome) {
            is GitHubReleaseCheckResult.Fetched -> outcome.release
            is GitHubReleaseCheckResult.NotModified -> outcome.release
            is GitHubReleaseCheckResult.IncompleteRelease,
            is GitHubReleaseCheckResult.NetworkError -> return
        }

        if (SemVerComparator.isNewerVersion(release.versionTag, BuildConfig.VERSION_NAME) &&
            sessionState.shouldShowAutoPrompt(release.versionTag) &&
            _updateUiState.value is UpdateUiState.Hidden
        ) {
            _updateUiState.value = UpdateUiState.Available(release)
        }
    }

    suspend fun checkManually(): ManualUpdateCheckStatus {
        _manualCheckStatus.value = ManualUpdateCheckStatus.Checking
        val outcome = fetchLatestReleaseWithEtag()
        val finalStatus = when (outcome) {
            is GitHubReleaseCheckResult.Fetched -> evaluateManualRelease(outcome.release)
            is GitHubReleaseCheckResult.NotModified -> evaluateManualRelease(outcome.release)
            is GitHubReleaseCheckResult.IncompleteRelease -> ManualUpdateCheckStatus.Error(outcome.message)
            is GitHubReleaseCheckResult.NetworkError -> ManualUpdateCheckStatus.Error(outcome.message)
        }
        _manualCheckStatus.value = finalStatus
        return finalStatus
    }

    private fun evaluateManualRelease(release: ReleaseUpdateInfo): ManualUpdateCheckStatus {
        return if (SemVerComparator.isNewerVersion(release.versionTag, BuildConfig.VERSION_NAME)) {
            _updateUiState.value = UpdateUiState.Available(release)
            ManualUpdateCheckStatus.UpdateAvailable(release.versionTag)
        } else {
            ManualUpdateCheckStatus.UpToDate
        }
    }

    private suspend fun fetchLatestReleaseWithEtag(): GitHubReleaseCheckResult {
        val cached = preferencesRepository.readCachedReleaseMetadata()
        val result = GitHubUpdateClient.checkLatestRelease(
            cachedEtag = cached.etag,
            cachedReleaseJson = cached.releaseJson,
        )
        if (result is GitHubReleaseCheckResult.Fetched) {
            preferencesRepository.saveCachedReleaseMetadata(
                etag = result.etag,
                releaseJson = result.rawJson,
            )
        }
        return result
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
        _updateUiState.value = UpdateUiState.Hidden
    }

    fun dismissDialog() {
        val current = _updateUiState.value
        if (current is UpdateUiState.Available) {
            sessionState.postponeForCurrentSession(current.release.versionTag)
        }
        _updateUiState.value = UpdateUiState.Hidden
    }

    fun startDownloadAndVerify(
        scope: CoroutineScope,
        release: ReleaseUpdateInfo,
    ) {
        downloadJob?.cancel()
        downloadJob = scope.launch {
            _updateUiState.value = UpdateUiState.Downloading(release = release, progressPercent = 0)

            val updatesDir = ApkUpdateVerifier.resolveUpdatesCacheDir(appContext.cacheDir)
            val destinationApk = File(updatesDir, release.apkName)

            val downloadResult = GitHubUpdateClient.downloadApkWithProgress(
                urlString = release.apkDownloadUrl,
                destinationFile = destinationApk,
                expectedTotalBytes = release.apkSizeBytes,
                onProgressPercent = { percent ->
                    _updateUiState.value = UpdateUiState.Downloading(
                        release = release,
                        progressPercent = percent,
                    )
                },
            )

            val downloadedFile = downloadResult.getOrElse { throwable ->
                if (throwable is CancellationException) throw throwable
                _updateUiState.value = UpdateUiState.Error(
                    message = throwable.localizedMessage ?: "Gagal mengunduh berkas pembaruan.",
                    release = release,
                )
                return@launch
            }

            _updateUiState.value = UpdateUiState.Verifying(release = release)

            val sumsResult = GitHubUpdateClient.downloadText(release.sha256SumsUrl)
            val sumsText = sumsResult.getOrElse { throwable ->
                if (throwable is CancellationException) throw throwable
                val _ = FileSafeguards.safeDelete(downloadedFile)
                _updateUiState.value = UpdateUiState.Error(
                    message = throwable.localizedMessage ?: "Gagal mengunduh berkas SHA256SUMS.txt untuk verifikasi.",
                    release = release,
                )
                return@launch
            }

            val shaOutcome = withContext(Dispatchers.IO) {
                ApkUpdateVerifier.verifySha256AndCleanupOnMismatch(
                    apkFile = downloadedFile,
                    sha256SumsContent = sumsText,
                    expectedAssetName = release.apkName,
                )
            }
            if (shaOutcome is UpdateVerificationOutcome.Rejected) {
                _updateUiState.value = UpdateUiState.Error(
                    message = shaOutcome.reason,
                    release = release,
                )
                return@launch
            }

            val certOutcome = withContext(Dispatchers.IO) {
                ApkUpdateVerifier.verifySigningCertificate(
                    context = appContext,
                    apkFile = downloadedFile,
                )
            }
            if (certOutcome is UpdateVerificationOutcome.Rejected) {
                _updateUiState.value = UpdateUiState.Error(
                    message = certOutcome.reason,
                    release = release,
                )
                return@launch
            }

            val canInstall = runCatching {
                appContext.packageManager.canRequestPackageInstalls()
            }.getOrDefault(false)

            _updateUiState.value = if (canInstall) {
                UpdateUiState.ReadyToInstall(release = release, verifiedApkFile = downloadedFile)
            } else {
                UpdateUiState.PermissionRequired(release = release, verifiedApkFile = downloadedFile)
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        _updateUiState.value = UpdateUiState.Hidden
    }

    fun recheckInstallPermissionAfterSettings() {
        val current = _updateUiState.value as? UpdateUiState.PermissionRequired ?: return
        val canInstall = runCatching {
            appContext.packageManager.canRequestPackageInstalls()
        }.getOrDefault(false)
        if (canInstall) {
            _updateUiState.value = UpdateUiState.ReadyToInstall(
                release = current.release,
                verifiedApkFile = current.verifiedApkFile,
            )
        }
    }

    fun onInstallerLaunched() {
        _updateUiState.value = UpdateUiState.Hidden
    }
}
