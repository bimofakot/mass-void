package com.massvoid.massbim.domain.scanner

import android.content.Context
import com.massvoid.massbim.data.local.MassVoidDatabase
import com.massvoid.massbim.data.local.dao.FileHashCacheDao
import com.massvoid.massbim.data.repository.WhitelistRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

/**
 * Mengoordinasikan siklus hidup pemindaian ruang penyimpanan antara
 * ScanForegroundService dan MainViewModel dengan kunci tunggal ScanMutex.
 */
class SpaceScanCoordinator(
    private val appContext: Context,
    private val whitelistRepository: WhitelistRepository,
    private val fileHashCacheDao: FileHashCacheDao = MassVoidDatabase.getInstance(appContext).fileHashCacheDao(),
) {
    val scanMutex = ScanMutex()

    private val _progressState = MutableStateFlow(ScanProgressState())
    val progressState: StateFlow<ScanProgressState> = _progressState.asStateFlow()

    private val _auditResult = MutableStateFlow<SpaceAuditResult?>(null)
    val auditResult: StateFlow<SpaceAuditResult?> = _auditResult.asStateFlow()

    @Volatile
    private var activeJob: Job? = null

    fun attachActiveJob(job: Job) {
        activeJob = job
    }

    fun cancelActiveScan() {
        activeJob?.cancel()
        activeJob = null
    }

    fun launchFallbackInScope(
        scope: CoroutineScope,
        volume: DetectedStorageVolume,
        overrideRoot: File? = null,
    ) {
        val job = scope.launch {
            executeScan(volume = volume, overrideRoot = overrideRoot)
        }
        attachActiveJob(job)
    }

    suspend fun executeScan(
        volume: DetectedStorageVolume,
        overrideRoot: File? = null,
        onProgressUpdate: suspend (ScanProgressState) -> Unit = {},
    ): SpaceAuditResult? {
        return scanMutex.withScanLock {
            val targetRoot = overrideRoot ?: volume.rootDirectory
            if (targetRoot == null) {
                val err = ScanProgressState(
                    phase = ScanPhase.ERROR,
                    volumeId = volume.id,
                    volumeLabel = volume.label,
                    errorMessage = "Folder volume tidak dapat diakses langsung.",
                )
                _progressState.value = err
                onProgressUpdate(err)
                return@withScanLock null
            }

            val thermalMonitor = AndroidThermalMonitor(appContext)
            thermalMonitor.start()
            try {
                val whitelistPaths = whitelistRepository.getAllSnapshot()
                    .map { it.canonicalPath }
                    .toSet()

                val result = NonRecursiveFileWalker.walkVolume(
                    rootDirectory = targetRoot,
                    volumeId = volume.id,
                    volumeLabel = volume.label,
                    estimatedVolumeUsedBytes = volume.usedBytes,
                    whitelistedPaths = whitelistPaths,
                    throttlePolicyProvider = { thermalMonitor.currentPolicy() },
                    onProgress = { progress ->
                        _progressState.value = progress
                        onProgressUpdate(progress)
                    },
                )

                _auditResult.value = result
                val completedState = ScanProgressState(
                    phase = ScanPhase.COMPLETED,
                    volumeId = volume.id,
                    volumeLabel = volume.label,
                    filesScanned = result.totalFiles,
                    totalDiskBytes = result.totalDiskBytes,
                    totalLogicalBytes = result.totalLogicalBytes,
                    currentFolder = "",
                    filesPerSecond = if (result.durationMs > 0L) {
                        (result.totalFiles.toDouble() / (result.durationMs.toDouble() / 1_000.0))
                    } else {
                        0.0
                    },
                    estimatedRemainingSeconds = 0L,
                    skippedProtectedCount = result.skippedProtectedCount,
                    isThrottlingActive = false,
                )
                _progressState.value = completedState
                onProgressUpdate(completedState)
                result
            } catch (cancel: CancellationException) {
                val cancelledState = _progressState.value.copy(
                    phase = ScanPhase.CANCELLED,
                    estimatedRemainingSeconds = null,
                )
                _progressState.value = cancelledState
                onProgressUpdate(cancelledState)
                throw cancel
            } catch (throwable: Throwable) {
                val errorState = _progressState.value.copy(
                    phase = ScanPhase.ERROR,
                    estimatedRemainingSeconds = null,
                    errorMessage = throwable.message ?: "Terjadi kesalahan saat mengaudit ruang.",
                )
                _progressState.value = errorState
                onProgressUpdate(errorState)
                null
            } finally {
                thermalMonitor.stop()
                activeJob = null
            }
        }
    }

    suspend fun executeExploreScan(
        category: ExploreToolCategory,
        volume: DetectedStorageVolume,
        largeOldConfig: LargeOldFilterConfig = LargeOldFilterConfig(),
        overrideRoot: File? = null,
    ): Result<ExploreScanResult> {
        val targetRoot = overrideRoot ?: volume.rootDirectory
            ?: return Result.failure(IllegalStateException("Folder volume tidak dapat diakses langsung."))

        val lockedResult = scanMutex.withScanLock {
            val thermalMonitor = AndroidThermalMonitor(appContext)
            thermalMonitor.start()
            try {
                val whitelistPaths = whitelistRepository.getAllSnapshot()
                    .map { it.canonicalPath }
                    .toSet()

                val throttleProvider = { thermalMonitor.currentPolicy() }
                val scanResult = when (category) {
                    ExploreToolCategory.DUPLICATE_FILES -> ExactDuplicateFinder(
                        fileHashCacheDao = fileHashCacheDao,
                    ).analyze(
                        rootDirectory = targetRoot,
                        volumeLabel = volume.label,
                        whitelistedPaths = whitelistPaths,
                        throttlePolicyProvider = throttleProvider,
                    )
                    ExploreToolCategory.SIMILAR_BLURRY_PHOTOS -> SimilarPhotoFinder(
                        fileHashCacheDao = fileHashCacheDao,
                    ).analyze(
                        rootDirectory = targetRoot,
                        volumeLabel = volume.label,
                        whitelistedPaths = whitelistPaths,
                        throttlePolicyProvider = throttleProvider,
                    )
                    ExploreToolCategory.SMART_APK_MANAGER -> SmartApkAnalyzer(
                        context = appContext,
                    ).analyze(
                        rootDirectory = targetRoot,
                        volumeLabel = volume.label,
                        whitelistedPaths = whitelistPaths,
                        throttlePolicyProvider = throttleProvider,
                    )
                    ExploreToolCategory.SCREENSHOT_MANAGER -> ScreenshotManagerAnalyzer.analyze(
                        rootDirectory = targetRoot,
                        volumeLabel = volume.label,
                        whitelistedPaths = whitelistPaths,
                        throttlePolicyProvider = throttleProvider,
                    )
                    ExploreToolCategory.CORPSE_FINDER -> CorpseFinderAnalyzer(
                        context = appContext,
                    ).analyze(
                        rootDirectory = targetRoot,
                        volumeLabel = volume.label,
                        whitelistedPaths = whitelistPaths,
                        throttlePolicyProvider = throttleProvider,
                    )
                    else -> SafeJunkScanner.scanCategory(
                        category = category,
                        rootDirectory = targetRoot,
                        volumeLabel = volume.label,
                        whitelistedPaths = whitelistPaths,
                        largeOldConfig = largeOldConfig,
                        throttlePolicyProvider = throttleProvider,
                    )
                }
                Result.success(scanResult)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (throwable: Throwable) {
                Result.failure(throwable)
            } finally {
                thermalMonitor.stop()
            }
        }

        return lockedResult
            ?: Result.failure(IllegalStateException("Proses audit lain sedang berjalan. Tunggu sebentar."))
    }
}
