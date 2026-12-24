package com.massbim.massvoid.ui

import android.content.Context
import android.content.Intent
import com.massbim.massvoid.R
import com.massbim.massvoid.core.util.LocaleFormatters
import com.massbim.massvoid.core.util.suspendRunCatching
import com.massbim.massvoid.data.repository.AddWhitelistOutcome
import com.massbim.massvoid.data.repository.WhitelistRepository
import com.massbim.massvoid.domain.WhitelistMatcher
import com.massbim.massvoid.domain.appcontrol.ApkExtractionOutcome
import com.massbim.massvoid.domain.appcontrol.ApkExtractor
import com.massbim.massvoid.domain.appcontrol.AppControlAnalyzer
import com.massbim.massvoid.domain.appcontrol.AppControlFilterTab
import com.massbim.massvoid.domain.appcontrol.AppControlSortOrder
import com.massbim.massvoid.domain.appcontrol.AppControlUiSession
import com.massbim.massvoid.domain.appcontrol.InstalledAppRecord
import com.massbim.massvoid.domain.appcontrol.UsageAccessHelper
import com.massbim.massvoid.domain.scanner.AndroidThermalMonitor
import com.massbim.massvoid.domain.scanner.DetectedStorageVolume
import com.massbim.massvoid.domain.scanner.ExploreToolCategory
import com.massbim.massvoid.domain.scanner.SpaceScanCoordinator
import com.massbim.massvoid.domain.scanner.ThrottlePolicySnapshot
import com.massbim.massvoid.domain.squeezer.CompressionPreset
import com.massbim.massvoid.domain.squeezer.MediaSqueezerEngine
import com.massbim.massvoid.domain.squeezer.SqueezerFilterMode
import com.massbim.massvoid.domain.swiper.SwipeDeckItem
import com.massbim.massvoid.domain.swiper.SwipeDeckSortOrder
import com.massbim.massvoid.domain.swiper.SwipeDecision
import com.massbim.massvoid.domain.swiper.SwipeDeclutterEngine
import com.massbim.massvoid.domain.swiper.SwipeDeclutterScanner
import com.massbim.massvoid.domain.swiper.SwipeSourceFilter
import com.massbim.massvoid.domain.trash.CleanupValidationSummary
import com.massbim.massvoid.domain.trash.HybridTrashEngine
import com.massbim.massvoid.ui.screens.explore.ExploreScanUiState
import com.massbim.massvoid.ui.screens.explore.V07ToolsActions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Delegasi terpisah untuk orkestrasi fitur v0.7.0 (Swipe Declutter, Media Squeezer, & AppControl)
 * agar MainViewModel tetap ringkas dan modular.
 */
class V07ToolsDelegate(
    private val appContext: Context,
    private val scope: CoroutineScope,
    private val exploreUiState: MutableStateFlow<ExploreScanUiState>,
    private val scanCoordinator: SpaceScanCoordinator,
    private val whitelistRepository: WhitelistRepository,
    private val hybridTrashEngine: HybridTrashEngine,
    private val mediaSqueezerEngine: MediaSqueezerEngine,
    private val appControlAnalyzer: AppControlAnalyzer,
    private val onEmitSnackbar: (Int, List<Any>) -> Unit,
    private val onEmitRawSnackbar: (String) -> Unit,
    private val onRequestCleanupDialog: (CleanupValidationSummary, String) -> Unit,
    private val onAfterStorageMutated: suspend () -> Unit,
) {

    private val jobLock = Any()
    private var activeScanJob: Job? = null

    fun cancelActiveJobs() {
        val jobToCancel = synchronized(jobLock) {
            val current = activeScanJob
            activeScanJob = null
            current
        }
        jobToCancel?.cancel()
    }

    fun launchTool(
        category: ExploreToolCategory,
        activeVolume: DetectedStorageVolume?,
        onCategoryStarted: () -> Unit = {},
    ) {
        when (category) {
            ExploreToolCategory.SWIPE_DECLUTTER -> startSwipeDeclutter(activeVolume, onCategoryStarted)
            ExploreToolCategory.MEDIA_SQUEEZER -> startMediaSqueezer(activeVolume, onCategoryStarted)
            ExploreToolCategory.APP_CONTROL -> startAppControl(onCategoryStarted)
            else -> Unit
        }
    }

    private fun isBusyWithScan(): Boolean {
        val hasActiveJob = synchronized(jobLock) { activeScanJob?.isActive == true }
        return hasActiveJob || scanCoordinator.scanMutex.isLocked.value
    }

    private fun startLockedVolumeScan(
        category: ExploreToolCategory,
        activeVolume: DetectedStorageVolume?,
        onCategoryStarted: () -> Unit,
        scanner: suspend (
            rootDir: File,
            volumeLabel: String,
            whitelist: Set<String>,
            throttle: () -> ThrottlePolicySnapshot,
        ) -> ExploreScanUiState,
    ) {
        val rootDir = activeVolume?.rootDirectory
        if (activeVolume == null || rootDir == null) {
            exploreUiState.value = ExploreScanUiState.Error(
                category = category,
                message = appContext.getString(R.string.v07_volume_unavailable),
            )
            return
        }
        if (isBusyWithScan()) {
            onEmitSnackbar(R.string.v07_scan_busy, emptyList())
            return
        }

        lateinit var launchedJob: Job
        launchedJob = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val result = scanCoordinator.scanMutex.withScanLock {
                    withContext(Dispatchers.Main.immediate) {
                        onCategoryStarted()
                        exploreUiState.value = ExploreScanUiState.Scanning(
                            category = category,
                            volumeLabel = activeVolume.label,
                        )
                    }
                    val thermalMonitor = AndroidThermalMonitor(appContext)
                    thermalMonitor.start()
                    try {
                        val whitelist = whitelistRepository.getAllSnapshot()
                            .map { it.canonicalPath }
                            .toSet()
                        Result.success(
                            scanner(rootDir, activeVolume.label, whitelist) {
                                thermalMonitor.currentPolicy()
                            },
                        )
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (t: Throwable) {
                        Result.failure(t)
                    } finally {
                        thermalMonitor.stop()
                    }
                }

                if (result == null) {
                    onEmitSnackbar(R.string.v07_scan_busy, emptyList())
                    return@launch
                }

                result.onSuccess { readyState ->
                    exploreUiState.value = readyState
                }.onFailure { err ->
                    exploreUiState.value = ExploreScanUiState.Error(
                        category = category,
                        message = err.message ?: appContext.getString(R.string.v07_scan_failed),
                    )
                }
            } finally {
                synchronized(jobLock) {
                    if (activeScanJob === launchedJob) {
                        activeScanJob = null
                    }
                }
            }
        }
        synchronized(jobLock) {
            activeScanJob = launchedJob
        }
        val _ = launchedJob.start()
    }

    private fun startSwipeDeclutter(
        activeVolume: DetectedStorageVolume?,
        onCategoryStarted: () -> Unit,
    ) {
        startLockedVolumeScan(
            category = ExploreToolCategory.SWIPE_DECLUTTER,
            activeVolume = activeVolume,
            onCategoryStarted = onCategoryStarted,
        ) { rootDir, volumeLabel, whitelist, throttle ->
            val session = SwipeDeclutterScanner.scanMediaDeck(
                rootDirectory = rootDir,
                volumeLabel = volumeLabel,
                whitelistedPaths = whitelist,
                throttlePolicyProvider = throttle,
            )
            ExploreScanUiState.SwipeDeclutter(session)
        }
    }

    private fun startMediaSqueezer(
        activeVolume: DetectedStorageVolume?,
        onCategoryStarted: () -> Unit,
    ) {
        startLockedVolumeScan(
            category = ExploreToolCategory.MEDIA_SQUEEZER,
            activeVolume = activeVolume,
            onCategoryStarted = onCategoryStarted,
        ) { rootDir, volumeLabel, whitelist, throttle ->
            val session = mediaSqueezerEngine.scanCandidates(
                rootDirectory = rootDir,
                volumeLabel = volumeLabel,
                whitelistedPaths = whitelist,
                throttlePolicyProvider = throttle,
            )
            ExploreScanUiState.MediaSqueezer(session)
        }
    }

    private fun startAppControl(onCategoryStarted: () -> Unit = {}) {
        val previousSession = (exploreUiState.value as? ExploreScanUiState.AppControl)?.session
        if (previousSession == null && isBusyWithScan()) {
            onEmitSnackbar(R.string.v07_scan_busy, emptyList())
            return
        }
        onCategoryStarted()
        if (previousSession == null) {
            exploreUiState.value = ExploreScanUiState.Scanning(
                category = ExploreToolCategory.APP_CONTROL,
                volumeLabel = appContext.getString(R.string.appcontrol_title),
            )
        } else {
            cancelActiveJobs()
        }

        lateinit var appControlJob: Job
        appControlJob = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val result = suspendRunCatching {
                    appControlAnalyzer.inspectInstalledApps()
                }
                result.onSuccess { snapshot ->
                    val nextSession = previousSession?.copy(snapshot = snapshot)
                        ?: AppControlUiSession(snapshot = snapshot)
                    exploreUiState.value = ExploreScanUiState.AppControl(nextSession)
                }.onFailure { err ->
                    exploreUiState.value = ExploreScanUiState.Error(
                        category = ExploreToolCategory.APP_CONTROL,
                        message = err.message ?: appContext.getString(R.string.v07_scan_failed),
                    )
                }
            } finally {
                synchronized(jobLock) {
                    if (activeScanJob === appControlJob) {
                        activeScanJob = null
                    }
                }
            }
        }
        synchronized(jobLock) {
            activeScanJob = appControlJob
        }
        val _ = appControlJob.start()
    }

    fun pruneMissingSwiperItems() {
        val swiper = exploreUiState.value as? ExploreScanUiState.SwipeDeclutter ?: return
        val pruned = SwipeDeclutterEngine.pruneMissingOrProcessedItems(swiper.session) { item ->
            File(item.canonicalPath).exists()
        }
        exploreUiState.value = ExploreScanUiState.SwipeDeclutter(pruned)
    }

    fun buildActions(): V07ToolsActions = V07ToolsActions(
        onSwipeDecision = ::onSwipeDecision,
        onSwipeUndo = ::onSwipeUndo,
        onSwipeResetSession = ::onSwipeResetSession,
        onSwipeFilterChange = ::onSwipeFilterChange,
        onSwipeSortChange = ::onSwipeSortChange,
        onSwipeProtectFolder = ::onSwipeProtectFolder,
        onSwipeProcessTrashQueue = ::onSwipeProcessTrashQueue,
        onSqueezerToggleCandidate = ::onSqueezerToggleCandidate,
        onSqueezerSelectAllReady = ::onSqueezerSelectAllReady,
        onSqueezerClearSelection = ::onSqueezerClearSelection,
        onSqueezerSelectPreset = ::onSqueezerSelectPreset,
        onSqueezerToggleProtectMotionHdr = ::onSqueezerToggleProtectMotionHdr,
        onSqueezerToggleBackupToTrash = ::onSqueezerToggleBackupToTrash,
        onSqueezerFilterChange = ::onSqueezerFilterChange,
        onSqueezerExecuteCompress = ::onSqueezerExecuteCompress,
        onAppControlRefresh = ::startAppControl,
        onAppControlRequestUsageAccess = ::onRequestUsageAccess,
        onAppControlTabChange = ::onAppControlTabChange,
        onAppControlSortChange = ::onAppControlSortChange,
        onAppControlUnusedThresholdChange = ::onAppControlUnusedThresholdChange,
        onAppControlToggleSystemApps = ::onAppControlToggleSystemApps,
        onAppControlSearchQueryChange = ::onAppControlSearchQueryChange,
        onAppControlExtractApk = ::onExtractApk,
        onAppControlShareApk = ::onShareApk,
        onAppControlOpenAppInfo = ::onOpenAppInfo,
        onAppControlUninstallApp = ::onUninstallApp,
    )

    private fun onSwipeDecision(decision: SwipeDecision) {
        val state = exploreUiState.value as? ExploreScanUiState.SwipeDeclutter ?: return
        exploreUiState.value = ExploreScanUiState.SwipeDeclutter(
            SwipeDeclutterEngine.applyDecision(state.session, decision),
        )
    }

    private fun onSwipeUndo() {
        val state = exploreUiState.value as? ExploreScanUiState.SwipeDeclutter ?: return
        exploreUiState.value = ExploreScanUiState.SwipeDeclutter(
            SwipeDeclutterEngine.undoLastDecision(state.session),
        )
    }

    private fun onSwipeResetSession() {
        val state = exploreUiState.value as? ExploreScanUiState.SwipeDeclutter ?: return
        exploreUiState.value = ExploreScanUiState.SwipeDeclutter(
            SwipeDeclutterEngine.resetSessionDecisions(state.session),
        )
    }

    private fun onSwipeFilterChange(filter: SwipeSourceFilter) {
        val state = exploreUiState.value as? ExploreScanUiState.SwipeDeclutter ?: return
        exploreUiState.value = ExploreScanUiState.SwipeDeclutter(
            SwipeDeclutterEngine.updateFilter(state.session, filter),
        )
    }

    private fun onSwipeSortChange(sortOrder: SwipeDeckSortOrder) {
        val state = exploreUiState.value as? ExploreScanUiState.SwipeDeclutter ?: return
        exploreUiState.value = ExploreScanUiState.SwipeDeclutter(
            SwipeDeclutterEngine.updateSortOrder(state.session, sortOrder),
        )
    }

    private fun onSwipeProtectFolder(item: SwipeDeckItem) {
        scope.launch {
            val normalized = WhitelistMatcher.normalizePath(item.parentFolderPath)
            val displayName = WhitelistMatcher.extractFolderDisplayName(normalized)
            when (whitelistRepository.addFolder(normalized, displayName, treeUriString = null)) {
                is AddWhitelistOutcome.Added,
                is AddWhitelistOutcome.Duplicate -> {
                    val current = exploreUiState.value as? ExploreScanUiState.SwipeDeclutter
                    if (current != null) {
                        exploreUiState.value = ExploreScanUiState.SwipeDeclutter(
                            SwipeDeclutterEngine.excludeProtectedFolder(current.session, normalized),
                        )
                    }
                    onEmitSnackbar(R.string.explore_whitelist_protected_snackbar, listOf(displayName))
                }
                is AddWhitelistOutcome.InvalidPath -> {
                    onEmitSnackbar(R.string.whitelist_saf_unresolvable, emptyList())
                }
            }
        }
    }

    private fun onSwipeProcessTrashQueue() {
        val state = exploreUiState.value as? ExploreScanUiState.SwipeDeclutter ?: return
        val candidates = state.session.markedForTrashItems.map { it.toScanFindingItem() }
        if (candidates.isEmpty()) return

        scope.launch {
            val summary = withContext(Dispatchers.IO) {
                hybridTrashEngine.validateCandidates(candidates)
            }
            if (summary.validItems.isEmpty()) {
                onEmitSnackbar(R.string.cleanup_snackbar_all_stale, emptyList())
                pruneMissingSwiperItems()
                return@launch
            }
            onRequestCleanupDialog(summary, ExploreToolCategory.SWIPE_DECLUTTER.id)
        }
    }

    private fun onSqueezerToggleCandidate(id: String) {
        val state = exploreUiState.value as? ExploreScanUiState.MediaSqueezer ?: return
        if (state.session.isCompressing) return
        val candidate = state.session.candidates.firstOrNull { it.id == id } ?: return
        if (!state.session.isCandidateSelectable(candidate)) {
            onEmitSnackbar(R.string.squeezer_locked_snackbar, emptyList())
            return
        }
        val nextSelected = if (id in state.session.selectedIds) {
            state.session.selectedIds - id
        } else {
            state.session.selectedIds + id
        }
        exploreUiState.value = ExploreScanUiState.MediaSqueezer(
            state.session.copy(selectedIds = nextSelected),
        )
    }

    private fun onSqueezerSelectAllReady() {
        val state = exploreUiState.value as? ExploreScanUiState.MediaSqueezer ?: return
        if (state.session.isCompressing) return
        val readyIds = state.session.candidates
            .filter { state.session.isCandidateSelectable(it) }
            .map { it.id }
            .toSet()
        exploreUiState.value = ExploreScanUiState.MediaSqueezer(
            state.session.copy(selectedIds = readyIds),
        )
    }

    private fun onSqueezerClearSelection() {
        val state = exploreUiState.value as? ExploreScanUiState.MediaSqueezer ?: return
        if (state.session.isCompressing) return
        exploreUiState.value = ExploreScanUiState.MediaSqueezer(
            state.session.copy(selectedIds = emptySet()),
        )
    }

    private fun onSqueezerSelectPreset(preset: CompressionPreset) {
        val state = exploreUiState.value as? ExploreScanUiState.MediaSqueezer ?: return
        if (state.session.isCompressing) return
        exploreUiState.value = ExploreScanUiState.MediaSqueezer(
            state.session.copy(preset = preset),
        )
    }

    private fun onSqueezerToggleProtectMotionHdr(enabled: Boolean) {
        val state = exploreUiState.value as? ExploreScanUiState.MediaSqueezer ?: return
        if (state.session.isCompressing) return
        val updated = state.session.copy(protectMotionAndHdr = enabled)
        val validSelection = updated.selectedIds.filter { id ->
            val candidate = updated.candidates.firstOrNull { it.id == id }
            candidate != null && updated.isCandidateSelectable(candidate)
        }.toSet()
        exploreUiState.value = ExploreScanUiState.MediaSqueezer(
            updated.copy(selectedIds = validSelection),
        )
    }

    private fun onSqueezerToggleBackupToTrash(enabled: Boolean) {
        val state = exploreUiState.value as? ExploreScanUiState.MediaSqueezer ?: return
        if (state.session.isCompressing) return
        exploreUiState.value = ExploreScanUiState.MediaSqueezer(
            state.session.copy(backupOriginalToTrash = enabled),
        )
    }

    private fun onSqueezerFilterChange(mode: SqueezerFilterMode) {
        val state = exploreUiState.value as? ExploreScanUiState.MediaSqueezer ?: return
        exploreUiState.value = ExploreScanUiState.MediaSqueezer(
            state.session.copy(filterMode = mode),
        )
    }

    private fun onSqueezerExecuteCompress() {
        val state = exploreUiState.value as? ExploreScanUiState.MediaSqueezer ?: return
        if (state.session.isCompressing) return
        val targets = state.session.activeSelectedCandidates
        if (targets.isEmpty()) return

        exploreUiState.value = ExploreScanUiState.MediaSqueezer(
            state.session.copy(isCompressing = true, lastSummary = null),
        )

        scope.launch {
            val summary = mediaSqueezerEngine.compressCandidates(
                candidates = targets,
                preset = state.session.preset,
                protectMotionAndHdr = state.session.protectMotionAndHdr,
                backupOriginalToTrash = state.session.backupOriginalToTrash,
                onProgress = { progress ->
                    val current = (exploreUiState.value as? ExploreScanUiState.MediaSqueezer)?.session
                    if (current != null) {
                        exploreUiState.value = ExploreScanUiState.MediaSqueezer(
                            current.copy(progress = progress),
                        )
                    }
                },
            )

            val latest = (exploreUiState.value as? ExploreScanUiState.MediaSqueezer)?.session
            if (latest != null) {
                // Segarkan ukuran blok disk kandidat setelah kompresi
                val refreshedCandidates = withContext(Dispatchers.IO) {
                    latest.candidates.map { candidate ->
                        val f = File(candidate.canonicalPath)
                        if (f.isFile) {
                            val measured = com.massbim.massvoid.core.util.DiskBlockStat.measureFile(f)
                            candidate.copy(
                                diskBytes = measured.allocatedBlockBytes,
                                logicalBytes = measured.logicalBytes,
                                lastModifiedEpochMs = f.lastModified(),
                            )
                        } else {
                            candidate
                        }
                    }
                }
                exploreUiState.value = ExploreScanUiState.MediaSqueezer(
                    latest.copy(
                        candidates = refreshedCandidates,
                        selectedIds = emptySet(),
                        isCompressing = false,
                        progress = null,
                        lastSummary = summary,
                    ),
                )
            }

            onAfterStorageMutated()
            if (summary.compressedCount > 0) {
                val savedText = LocaleFormatters.formatFileSizeDisplay(appContext, summary.savedDiskBytes)
                onEmitSnackbar(
                    R.string.squeezer_snackbar_done,
                    listOf(summary.compressedCount, savedText),
                )
            } else {
                onEmitSnackbar(R.string.squeezer_snackbar_no_savings, emptyList())
            }
        }
    }

    private fun onRequestUsageAccess() {
        val opened = UsageAccessHelper.openUsageAccessSettings(appContext)
        if (!opened) {
            onEmitSnackbar(R.string.appcontrol_settings_unavailable, emptyList())
        }
    }

    private fun onAppControlTabChange(tab: AppControlFilterTab) {
        val state = exploreUiState.value as? ExploreScanUiState.AppControl ?: return
        exploreUiState.value = ExploreScanUiState.AppControl(
            state.session.copy(activeTab = tab),
        )
    }

    private fun onAppControlSortChange(sortOrder: AppControlSortOrder) {
        val state = exploreUiState.value as? ExploreScanUiState.AppControl ?: return
        exploreUiState.value = ExploreScanUiState.AppControl(
            state.session.copy(sortOrder = sortOrder),
        )
    }

    private fun onAppControlUnusedThresholdChange(days: Int) {
        val state = exploreUiState.value as? ExploreScanUiState.AppControl ?: return
        exploreUiState.value = ExploreScanUiState.AppControl(
            state.session.copy(unusedThresholdDays = days),
        )
    }

    private fun onAppControlToggleSystemApps(include: Boolean) {
        val state = exploreUiState.value as? ExploreScanUiState.AppControl ?: return
        exploreUiState.value = ExploreScanUiState.AppControl(
            state.session.copy(includeSystemApps = include),
        )
    }

    private fun onAppControlSearchQueryChange(query: String) {
        val state = exploreUiState.value as? ExploreScanUiState.AppControl ?: return
        exploreUiState.value = ExploreScanUiState.AppControl(
            state.session.copy(searchQuery = query),
        )
    }

    private fun onExtractApk(app: InstalledAppRecord) {
        val current = exploreUiState.value as? ExploreScanUiState.AppControl ?: return
        if (current.session.extractingPackageName != null) return
        exploreUiState.value = ExploreScanUiState.AppControl(
            current.session.copy(extractingPackageName = app.packageName),
        )

        scope.launch {
            val outcome = ApkExtractor.extractToDownloads(appContext, app)
            val latest = exploreUiState.value as? ExploreScanUiState.AppControl
            if (latest != null) {
                exploreUiState.value = ExploreScanUiState.AppControl(
                    latest.session.copy(extractingPackageName = null),
                )
            }
            when (outcome) {
                is ApkExtractionOutcome.Success -> {
                    val sizeText = LocaleFormatters.formatFileSizeDisplay(appContext, outcome.totalBytes)
                    onEmitSnackbar(
                        R.string.appcontrol_extract_success,
                        listOf(outcome.outputLocationLabel, sizeText),
                    )
                }
                is ApkExtractionOutcome.Failure -> {
                    onEmitRawSnackbar(outcome.message)
                }
            }
        }
    }

    private fun onShareApk(app: InstalledAppRecord) {
        val current = exploreUiState.value as? ExploreScanUiState.AppControl ?: return
        if (current.session.extractingPackageName != null) return
        exploreUiState.value = ExploreScanUiState.AppControl(
            current.session.copy(extractingPackageName = app.packageName),
        )

        scope.launch {
            val sharePair = ApkExtractor.prepareShareUri(appContext, app)
            val latest = exploreUiState.value as? ExploreScanUiState.AppControl
            if (latest != null) {
                exploreUiState.value = ExploreScanUiState.AppControl(
                    latest.session.copy(extractingPackageName = null),
                )
            }
            if (sharePair == null) {
                onEmitSnackbar(R.string.appcontrol_share_failed, emptyList())
                return@launch
            }
            val (uri, mimeType) = sharePair
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(
                shareIntent,
                appContext.getString(R.string.appcontrol_share_chooser_title, app.appLabel),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

            val launched = runCatching {
                appContext.startActivity(chooser)
                true
            }.getOrDefault(false)
            if (!launched) {
                onEmitSnackbar(R.string.appcontrol_share_failed, emptyList())
            }
        }
    }

    private fun onOpenAppInfo(app: InstalledAppRecord) {
        val opened = UsageAccessHelper.openAppDetailsSettings(appContext, app.packageName)
        if (!opened) {
            onEmitSnackbar(R.string.appcontrol_settings_unavailable, emptyList())
        }
    }

    private fun onUninstallApp(app: InstalledAppRecord) {
        val opened = UsageAccessHelper.launchUninstallPrompt(appContext, app.packageName)
        if (!opened) {
            onEmitSnackbar(R.string.appcontrol_settings_unavailable, emptyList())
        }
    }
}
