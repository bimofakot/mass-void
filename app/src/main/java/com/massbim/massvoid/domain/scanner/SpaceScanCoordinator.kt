package com.massbim.massvoid.domain.scanner

import android.content.Context
import com.massbim.massvoid.data.local.MassVoidDatabase
import com.massbim.massvoid.data.local.dao.FileHashCacheDao
import com.massbim.massvoid.data.repository.WhitelistRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface ExploreScanOutcome {
    data class Success(val result: ExploreScanResult) : ExploreScanOutcome
    data class Failure(val throwable: Throwable) : ExploreScanOutcome
    data object Busy : ExploreScanOutcome
}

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

    private val jobLock = Any()

    @Volatile
    private var activeJob: Job? = null

    fun attachActiveJob(job: Job) {
        synchronized(jobLock) {
            activeJob = job
        }
    }

    fun cancelActiveScan() {
        val jobToCancel = synchronized(jobLock) {
            val current = activeJob
            activeJob = null
            current
        }
        jobToCancel?.cancel()
    }

    fun launchFallbackInScope(
        scope: CoroutineScope,
        volume: DetectedStorageVolume,
        overrideRoot: File? = null,
    ) {
        val job = scope.launch(start = CoroutineStart.LAZY) {
            executeScan(volume = volume, overrideRoot = overrideRoot)
        }
        attachActiveJob(job)
        val _ = job.start()
    }

    suspend fun executeScan(
        volume: DetectedStorageVolume,
        overrideRoot: File? = null,
        onProgressUpdate: suspend (ScanProgressState) -> Unit = {},
    ): SpaceAuditResult? {
        return scanMutex.withScanLock {
            val currentJob = currentCoroutineContext()[Job]
            synchronized(jobLock) {
                if (activeJob == null && currentJob != null) {
                    activeJob = currentJob
                }
            }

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
                clearActiveJobIfSame(currentJob)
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
                    estimatedVolumeUsedBytes = if (overrideRoot == null) volume.usedBytes else 0L,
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
                // Terapkan NonCancellable di dalam kunci scanMutex agar pembaruan status batal
                // selalu tuntas sebelum mutex terbuka untuk pemindaian berikutnya.
                withContext(NonCancellable) {
                    val cancelledState = _progressState.value.copy(
                        phase = ScanPhase.CANCELLED,
                        estimatedRemainingSeconds = null,
                    )
                    _progressState.value = cancelledState
                    onProgressUpdate(cancelledState)
                }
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
                clearActiveJobIfSame(currentJob)
            }
        }
    }

    suspend fun executeExploreScan(
        category: ExploreToolCategory,
        volume: DetectedStorageVolume,
        largeOldConfig: LargeOldFilterConfig = LargeOldFilterConfig(),
        overrideRoot: File? = null,
        onLockAcquired: suspend () -> Unit = {},
    ): ExploreScanOutcome {
        val lockedOutcome = scanMutex.withScanLock {
            val targetRoot = overrideRoot ?: volume.rootDirectory
                ?: return@withScanLock ExploreScanOutcome.Failure(
                    IllegalStateException("Folder volume tidak dapat diakses langsung."),
                )

            withContext(Dispatchers.Main.immediate) {
                onLockAcquired()
            }

            val thermalMonitor = AndroidThermalMonitor(appContext)
            thermalMonitor.start()
            try {
                val scanResult = runExploreCategoryAnalyzer(
                    category = category,
                    targetRoot = targetRoot,
                    volumeLabel = volume.label,
                    largeOldConfig = largeOldConfig,
                    throttlePolicyProvider = { thermalMonitor.currentPolicy() },
                )
                ExploreScanOutcome.Success(scanResult)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (throwable: Throwable) {
                ExploreScanOutcome.Failure(throwable)
            } finally {
                thermalMonitor.stop()
            }
        }

        return lockedOutcome ?: ExploreScanOutcome.Busy
    }

    private suspend fun runExploreCategoryAnalyzer(
        category: ExploreToolCategory,
        targetRoot: File,
        volumeLabel: String,
        largeOldConfig: LargeOldFilterConfig,
        throttlePolicyProvider: () -> ThrottlePolicySnapshot,
    ): ExploreScanResult {
        val whitelistPaths = whitelistRepository.getAllSnapshot()
            .map { it.canonicalPath }
            .toSet()

        return when (category) {
            ExploreToolCategory.DUPLICATE_FILES -> ExactDuplicateFinder(
                fileHashCacheDao = fileHashCacheDao,
            ).analyze(
                rootDirectory = targetRoot,
                volumeLabel = volumeLabel,
                whitelistedPaths = whitelistPaths,
                throttlePolicyProvider = throttlePolicyProvider,
            )
            ExploreToolCategory.SIMILAR_BLURRY_PHOTOS -> SimilarPhotoFinder(
                fileHashCacheDao = fileHashCacheDao,
            ).analyze(
                rootDirectory = targetRoot,
                volumeLabel = volumeLabel,
                whitelistedPaths = whitelistPaths,
                throttlePolicyProvider = throttlePolicyProvider,
            )
            ExploreToolCategory.SMART_APK_MANAGER -> SmartApkAnalyzer(
                context = appContext,
            ).analyze(
                rootDirectory = targetRoot,
                volumeLabel = volumeLabel,
                whitelistedPaths = whitelistPaths,
                throttlePolicyProvider = throttlePolicyProvider,
            )
            ExploreToolCategory.SCREENSHOT_MANAGER -> ScreenshotManagerAnalyzer.analyze(
                rootDirectory = targetRoot,
                volumeLabel = volumeLabel,
                whitelistedPaths = whitelistPaths,
                throttlePolicyProvider = throttlePolicyProvider,
            )
            ExploreToolCategory.CORPSE_FINDER -> CorpseFinderAnalyzer(
                context = appContext,
            ).analyze(
                rootDirectory = targetRoot,
                volumeLabel = volumeLabel,
                whitelistedPaths = whitelistPaths,
                throttlePolicyProvider = throttlePolicyProvider,
            )
            else -> SafeJunkScanner.scanCategory(
                category = category,
                rootDirectory = targetRoot,
                volumeLabel = volumeLabel,
                whitelistedPaths = whitelistPaths,
                largeOldConfig = largeOldConfig,
                throttlePolicyProvider = throttlePolicyProvider,
            )
        }
    }

    private fun clearActiveJobIfSame(currentJob: Job?) {
        synchronized(jobLock) {
            if (activeJob === currentJob) {
                activeJob = null
            }
        }
    }
}
