package com.massbim.massvoid.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.massbim.massvoid.MassVoidApp
import com.massbim.massvoid.R
import com.massbim.massvoid.core.util.AppIconManager
import com.massbim.massvoid.core.util.LauncherIconStyle
import com.massbim.massvoid.core.util.LocaleFormatters
import com.massbim.massvoid.core.util.OemBatteryAdvice
import com.massbim.massvoid.core.util.OemBatteryDetector
import com.massbim.massvoid.core.util.StorageOverviewSnapshot
import com.massbim.massvoid.core.util.suspendRunCatching
import com.massbim.massvoid.data.local.dao.CleanupSummaryTuple
import com.massbim.massvoid.data.local.dao.VoidTrashDao
import com.massbim.massvoid.data.local.entity.VoidTrashEntity
import com.massbim.massvoid.data.local.entity.WhitelistEntity
import com.massbim.massvoid.data.preferences.MassVoidPreferencesRepository
import com.massbim.massvoid.data.preferences.UserPreferencesState
import com.massbim.massvoid.data.repository.AddWhitelistOutcome
import com.massbim.massvoid.data.repository.StorageAuditRepository
import com.massbim.massvoid.data.repository.WhitelistRepository
import com.massbim.massvoid.domain.BackupErrorReason
import com.massbim.massvoid.domain.BackupParseResult
import com.massbim.massvoid.domain.MassVoidBackupPayload
import com.massbim.massvoid.domain.SafUriResolver
import com.massbim.massvoid.domain.SettingsBackupManager
import com.massbim.massvoid.domain.WhitelistMatcher
import com.massbim.massvoid.domain.scanner.DetectedStorageVolume
import com.massbim.massvoid.domain.scanner.ExploreToolCategory
import com.massbim.massvoid.domain.scanner.FindingTypeFilter
import com.massbim.massvoid.domain.scanner.LargeOldFilterConfig
import com.massbim.massvoid.domain.scanner.ScanFilterSortState
import com.massbim.massvoid.domain.scanner.ScanFindingItem
import android.content.pm.PackageManager
import com.massbim.massvoid.domain.scanner.ScanProgressState
import com.massbim.massvoid.domain.scanner.ScanResultSortOrder
import com.massbim.massvoid.domain.scanner.ScanZone
import com.massbim.massvoid.domain.scanner.ScreenshotAgeFilter
import com.massbim.massvoid.domain.scanner.ShizukuBridge
import com.massbim.massvoid.domain.scanner.SpaceAuditResult
import com.massbim.massvoid.domain.scanner.SpaceScanCoordinator
import com.massbim.massvoid.domain.scanner.StorageVolumeDetector
import com.massbim.massvoid.domain.scanner.ZoneFilter
import com.massbim.massvoid.domain.trash.CleanupExecutionOutcome
import com.massbim.massvoid.domain.trash.CleanupMode
import com.massbim.massvoid.domain.trash.CleanupValidationSummary
import com.massbim.massvoid.domain.trash.DisasterRecoveryCandidate
import com.massbim.massvoid.domain.trash.HybridTrashEngine
import com.massbim.massvoid.domain.trash.MediaStoreConsentAction
import com.massbim.massvoid.domain.trash.PendingMediaStoreBatchConsent
import com.massbim.massvoid.domain.appcontrol.AppControlAnalyzer
import com.massbim.massvoid.domain.cachecleaner.BatchCacheCleanCoordinator
import com.massbim.massvoid.domain.cachecleaner.CacheStatsReader
import com.massbim.massvoid.domain.squeezer.MediaSqueezerEngine
import com.massbim.massvoid.domain.status.SystemStatusInspector
import com.massbim.massvoid.domain.status.SystemStatusSnapshot
import com.massbim.massvoid.domain.update.AppUpdateCoordinator
import com.massbim.massvoid.domain.update.ManualUpdateCheckStatus
import com.massbim.massvoid.domain.update.UpdateUiState
import com.massbim.core.network.update.ReleaseUpdateInfo
import com.massbim.massvoid.service.ScanForegroundService
import com.massbim.massvoid.shortcuts.MassVoidShortcutAction
import com.massbim.massvoid.shortcuts.MassVoidShortcutRouter
import com.massbim.massvoid.ui.screens.explore.ExploreScanUiState
import com.massbim.massvoid.ui.screens.explore.V07ToolsActions
import com.massbim.massvoid.ui.screens.explore.V08CacheCleanerActions
import com.massbim.massvoid.ui.theme.ThemeMode
import com.massbim.massvoid.widget.MassVoidWidgetUpdater
import com.massbim.massvoid.worker.AuditReminderScheduler
import com.massbim.massvoid.worker.TrashPurgeScheduler
import rikka.shizuku.Shizuku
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
    val rawMessage: String? = null,
)

class MainViewModel(
    private val preferencesRepository: MassVoidPreferencesRepository,
    private val storageAuditRepository: StorageAuditRepository,
    private val whitelistRepository: WhitelistRepository,
    private val scanCoordinator: SpaceScanCoordinator,
    private val hybridTrashEngine: HybridTrashEngine,
    private val voidTrashDao: VoidTrashDao,
    private val appUpdateCoordinator: AppUpdateCoordinator,
    private val appContext: Context,
    private val mediaSqueezerEngine: MediaSqueezerEngine,
    private val appControlAnalyzer: AppControlAnalyzer,
    private val cacheStatsReader: CacheStatsReader,
    private val batchCacheCleanCoordinator: BatchCacheCleanCoordinator,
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

    private val _exploreUiState = MutableStateFlow<ExploreScanUiState>(ExploreScanUiState.Idle)
    val exploreUiState: StateFlow<ExploreScanUiState> = _exploreUiState.asStateFlow()

    val trashedItems: StateFlow<List<VoidTrashEntity>> = voidTrashDao.observeTrashed()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    private val _pendingCleanupConfirmation = MutableStateFlow<CleanupValidationSummary?>(null)
    val pendingCleanupConfirmation: StateFlow<CleanupValidationSummary?> =
        _pendingCleanupConfirmation.asStateFlow()

    private val _isCleanupExecuting = MutableStateFlow(false)
    val isCleanupExecuting: StateFlow<Boolean> = _isCleanupExecuting.asStateFlow()

    private val _pendingMediaStoreConsent = MutableStateFlow<PendingMediaStoreBatchConsent?>(null)
    val pendingMediaStoreConsent: StateFlow<PendingMediaStoreBatchConsent?> =
        _pendingMediaStoreConsent.asStateFlow()

    private val _disasterRecoveryCandidate = MutableStateFlow<DisasterRecoveryCandidate?>(null)
    val disasterRecoveryCandidate: StateFlow<DisasterRecoveryCandidate?> =
        _disasterRecoveryCandidate.asStateFlow()

    private val _isTrashBusy = MutableStateFlow(false)
    val isTrashBusy: StateFlow<Boolean> = _isTrashBusy.asStateFlow()

    val updateUiState: StateFlow<UpdateUiState> = appUpdateCoordinator.updateUiState
    val manualUpdateCheckStatus: StateFlow<ManualUpdateCheckStatus> = appUpdateCoordinator.manualCheckStatus
    val pendingInstallConfirmIntent: StateFlow<android.content.Intent?> =
        appUpdateCoordinator.pendingInstallConfirmIntent

    private val systemStatusInspector = SystemStatusInspector(appContext)
    private val _systemStatusSnapshot = MutableStateFlow<SystemStatusSnapshot?>(null)
    val systemStatusSnapshot: StateFlow<SystemStatusSnapshot?> = _systemStatusSnapshot.asStateFlow()

    private val _pendingShortcutAction = MutableStateFlow<MassVoidShortcutAction?>(null)
    val pendingShortcutAction: StateFlow<MassVoidShortcutAction?> = _pendingShortcutAction.asStateFlow()

    private var pendingShizukuReturnToStatus: Boolean = false
    private var activeLargeOldConfig = LargeOldFilterConfig()
    private var activeExploreCategory: ExploreToolCategory? = null
    private var pendingCleanupCategoryLabel: String = "SAFE_JUNK"

    private val v07ToolsDelegate = V07ToolsDelegate(
        appContext = appContext,
        scope = viewModelScope,
        exploreUiState = _exploreUiState,
        scanCoordinator = scanCoordinator,
        whitelistRepository = whitelistRepository,
        hybridTrashEngine = hybridTrashEngine,
        mediaSqueezerEngine = mediaSqueezerEngine,
        appControlAnalyzer = appControlAnalyzer,
        onEmitSnackbar = { msgRes, args -> emitSnackbar(msgRes, args) },
        onEmitRawSnackbar = { msg -> emitRawSnackbar(msg) },
        onRequestCleanupDialog = { summary, categoryLabel ->
            pendingCleanupCategoryLabel = categoryLabel
            _pendingCleanupConfirmation.value = summary
        },
        onAfterStorageMutated = {
            refreshStorageStats()
            refreshTrashStateInternal()
            viewModelScope.launch(Dispatchers.IO) {
                MassVoidWidgetUpdater.notifyStorageChanged(appContext)
            }
        },
    )

    val v07ToolsActions: V07ToolsActions = v07ToolsDelegate.buildActions()

    private val v08CacheCleanerDelegate = V08CacheCleanerDelegate(
        appContext = appContext,
        scope = viewModelScope,
        exploreUiState = _exploreUiState,
        cacheStatsReader = cacheStatsReader,
        batchCoordinator = batchCacheCleanCoordinator,
        onEmitSnackbar = { msgRes, args -> emitSnackbar(msgRes, args) },
        onAfterStorageMutated = {
            refreshStorageStats()
            refreshTrashStateInternal()
            viewModelScope.launch(Dispatchers.IO) {
                MassVoidWidgetUpdater.notifyStorageChanged(appContext)
            }
        },
    )

    val v08CacheCleanerActions: V08CacheCleanerActions = v08CacheCleanerDelegate.buildActions()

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

    private val shizukuPermissionListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == ShizukuBridge.REQUEST_CODE_SHIZUKU_PERMISSION) {
            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                emitSnackbar(R.string.explore_corpse_shizuku_granted)
                if (pendingShizukuReturnToStatus) {
                    pendingShizukuReturnToStatus = false
                    refreshSystemStatus()
                } else if (activeExploreCategory == ExploreToolCategory.CORPSE_FINDER) {
                    startExploreScan(category = ExploreToolCategory.CORPSE_FINDER, isPullRefresh = true)
                } else if (activeExploreCategory == ExploreToolCategory.APP_CACHE_CLEANER) {
                    v08CacheCleanerDelegate.launchCacheCleaner()
                }
            } else {
                pendingShizukuReturnToStatus = false
                emitSnackbar(R.string.explore_corpse_shizuku_denied)
                refreshSystemStatus()
            }
        }
    }

    init {
        appUpdateCoordinator.observeInstallResults(viewModelScope)
        ShizukuBridge.addPermissionResultListener(shizukuPermissionListener)
        if (isDeviceSdkSupported) {
            refreshStorageStats()
            viewModelScope.launch(Dispatchers.IO) {
                val _ = TrashPurgeScheduler.ensureScheduled(appContext)
                val reminderDays = preferencesRepository.readAuditReminderIntervalDays()
                val _ = AuditReminderScheduler.syncSchedule(appContext, reminderDays)
                val _ = MassVoidShortcutRouter.syncDynamicShortcuts(appContext)
            }
        }
    }

    override fun onCleared() {
        ShizukuBridge.removePermissionResultListener(shizukuPermissionListener)
        super.onCleared()
    }

    fun refreshStorageStats() {
        viewModelScope.launch {
            _isRefreshing.value = true
            _overviewError.value = null
            suspendRunCatching {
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
                viewModelScope.launch(Dispatchers.IO) {
                    MassVoidWidgetUpdater.notifyStorageChanged(appContext)
                }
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

        viewModelScope.launch(Dispatchers.IO) {
            preferencesRepository.recordLastAuditTimestamp()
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

    fun startExploreScan(
        category: ExploreToolCategory,
        isPullRefresh: Boolean = false,
    ) {
        val volumes = _detectedVolumes.value
        val activeVolume = volumes.firstOrNull { it.id == _selectedVolumeId.value }
            ?: volumes.firstOrNull()
        if (activeVolume == null) {
            refreshStorageStats()
            return
        }

        activeExploreCategory = category
        if (category == ExploreToolCategory.APP_CACHE_CLEANER) {
            v08CacheCleanerDelegate.launchCacheCleaner()
            return
        }
        if (category == ExploreToolCategory.SWIPE_DECLUTTER ||
            category == ExploreToolCategory.MEDIA_SQUEEZER ||
            category == ExploreToolCategory.APP_CONTROL
        ) {
            v07ToolsDelegate.launchTool(category, activeVolume)
            return
        }
        val currentState = _exploreUiState.value
        if (isPullRefresh && currentState is ExploreScanUiState.Ready) {
            _exploreUiState.value = currentState.copy(isRefreshing = true)
        } else {
            _exploreUiState.value = ExploreScanUiState.Scanning(
                category = category,
                volumeLabel = activeVolume.label,
            )
        }

        viewModelScope.launch {
            val result = scanCoordinator.executeExploreScan(
                category = category,
                volume = activeVolume,
                largeOldConfig = activeLargeOldConfig,
            )
            result.onSuccess { scanResult ->
                val defaultSelected = scanResult.items
                    .filter { it.zone == ScanZone.SAFE && it.isDefaultChecked && !it.isProtectedOriginal }
                    .map { it.id }
                    .toSet()
                val preservedFilter = (currentState as? ExploreScanUiState.Ready)?.takeIf { isPullRefresh }?.filterSort
                    ?: ScanFilterSortState()
                _exploreUiState.value = ExploreScanUiState.Ready(
                    result = scanResult,
                    selectedIds = defaultSelected,
                    isMultiSelectMode = false,
                    filterSort = preservedFilter,
                    largeOldConfig = activeLargeOldConfig,
                    isRefreshing = false,
                )
            }.onFailure { throwable ->
                _exploreUiState.value = ExploreScanUiState.Error(
                    category = category,
                    message = throwable.message ?: "Gagal memindai kategori ini.",
                )
            }
        }
    }

    fun refreshActiveExploreScan() {
        val category = activeExploreCategory ?: return
        startExploreScan(category = category, isPullRefresh = true)
    }

    fun closeExploreResults() {
        activeExploreCategory = null
        _exploreUiState.value = ExploreScanUiState.Idle
    }

    fun toggleExploreItemSelection(itemId: String) {
        val ready = _exploreUiState.value as? ExploreScanUiState.Ready ?: return
        val targetItem = ready.result.items.firstOrNull { it.id == itemId }
        if (targetItem?.isProtectedOriginal == true) {
            emitSnackbar(R.string.explore_duplicate_protected_snackbar)
            return
        }
        val nextIds = if (itemId in ready.selectedIds) {
            ready.selectedIds - itemId
        } else {
            ready.selectedIds + itemId
        }
        _exploreUiState.value = ready.copy(selectedIds = nextIds)
    }

    fun enterExploreMultiSelect(itemId: String) {
        val ready = _exploreUiState.value as? ExploreScanUiState.Ready ?: return
        val targetItem = ready.result.items.firstOrNull { it.id == itemId }
        if (targetItem?.isProtectedOriginal == true) {
            emitSnackbar(R.string.explore_duplicate_protected_snackbar)
            return
        }
        val nextIds = if (!ready.isMultiSelectMode) {
            ready.selectedIds + itemId
        } else if (itemId in ready.selectedIds) {
            ready.selectedIds - itemId
        } else {
            ready.selectedIds + itemId
        }
        _exploreUiState.value = ready.copy(
            isMultiSelectMode = true,
            selectedIds = nextIds,
        )
    }

    fun exitExploreMultiSelect() {
        val ready = _exploreUiState.value as? ExploreScanUiState.Ready ?: return
        _exploreUiState.value = ready.copy(isMultiSelectMode = false)
    }

    fun selectExploreSafeZoneOnly() {
        val ready = _exploreUiState.value as? ExploreScanUiState.Ready ?: return
        val safeIds = ready.result.items
            .filter { it.zone == ScanZone.SAFE && !it.isProtectedOriginal }
            .map { it.id }
            .toSet()
        _exploreUiState.value = ready.copy(selectedIds = safeIds)
    }

    fun clearExploreSelection() {
        val ready = _exploreUiState.value as? ExploreScanUiState.Ready ?: return
        _exploreUiState.value = ready.copy(selectedIds = emptySet())
    }

    fun selectAllInFolder(folderPath: String) {
        val ready = _exploreUiState.value as? ExploreScanUiState.Ready ?: return
        val normalizedTarget = WhitelistMatcher.normalizePath(folderPath)
        val matchingIds = ready.result.items
            .filter {
                !it.isProtectedOriginal &&
                    WhitelistMatcher.normalizePath(it.parentFolderPath) == normalizedTarget
            }
            .map { it.id }
            .toSet()
        if (matchingIds.isEmpty()) return
        _exploreUiState.value = ready.copy(
            selectedIds = ready.selectedIds + matchingIds,
            isMultiSelectMode = true,
        )
        val folderName = WhitelistMatcher.extractFolderDisplayName(normalizedTarget)
        emitSnackbar(R.string.explore_folder_selected_snackbar, listOf(matchingIds.size, folderName))
    }

    fun protectFolderFromExplore(item: ScanFindingItem) {
        val folderToProtect = if (item.isDirectory) item.canonicalPath else item.parentFolderPath
        viewModelScope.launch {
            val normalized = WhitelistMatcher.normalizePath(folderToProtect)
            val displayName = WhitelistMatcher.extractFolderDisplayName(normalized)
            when (
                val outcome = whitelistRepository.addFolder(
                    rawPath = normalized,
                    displayName = displayName,
                    treeUriString = null,
                )
            ) {
                is AddWhitelistOutcome.Added,
                is AddWhitelistOutcome.Duplicate -> {
                    val protectedSet = setOf(normalized)
                    val ready = _exploreUiState.value as? ExploreScanUiState.Ready
                    if (ready != null) {
                        val remainingItems = ready.result.items.filterNot { candidate ->
                            WhitelistMatcher.isWhitelisted(candidate.canonicalPath, protectedSet)
                        }
                        val remainingIds = remainingItems.map { it.id }.toSet()
                        _exploreUiState.value = ready.copy(
                            result = ready.result.copy(items = remainingItems),
                            selectedIds = ready.selectedIds.intersect(remainingIds),
                        )
                    }
                    emitSnackbar(R.string.explore_whitelist_protected_snackbar, listOf(displayName))
                }
                is AddWhitelistOutcome.InvalidPath -> {
                    emitSnackbar(R.string.whitelist_saf_unresolvable)
                }
            }
        }
    }

    fun updateExploreSearchQuery(query: String) {
        val ready = _exploreUiState.value as? ExploreScanUiState.Ready ?: return
        _exploreUiState.value = ready.copy(
            filterSort = ready.filterSort.copy(searchQuery = query),
        )
    }

    fun updateExploreZoneFilter(zoneFilter: ZoneFilter) {
        val ready = _exploreUiState.value as? ExploreScanUiState.Ready ?: return
        _exploreUiState.value = ready.copy(
            filterSort = ready.filterSort.copy(zoneFilter = zoneFilter),
        )
    }

    fun updateExploreTypeFilter(typeFilter: FindingTypeFilter) {
        val ready = _exploreUiState.value as? ExploreScanUiState.Ready ?: return
        _exploreUiState.value = ready.copy(
            filterSort = ready.filterSort.copy(typeFilter = typeFilter),
        )
    }

    fun updateExploreSortOrder(sortOrder: ScanResultSortOrder) {
        val ready = _exploreUiState.value as? ExploreScanUiState.Ready ?: return
        _exploreUiState.value = ready.copy(
            filterSort = ready.filterSort.copy(sortOrder = sortOrder),
        )
    }

    fun updateScreenshotAgeFilter(ageFilter: ScreenshotAgeFilter) {
        val ready = _exploreUiState.value as? ExploreScanUiState.Ready ?: return
        _exploreUiState.value = ready.copy(
            filterSort = ready.filterSort.copy(screenshotAgeFilter = ageFilter),
        )
    }

    fun connectShizukuForCorpseFinder() {
        val status = ShizukuBridge.inspectStatus(appContext)
        when {
            status.isReadyForPrivilegedScan -> {
                emitSnackbar(R.string.explore_corpse_shizuku_granted)
                startExploreScan(category = ExploreToolCategory.CORPSE_FINDER, isPullRefresh = true)
            }
            status.isBinderAlive -> {
                val requested = ShizukuBridge.requestPermissionIfReady()
                if (!requested) {
                    emitSnackbar(R.string.explore_corpse_shizuku_not_running)
                }
            }
            status.isAppInstalled -> {
                val intent = ShizukuBridge.createLaunchShizukuIntent(appContext)
                if (intent != null) {
                    val _ = runCatching { appContext.startActivity(intent) }.isSuccess
                }
                emitSnackbar(R.string.explore_corpse_shizuku_not_running)
            }
            else -> {
                emitSnackbar(R.string.explore_corpse_shizuku_not_installed)
            }
        }
    }

    fun resetExploreFilters() {
        val ready = _exploreUiState.value as? ExploreScanUiState.Ready ?: return
        _exploreUiState.value = ready.copy(filterSort = ScanFilterSortState())
    }

    fun updateLargeOldConfig(config: LargeOldFilterConfig) {
        activeLargeOldConfig = config
        val ready = _exploreUiState.value as? ExploreScanUiState.Ready ?: return
        _exploreUiState.value = ready.copy(largeOldConfig = config)
        val category = activeExploreCategory ?: ExploreToolCategory.LARGE_OLD_FILES
        startExploreScan(category = category, isPullRefresh = true)
    }

    fun requestExploreCleanupConfirmation() {
        val ready = _exploreUiState.value as? ExploreScanUiState.Ready ?: return
        val selectedItems = ready.result.items.filter { it.id in ready.selectedIds && !it.isProtectedOriginal }
        if (selectedItems.isEmpty()) return

        viewModelScope.launch {
            val summary = withContext(Dispatchers.IO) {
                hybridTrashEngine.validateCandidates(selectedItems)
            }
            if (summary.validItems.isEmpty()) {
                emitSnackbar(R.string.cleanup_snackbar_all_stale)
                pruneMissingExploreItems()
                return@launch
            }
            pendingCleanupCategoryLabel = ready.result.toolCategory.id
            _pendingCleanupConfirmation.value = summary
        }
    }

    fun dismissExploreCleanupConfirmation() {
        _pendingCleanupConfirmation.value = null
    }

    fun confirmExecuteCleanup(mode: CleanupMode) {
        val summary = _pendingCleanupConfirmation.value ?: return
        _pendingCleanupConfirmation.value = null
        val categoryLabel = pendingCleanupCategoryLabel
        val targetItems = summary.validItems
        val preSkippedCount = summary.skippedStaleItems.size

        viewModelScope.launch {
            _isCleanupExecuting.value = true
            try {
                val outcome = hybridTrashEngine.executeCleanup(
                    candidates = targetItems,
                    mode = mode,
                    categoryLabel = categoryLabel,
                )
                handleCleanupOutcome(
                    outcome = outcome.copy(
                        skippedStaleCount = outcome.skippedStaleCount + preSkippedCount,
                    ),
                )
            } finally {
                if (_pendingMediaStoreConsent.value == null) {
                    _isCleanupExecuting.value = false
                }
            }
        }
    }

    fun onMediaStoreConsentResult() {
        val pending = _pendingMediaStoreConsent.value ?: return
        _pendingMediaStoreConsent.value = null

        viewModelScope.launch {
            _isCleanupExecuting.value = true
            _isTrashBusy.value = true
            try {
                val outcome = hybridTrashEngine.completeMediaStoreConsentBatch(pending)
                if (pending.action == MediaStoreConsentAction.RESTORE_FROM_TRASH) {
                    if (outcome.pendingMediaStoreConsent != null) {
                        _pendingMediaStoreConsent.value = outcome.pendingMediaStoreConsent
                    } else {
                        if (outcome.succeededCount > 0 && outcome.failedCount > 0) {
                            val sizeDisplay = LocaleFormatters.formatFileSizeDisplay(appContext, outcome.reclaimedBytes)
                            emitSnackbar(
                                R.string.trash_restore_partial,
                                listOf(outcome.succeededCount, sizeDisplay, outcome.failedCount),
                            )
                        } else if (outcome.succeededCount > 0) {
                            val sizeDisplay = LocaleFormatters.formatFileSizeDisplay(appContext, outcome.reclaimedBytes)
                            emitSnackbar(R.string.trash_restore_success, listOf(outcome.succeededCount, sizeDisplay))
                        } else {
                            emitSnackbar(R.string.cleanup_snackbar_cancelled)
                        }
                        refreshStorageStats()
                        refreshTrashStateInternal()
                    }
                } else if (pending.categoryLabel == "TRASH_PURGE") {
                    if (outcome.pendingMediaStoreConsent != null) {
                        _pendingMediaStoreConsent.value = outcome.pendingMediaStoreConsent
                    } else {
                        if (outcome.succeededCount > 0 && outcome.failedCount > 0) {
                            val sizeDisplay = LocaleFormatters.formatFileSizeDisplay(appContext, outcome.reclaimedBytes)
                            emitSnackbar(
                                R.string.trash_purge_partial,
                                listOf(outcome.succeededCount, sizeDisplay, outcome.failedCount),
                            )
                        } else if (outcome.succeededCount > 0) {
                            val sizeDisplay = LocaleFormatters.formatFileSizeDisplay(appContext, outcome.reclaimedBytes)
                            emitSnackbar(R.string.trash_purge_success, listOf(outcome.succeededCount, sizeDisplay))
                        } else {
                            emitSnackbar(R.string.cleanup_snackbar_cancelled)
                        }
                        refreshStorageStats()
                        refreshTrashStateInternal()
                    }
                } else {
                    handleCleanupOutcome(outcome)
                }
            } finally {
                if (_pendingMediaStoreConsent.value == null) {
                    _isCleanupExecuting.value = false
                    _isTrashBusy.value = false
                }
            }
        }
    }

    private suspend fun handleCleanupOutcome(outcome: CleanupExecutionOutcome) {
        pruneMissingExploreItems()
        if (outcome.pendingMediaStoreConsent != null) {
            _pendingMediaStoreConsent.value = outcome.pendingMediaStoreConsent
            if (!outcome.errorMessage.isNullOrBlank()) {
                emitRawSnackbar(outcome.errorMessage)
            }
            return
        }

        if (!outcome.errorMessage.isNullOrBlank() && outcome.succeededCount == 0) {
            emitRawSnackbar(outcome.errorMessage)
            return
        }

        val sizeDisplay = LocaleFormatters.formatFileSizeDisplay(appContext, outcome.reclaimedBytes)
        val uncompleted = outcome.failedCount + outcome.skippedStaleCount
        when {
            outcome.succeededCount > 0 && uncompleted > 0 -> {
                emitSnackbar(
                    R.string.cleanup_snackbar_partial,
                    listOf(outcome.succeededCount, sizeDisplay, uncompleted),
                )
            }
            outcome.succeededCount > 0 && outcome.mode == CleanupMode.PERMANENT_DELETE -> {
                emitSnackbar(
                    R.string.cleanup_snackbar_permanent,
                    listOf(outcome.succeededCount, sizeDisplay),
                )
            }
            outcome.succeededCount > 0 -> {
                emitSnackbar(
                    R.string.cleanup_snackbar_trashed,
                    listOf(outcome.succeededCount, sizeDisplay),
                )
            }
            else -> {
                emitSnackbar(R.string.cleanup_snackbar_cancelled)
            }
        }

        if (!outcome.errorMessage.isNullOrBlank() && outcome.succeededCount > 0) {
            emitRawSnackbar(outcome.errorMessage)
        }

        refreshStorageStats()
        refreshTrashStateInternal()
    }

    private fun pruneMissingExploreItems() {
        v07ToolsDelegate.pruneMissingSwiperItems()
        val ready = _exploreUiState.value as? ExploreScanUiState.Ready ?: return
        val remainingItems = ready.result.items.filter { item ->
            File(item.canonicalPath).exists()
        }
        val remainingIds = remainingItems.map { it.id }.toSet()
        _exploreUiState.value = ready.copy(
            result = ready.result.copy(items = remainingItems),
            selectedIds = ready.selectedIds.intersect(remainingIds),
            isMultiSelectMode = ready.isMultiSelectMode && remainingIds.isNotEmpty(),
        )
    }

    fun refreshTrashState() {
        viewModelScope.launch {
            _isTrashBusy.value = true
            try {
                refreshTrashStateInternal()
            } finally {
                _isTrashBusy.value = false
            }
        }
    }

    private suspend fun refreshTrashStateInternal() {
        val _ = hybridTrashEngine.cleanupOrphanedEntries()
        _disasterRecoveryCandidate.value = hybridTrashEngine.inspectDisasterRecoveryCandidate()
    }

    fun restoreTrashItems(items: List<VoidTrashEntity>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            _isTrashBusy.value = true
            try {
                val outcome = hybridTrashEngine.restoreTrashItems(items)
                if (outcome.pendingMediaStoreConsent != null) {
                    _pendingMediaStoreConsent.value = outcome.pendingMediaStoreConsent
                } else {
                    if (outcome.succeededCount > 0 && outcome.failedCount > 0) {
                        val sizeDisplay = LocaleFormatters.formatFileSizeDisplay(appContext, outcome.affectedBytes)
                        emitSnackbar(
                            R.string.trash_restore_partial,
                            listOf(outcome.succeededCount, sizeDisplay, outcome.failedCount),
                        )
                    } else if (outcome.succeededCount > 0) {
                        val sizeDisplay = LocaleFormatters.formatFileSizeDisplay(appContext, outcome.affectedBytes)
                        emitSnackbar(R.string.trash_restore_success, listOf(outcome.succeededCount, sizeDisplay))
                    } else if (!outcome.errorMessage.isNullOrBlank()) {
                        emitRawSnackbar(outcome.errorMessage)
                    } else {
                        emitSnackbar(R.string.cleanup_snackbar_cancelled)
                    }
                    refreshStorageStats()
                    refreshTrashStateInternal()
                }
            } finally {
                if (_pendingMediaStoreConsent.value == null) {
                    _isTrashBusy.value = false
                }
            }
        }
    }

    fun permanentlyDeleteTrashItems(items: List<VoidTrashEntity>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            _isTrashBusy.value = true
            try {
                val outcome = hybridTrashEngine.permanentlyDeleteTrashItems(items)
                if (outcome.pendingMediaStoreConsent != null) {
                    _pendingMediaStoreConsent.value = outcome.pendingMediaStoreConsent
                } else {
                    if (outcome.succeededCount > 0 && outcome.failedCount > 0) {
                        val sizeDisplay = LocaleFormatters.formatFileSizeDisplay(appContext, outcome.affectedBytes)
                        emitSnackbar(
                            R.string.trash_purge_partial,
                            listOf(outcome.succeededCount, sizeDisplay, outcome.failedCount),
                        )
                    } else if (outcome.succeededCount > 0) {
                        val sizeDisplay = LocaleFormatters.formatFileSizeDisplay(appContext, outcome.affectedBytes)
                        emitSnackbar(R.string.trash_purge_success, listOf(outcome.succeededCount, sizeDisplay))
                    } else if (!outcome.errorMessage.isNullOrBlank()) {
                        emitRawSnackbar(outcome.errorMessage)
                    } else {
                        emitSnackbar(R.string.cleanup_snackbar_cancelled)
                    }
                    refreshStorageStats()
                    refreshTrashStateInternal()
                }
            } finally {
                if (_pendingMediaStoreConsent.value == null) {
                    _isTrashBusy.value = false
                }
            }
        }
    }

    fun recoverTrashFromManifest() {
        viewModelScope.launch {
            _isTrashBusy.value = true
            try {
                val recovered = hybridTrashEngine.recoverFromManifest()
                _disasterRecoveryCandidate.value = hybridTrashEngine.inspectDisasterRecoveryCandidate()
                if (recovered > 0) {
                    emitSnackbar(R.string.trash_recovery_success, listOf(recovered))
                }
            } finally {
                _isTrashBusy.value = false
            }
        }
    }

    fun setTrashRetentionDays(days: Int) {
        viewModelScope.launch {
            val sanitized = MassVoidPreferencesRepository.sanitizeRetentionDays(days)
            preferencesRepository.setTrashRetentionDays(sanitized)
            emitSnackbar(R.string.settings_trash_retention_updated, listOf(sanitized))
        }
    }

    fun setAuditReminderIntervalDays(days: Int) {
        viewModelScope.launch {
            val sanitized = MassVoidPreferencesRepository.sanitizeAuditReminderDays(days)
            preferencesRepository.setAuditReminderIntervalDays(sanitized)
            val _ = withContext(Dispatchers.IO) {
                AuditReminderScheduler.syncSchedule(appContext, sanitized)
            }
            refreshSystemStatus()
            if (sanitized <= 0) {
                emitSnackbar(R.string.settings_audit_reminder_updated_off)
            } else {
                emitSnackbar(R.string.settings_audit_reminder_updated_days, listOf(sanitized))
            }
        }
    }

    fun notifyAuditReminderNeedsNotificationPermission() {
        emitSnackbar(R.string.settings_audit_reminder_notif_needed)
    }

    fun dispatchShortcutFromIntent(intent: Intent?) {
        val action = MassVoidShortcutAction.fromIntent(intent) ?: return
        _pendingShortcutAction.value = action
    }

    fun consumePendingShortcutAction() {
        _pendingShortcutAction.value = null
    }

    fun refreshSystemStatus() {
        viewModelScope.launch {
            val snapshot = withContext(Dispatchers.IO) {
                val intervalDays = preferencesRepository.readAuditReminderIntervalDays()
                systemStatusInspector.inspect(auditReminderIntervalDays = intervalDays)
            }
            _systemStatusSnapshot.value = snapshot
        }
    }

    fun connectShizukuFromSystemStatus() {
        val status = ShizukuBridge.inspectStatus(appContext)
        when {
            status.isReadyForPrivilegedScan -> {
                emitSnackbar(R.string.explore_corpse_shizuku_granted)
                refreshSystemStatus()
            }
            status.isBinderAlive -> {
                pendingShizukuReturnToStatus = true
                val requested = ShizukuBridge.requestPermissionIfReady()
                if (!requested) {
                    pendingShizukuReturnToStatus = false
                    emitSnackbar(R.string.explore_corpse_shizuku_not_running)
                }
            }
            status.isAppInstalled -> {
                val intent = ShizukuBridge.createLaunchShizukuIntent(appContext)
                if (intent != null) {
                    val _ = runCatching { appContext.startActivity(intent) }.isSuccess
                }
                emitSnackbar(R.string.explore_corpse_shizuku_not_running)
            }
            else -> {
                emitSnackbar(R.string.explore_corpse_shizuku_not_installed)
            }
        }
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
            val _ = MassVoidShortcutRouter.syncDynamicShortcuts(appContext)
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
                val _ = MassVoidShortcutRouter.syncDynamicShortcuts(appContext)
            }

            val restoredWhitelistCount = whitelistRepository.upsertFromBackup(payload.whitelist)
            emitSnackbar(R.string.settings_backup_import_success, listOf(restoredWhitelistCount))
        }
    }

    fun showSnackbarMessage(@StringRes messageRes: Int, formatArgs: List<Any> = emptyList()) {
        emitSnackbar(messageRes, formatArgs)
    }

    fun cleanupStaleUpdatesAfterStartup() {
        viewModelScope.launch {
            appUpdateCoordinator.cleanupStaleUpdatesOnStartup()
        }
    }

    fun checkUpdatesOnColdStart() {
        viewModelScope.launch {
            appUpdateCoordinator.checkOnColdStartIfNeeded()
        }
    }

    fun checkForUpdatesManually() {
        if (manualUpdateCheckStatus.value is ManualUpdateCheckStatus.Checking) return
        viewModelScope.launch {
            when (val status = appUpdateCoordinator.checkManually()) {
                is ManualUpdateCheckStatus.UpToDate -> {
                    emitSnackbar(
                        R.string.settings_check_update_uptodate,
                        listOf(com.massbim.massvoid.BuildConfig.VERSION_NAME),
                    )
                }
                is ManualUpdateCheckStatus.Error -> {
                    emitSnackbar(
                        R.string.settings_check_update_offline,
                        listOf(status.message),
                    )
                }
                is ManualUpdateCheckStatus.UpdateAvailable,
                is ManualUpdateCheckStatus.Checking,
                is ManualUpdateCheckStatus.Idle -> Unit
            }
        }
    }

    fun startUpdateDownload(release: ReleaseUpdateInfo) {
        appUpdateCoordinator.startDownloadAndVerify(
            scope = viewModelScope,
            release = release,
        )
    }

    fun postponeUpdateForSession() {
        appUpdateCoordinator.postponeInSession()
    }

    fun cancelUpdateDownload() {
        appUpdateCoordinator.cancelDownload()
    }

    fun dismissUpdateDialog() {
        appUpdateCoordinator.dismissDialog()
    }

    fun onInstallPermissionSettingsReturned() {
        appUpdateCoordinator.recheckInstallPermissionAfterSettings()
    }

    fun startUpdateInstall(release: ReleaseUpdateInfo, apkFile: java.io.File) {
        appUpdateCoordinator.startInstallSession(
            scope = viewModelScope,
            release = release,
            apkFile = apkFile,
        )
    }

    fun onInstallConfirmIntentLaunched() {
        appUpdateCoordinator.consumePendingInstallConfirmIntent()
    }

    fun onUpdateInstallLaunchFailed(message: String) {
        appUpdateCoordinator.dismissDialog()
        emitSnackbar(R.string.settings_check_update_offline, listOf(message))
    }

    private fun emitSnackbar(@StringRes messageRes: Int, formatArgs: List<Any> = emptyList()) {
        val emitted = _snackbarEvents.tryEmit(UiSnackbarMessage(messageRes, formatArgs))
        if (!emitted) {
            viewModelScope.launch {
                _snackbarEvents.emit(UiSnackbarMessage(messageRes, formatArgs))
            }
        }
    }

    private fun emitRawSnackbar(message: String) {
        val item = UiSnackbarMessage(
            messageRes = R.string.app_name,
            rawMessage = message,
        )
        val emitted = _snackbarEvents.tryEmit(item)
        if (!emitted) {
            viewModelScope.launch {
                _snackbarEvents.emit(item)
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
            val _ = runCatching {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }.isSuccess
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
                hybridTrashEngine = app.hybridTrashEngine,
                voidTrashDao = app.database.voidTrashDao(),
                appUpdateCoordinator = app.appUpdateCoordinator,
                appContext = app.applicationContext,
                mediaSqueezerEngine = app.mediaSqueezerEngine,
                appControlAnalyzer = app.appControlAnalyzer,
                cacheStatsReader = app.cacheStatsReader,
                batchCacheCleanCoordinator = app.batchCacheCleanCoordinator,
            ) as T
        }
    }
}
