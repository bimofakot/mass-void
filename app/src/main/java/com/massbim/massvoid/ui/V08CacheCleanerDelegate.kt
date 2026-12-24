package com.massbim.massvoid.ui

import android.content.Context
import com.massbim.massvoid.R
import com.massbim.massvoid.core.util.LocaleFormatters
import com.massbim.massvoid.core.util.suspendRunCatching
import com.massbim.massvoid.domain.appcontrol.UsageAccessHelper
import com.massbim.massvoid.domain.cachecleaner.AppCacheRecord
import com.massbim.massvoid.domain.cachecleaner.BatchCacheCleanCoordinator
import com.massbim.massvoid.domain.cachecleaner.CacheCleanSessionSummary
import com.massbim.massvoid.domain.cachecleaner.CacheCleanerMode
import com.massbim.massvoid.domain.cachecleaner.CacheCleanerSortOrder
import com.massbim.massvoid.domain.cachecleaner.CacheCleanerUiSession
import com.massbim.massvoid.domain.cachecleaner.CacheStatsReader
import com.massbim.massvoid.domain.cachecleaner.GuidedCacheSession
import com.massbim.massvoid.domain.cachecleaner.GuidedQueueItemState
import com.massbim.massvoid.domain.scanner.ExploreToolCategory
import com.massbim.massvoid.domain.scanner.ShizukuBridge
import com.massbim.massvoid.domain.scanner.ShizukuConnectOutcome
import com.massbim.massvoid.ui.screens.explore.ExploreScanUiState
import com.massbim.massvoid.ui.screens.explore.V08CacheCleanerActions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Delegasi orkestrasi v0.8.0 Dual-Mode App Cache Cleaner (Non-Root).
 */
class V08CacheCleanerDelegate(
    private val appContext: Context,
    private val scope: CoroutineScope,
    private val exploreUiState: MutableStateFlow<ExploreScanUiState>,
    private val cacheStatsReader: CacheStatsReader,
    private val batchCoordinator: BatchCacheCleanCoordinator,
    private val onEmitSnackbar: (Int, List<Any>) -> Unit,
    private val onAfterStorageMutated: suspend () -> Unit,
) {

    private val loadJobLock = Any()
    private var loadJob: Job? = null
    private var batchJob: Job? = null
    private var guidedFinishJob: Job? = null
    private var guidedStartedAtMs: Long = 0L

    init {
        scope.launch {
            batchCoordinator.sessionState.collect { batchState ->
                val current = exploreUiState.value as? ExploreScanUiState.AppCacheCleaner ?: return@collect
                exploreUiState.value = ExploreScanUiState.AppCacheCleaner(
                    current.session.copy(batchState = batchState),
                )
            }
        }
    }

    fun cancelActiveJobs() {
        val jobToCancel = synchronized(loadJobLock) {
            val current = loadJob
            loadJob = null
            current
        }
        jobToCancel?.cancel()
    }

    fun launchCacheCleaner() {
        val previous = (exploreUiState.value as? ExploreScanUiState.AppCacheCleaner)?.session
        if (previous?.batchState?.isRunning == true) return
        val hasActiveLoad = synchronized(loadJobLock) { loadJob?.isActive == true }
        if (previous != null && hasActiveLoad) return

        if (previous == null) {
            exploreUiState.value = ExploreScanUiState.Scanning(
                category = ExploreToolCategory.APP_CACHE_CLEANER,
                volumeLabel = appContext.getString(R.string.cache_cleaner_title),
            )
        } else {
            cancelActiveJobs()
        }

        lateinit var currentLoadJob: Job
        currentLoadJob = scope.launch(start = CoroutineStart.LAZY) {
            try {
                suspendRunCatching {
                    cacheStatsReader.readSnapshot()
            }.onSuccess { snapshot ->
                val existingGuided = previous?.guidedSession?.let { guided ->
                    val refreshedItems = guided.items.map { item ->
                        val updatedBytes = snapshot.apps
                            .firstOrNull { it.packageName == item.packageName }
                            ?.cacheBytes
                            ?: item.currentCacheBytes
                        val verifiedCleared = item.isVerifiedCleared ||
                            (item.isOpenedOnce && updatedBytes < item.initialCacheBytes) ||
                            (item.isOpenedOnce && updatedBytes == 0L)
                        item.copy(
                            currentCacheBytes = updatedBytes,
                            isVerifiedCleared = verifiedCleared,
                        )
                    }
                    guided.copy(items = refreshedItems)
                }

                val defaultSelected = if (previous == null && snapshot.hasUsageAccess) {
                    snapshot.apps
                        .filter { !it.isSystemApp && it.cacheBytes > 0L }
                        .take(5)
                        .map { it.packageName }
                        .toSet()
                } else {
                    val availablePkgs = snapshot.apps.map { it.packageName }.toSet()
                    previous?.selectedPackages?.intersect(availablePkgs).orEmpty()
                }

                val nextMode = when {
                    previous != null -> {
                        if (previous.selectedMode == CacheCleanerMode.ACCESSIBILITY_BATCH &&
                            snapshot.protectionState.isBatchAccessibilityBlockedBySystem
                        ) {
                            CacheCleanerMode.UNIVERSAL_GUIDED
                        } else {
                            previous.selectedMode
                        }
                    }
                    else -> CacheCleanerMode.UNIVERSAL_GUIDED
                }

                val nextSession = previous?.copy(
                    snapshot = snapshot,
                    selectedMode = nextMode,
                    selectedPackages = defaultSelected,
                    guidedSession = existingGuided,
                ) ?: CacheCleanerUiSession(
                    snapshot = snapshot,
                    selectedMode = nextMode,
                    selectedPackages = defaultSelected,
                    batchState = batchCoordinator.sessionState.value,
                )

                exploreUiState.value = ExploreScanUiState.AppCacheCleaner(nextSession)
            }.onFailure { err ->
                exploreUiState.value = ExploreScanUiState.Error(
                    category = ExploreToolCategory.APP_CACHE_CLEANER,
                    message = err.message ?: appContext.getString(R.string.v07_scan_failed),
                )
            }
            } finally {
                synchronized(loadJobLock) {
                    if (loadJob === currentLoadJob) {
                        loadJob = null
                    }
                }
            }
        }
        synchronized(loadJobLock) {
            loadJob = currentLoadJob
        }
        val _ = currentLoadJob.start()
    }

    fun buildActions(): V08CacheCleanerActions = V08CacheCleanerActions(
        onRefresh = ::launchCacheCleaner,
        onRequestUsageAccess = ::onRequestUsageAccess,
        onSelectMode = ::onSelectMode,
        onTogglePackage = ::onTogglePackage,
        onSelectAllVisible = ::onSelectAllVisible,
        onClearSelection = ::onClearSelection,
        onSortChange = ::onSortChange,
        onToggleSystemApps = ::onToggleSystemApps,
        onToggleOnlyClearable = ::onToggleOnlyClearable,
        onSearchQueryChange = ::onSearchQueryChange,
        onOpenSingleAppInfo = ::onOpenSingleAppInfo,
        onStartPrimaryAction = ::onStartPrimaryAction,
        onOpenSelfAppDetails = ::onOpenSelfAppDetails,
        onOpenAccessibilitySettings = ::onOpenAccessibilitySettings,
        onConnectShizuku = ::onConnectShizuku,
        onGuidedOpenCurrentAppInfo = ::onGuidedOpenCurrentAppInfo,
        onGuidedNextApp = ::onGuidedNextApp,
        onGuidedFinish = ::onGuidedFinish,
        onStopBatch = ::onStopBatch,
    )

    private fun onRequestUsageAccess() {
        val opened = UsageAccessHelper.openUsageAccessSettings(appContext)
        if (!opened) {
            onEmitSnackbar(R.string.appcontrol_settings_unavailable, emptyList())
        }
    }

    private fun onSelectMode(mode: CacheCleanerMode) {
        val current = exploreUiState.value as? ExploreScanUiState.AppCacheCleaner ?: return
        if (current.session.batchState.isRunning) return

        val resolvedMode = if (
            mode == CacheCleanerMode.ACCESSIBILITY_BATCH &&
            current.session.snapshot.protectionState.isBatchAccessibilityBlockedBySystem
        ) {
            onEmitSnackbar(R.string.cache_cleaner_adv_prot_title, emptyList())
            CacheCleanerMode.UNIVERSAL_GUIDED
        } else {
            mode
        }

        exploreUiState.value = ExploreScanUiState.AppCacheCleaner(
            current.session.copy(selectedMode = resolvedMode),
        )
    }

    private fun onTogglePackage(packageName: String) {
        val current = exploreUiState.value as? ExploreScanUiState.AppCacheCleaner ?: return
        if (current.session.batchState.isRunning) return
        val next = if (packageName in current.session.selectedPackages) {
            current.session.selectedPackages - packageName
        } else {
            current.session.selectedPackages + packageName
        }
        exploreUiState.value = ExploreScanUiState.AppCacheCleaner(
            current.session.copy(selectedPackages = next),
        )
    }

    private fun onSelectAllVisible(visibleApps: List<AppCacheRecord>) {
        val current = exploreUiState.value as? ExploreScanUiState.AppCacheCleaner ?: return
        if (current.session.batchState.isRunning) return
        val visiblePkgs = visibleApps.map { it.packageName }.toSet()
        exploreUiState.value = ExploreScanUiState.AppCacheCleaner(
            current.session.copy(selectedPackages = current.session.selectedPackages + visiblePkgs),
        )
    }

    private fun onClearSelection() {
        val current = exploreUiState.value as? ExploreScanUiState.AppCacheCleaner ?: return
        if (current.session.batchState.isRunning) return
        exploreUiState.value = ExploreScanUiState.AppCacheCleaner(
            current.session.copy(selectedPackages = emptySet()),
        )
    }

    private fun onSortChange(sortOrder: CacheCleanerSortOrder) {
        val current = exploreUiState.value as? ExploreScanUiState.AppCacheCleaner ?: return
        exploreUiState.value = ExploreScanUiState.AppCacheCleaner(
            current.session.copy(sortOrder = sortOrder),
        )
    }

    private fun onToggleSystemApps(include: Boolean) {
        val current = exploreUiState.value as? ExploreScanUiState.AppCacheCleaner ?: return
        exploreUiState.value = ExploreScanUiState.AppCacheCleaner(
            current.session.copy(includeSystemApps = include),
        )
    }

    private fun onToggleOnlyClearable(onlyClearable: Boolean) {
        val current = exploreUiState.value as? ExploreScanUiState.AppCacheCleaner ?: return
        exploreUiState.value = ExploreScanUiState.AppCacheCleaner(
            current.session.copy(onlyClearableCache = onlyClearable),
        )
    }

    private fun onSearchQueryChange(query: String) {
        val current = exploreUiState.value as? ExploreScanUiState.AppCacheCleaner ?: return
        exploreUiState.value = ExploreScanUiState.AppCacheCleaner(
            current.session.copy(searchQuery = query),
        )
    }

    private fun onOpenSingleAppInfo(app: AppCacheRecord) {
        val opened = UsageAccessHelper.openAppDetailsSettings(appContext, app.packageName)
        if (!opened) {
            onEmitSnackbar(R.string.appcontrol_settings_unavailable, emptyList())
        }
    }

    private fun onOpenSelfAppDetails() {
        val opened = BatchCacheCleanCoordinator.openSelfAppDetails(appContext)
        if (!opened) {
            onEmitSnackbar(R.string.appcontrol_settings_unavailable, emptyList())
        }
    }

    private fun onOpenAccessibilitySettings() {
        val opened = BatchCacheCleanCoordinator.openAccessibilitySettings(appContext)
        if (!opened) {
            onEmitSnackbar(R.string.appcontrol_settings_unavailable, emptyList())
        }
    }

    private fun onConnectShizuku() {
        scope.launch {
            when (withContext(Dispatchers.IO) { ShizukuBridge.initiateConnection(appContext) }) {
                ShizukuConnectOutcome.ALREADY_READY -> launchCacheCleaner()
                ShizukuConnectOutcome.PERMISSION_REQUESTED -> Unit
                ShizukuConnectOutcome.LAUNCHED_APP,
                ShizukuConnectOutcome.NOT_RUNNING,
                -> onEmitSnackbar(R.string.explore_corpse_shizuku_not_running, emptyList())
                ShizukuConnectOutcome.NOT_INSTALLED ->
                    onEmitSnackbar(R.string.explore_corpse_shizuku_not_installed, emptyList())
            }
        }
    }

    private fun onStartPrimaryAction() {
        val current = exploreUiState.value as? ExploreScanUiState.AppCacheCleaner ?: return
        val session = current.session
        if (session.batchState.isRunning) return

        val targets = session.snapshot.apps.filter { it.packageName in session.selectedPackages }
        if (targets.isEmpty()) return

        when (session.selectedMode) {
            CacheCleanerMode.UNIVERSAL_GUIDED -> startUniversalGuidedSession(targets)
            CacheCleanerMode.ACCESSIBILITY_BATCH -> {
                if (session.snapshot.protectionState.isBatchAccessibilityBlockedBySystem) {
                    onEmitSnackbar(R.string.cache_cleaner_adv_prot_title, emptyList())
                    exploreUiState.value = ExploreScanUiState.AppCacheCleaner(
                        session.copy(selectedMode = CacheCleanerMode.UNIVERSAL_GUIDED),
                    )
                    startUniversalGuidedSession(targets)
                    return
                }
                if (!session.snapshot.protectionState.isAccessibilityEnabled) {
                    onEmitSnackbar(R.string.cache_cleaner_snackbar_a11y_required, emptyList())
                    onOpenAccessibilitySettings()
                    return
                }
                startBatchJob(targets = targets, useShizuku = false)
            }
            CacheCleanerMode.SHIZUKU_BATCH -> {
                scope.launch {
                    val isLiveReady = withContext(Dispatchers.IO) {
                        ShizukuBridge.inspectStatus(appContext).isReadyForPrivilegedScan
                    }
                    if (!isLiveReady) {
                        onEmitSnackbar(R.string.cache_cleaner_shizuku_disconnected_live, emptyList())
                        onConnectShizuku()
                        return@launch
                    }
                    startBatchJob(targets = targets, useShizuku = true)
                }
            }
        }
    }

    private fun startUniversalGuidedSession(targets: List<AppCacheRecord>) {
        val current = exploreUiState.value as? ExploreScanUiState.AppCacheCleaner ?: return
        guidedStartedAtMs = System.currentTimeMillis()
        val guidedItems = targets.map { app ->
            GuidedQueueItemState(
                packageName = app.packageName,
                appLabel = app.appLabel,
                initialCacheBytes = app.cacheBytes,
                currentCacheBytes = app.cacheBytes,
            )
        }
        exploreUiState.value = ExploreScanUiState.AppCacheCleaner(
            current.session.copy(
                guidedSession = GuidedCacheSession(items = guidedItems, activeIndex = 0),
                lastSummary = null,
            ),
        )
    }

    private fun onGuidedOpenCurrentAppInfo() {
        val current = exploreUiState.value as? ExploreScanUiState.AppCacheCleaner ?: return
        val guided = current.session.guidedSession ?: return
        val activeItem = guided.currentItem ?: return
        val updatedItems = guided.items.mapIndexed { idx, item ->
            if (idx == guided.activeIndex) item.copy(isOpenedOnce = true) else item
        }
        exploreUiState.value = ExploreScanUiState.AppCacheCleaner(
            current.session.copy(guidedSession = guided.copy(items = updatedItems)),
        )
        val opened = UsageAccessHelper.openAppDetailsSettings(appContext, activeItem.packageName)
        if (!opened) {
            onEmitSnackbar(R.string.appcontrol_settings_unavailable, emptyList())
        }
    }

    private fun onGuidedNextApp() {
        val current = exploreUiState.value as? ExploreScanUiState.AppCacheCleaner ?: return
        val guided = current.session.guidedSession ?: return
        val nextIndex = guided.activeIndex + 1
        if (nextIndex < guided.items.size) {
            exploreUiState.value = ExploreScanUiState.AppCacheCleaner(
                current.session.copy(guidedSession = guided.copy(activeIndex = nextIndex)),
            )
        } else {
            onGuidedFinish()
        }
    }

    private fun onGuidedFinish() {
        if (guidedFinishJob?.isActive == true) return
        val current = exploreUiState.value as? ExploreScanUiState.AppCacheCleaner ?: return
        val guided = current.session.guidedSession ?: return
        val durationMs = (System.currentTimeMillis() - guidedStartedAtMs).coerceAtLeast(1L)

        // Tutup kartu sesi terlebih dahulu agar ketuk ganda tidak menggandakan catatan riwayat.
        exploreUiState.value = ExploreScanUiState.AppCacheCleaner(
            current.session.copy(guidedSession = null),
        )

        guidedFinishJob = scope.launch {
            val refreshedItems = guided.items.map { item ->
                if (item.isOpenedOnce) {
                    val liveBytes = cacheStatsReader.measureAppCacheBytes(item.packageName)
                        ?: item.currentCacheBytes
                    val verified = item.isVerifiedCleared ||
                        liveBytes < item.initialCacheBytes ||
                        liveBytes == 0L
                    item.copy(
                        currentCacheBytes = liveBytes,
                        isVerifiedCleared = verified,
                    )
                } else {
                    item
                }
            }
            val finalGuided = guided.copy(items = refreshedItems)
            val reclaimed = finalGuided.totalReclaimedBytes
            val clearedCount = finalGuided.clearedCount

            batchCoordinator.recordGuidedVerifiedSavings(
                clearedPackagesCount = clearedCount,
                reclaimedBytes = reclaimed,
                durationMs = durationMs,
            )
            val summary = CacheCleanSessionSummary(
                mode = CacheCleanerMode.UNIVERSAL_GUIDED,
                processedCount = finalGuided.items.size,
                clearedCount = clearedCount,
                timedOutCount = 0,
                reclaimedBytes = reclaimed,
                executedAtMs = System.currentTimeMillis(),
            )
            val latest = exploreUiState.value as? ExploreScanUiState.AppCacheCleaner
            if (latest != null) {
                exploreUiState.value = ExploreScanUiState.AppCacheCleaner(
                    latest.session.copy(
                        guidedSession = null,
                        lastSummary = summary,
                    ),
                )
            }
            emitSessionOutcomeSnackbar(summary)
            onAfterStorageMutated()
            launchCacheCleaner()
        }
    }

    private fun startBatchJob(
        targets: List<AppCacheRecord>,
        useShizuku: Boolean,
    ) {
        batchJob?.cancel()
        batchJob = scope.launch {
            val summary = if (useShizuku) {
                batchCoordinator.runShizukuBatch(targets)
            } else {
                batchCoordinator.runAccessibilityBatch(targets)
            }
            val latest = exploreUiState.value as? ExploreScanUiState.AppCacheCleaner
            if (latest != null) {
                exploreUiState.value = ExploreScanUiState.AppCacheCleaner(
                    latest.session.copy(lastSummary = summary),
                )
            }
            emitSessionOutcomeSnackbar(summary)
            onAfterStorageMutated()
            launchCacheCleaner()
        }
    }

    private fun onStopBatch() {
        batchCoordinator.stopBatch()
    }

    private fun emitSessionOutcomeSnackbar(summary: CacheCleanSessionSummary) {
        if (summary.reclaimedBytes > 0L) {
            val savedText = LocaleFormatters.formatFileSizeDisplay(appContext, summary.reclaimedBytes)
            onEmitSnackbar(
                R.string.cache_cleaner_snackbar_done,
                listOf(summary.processedCount, savedText),
            )
        } else {
            onEmitSnackbar(R.string.cache_cleaner_snackbar_no_change, emptyList())
        }
    }
}
