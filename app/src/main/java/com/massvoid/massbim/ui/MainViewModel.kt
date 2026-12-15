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
import com.massvoid.massbim.domain.scanner.ExploreToolCategory
import com.massvoid.massbim.domain.scanner.FindingTypeFilter
import com.massvoid.massbim.domain.scanner.LargeOldFilterConfig
import com.massvoid.massbim.domain.scanner.ScanFilterSortState
import com.massvoid.massbim.domain.scanner.ScanFindingItem
import android.content.pm.PackageManager
import com.massvoid.massbim.domain.scanner.ScanProgressState
import com.massvoid.massbim.domain.scanner.ScanResultSortOrder
import com.massvoid.massbim.domain.scanner.ScanZone
import com.massvoid.massbim.domain.scanner.ScreenshotAgeFilter
import com.massvoid.massbim.domain.scanner.ShizukuBridge
import com.massvoid.massbim.domain.scanner.SpaceAuditResult
import com.massvoid.massbim.domain.scanner.SpaceScanCoordinator
import com.massvoid.massbim.domain.scanner.StorageVolumeDetector
import com.massvoid.massbim.domain.scanner.ZoneFilter
import com.massvoid.massbim.domain.update.AppUpdateCoordinator
import com.massvoid.massbim.domain.update.ManualUpdateCheckStatus
import com.massvoid.massbim.domain.update.UpdateUiState
import com.massvoid.massbim.data.remote.ReleaseUpdateInfo
import com.massvoid.massbim.service.ScanForegroundService
import com.massvoid.massbim.ui.screens.explore.ExploreScanUiState
import com.massvoid.massbim.ui.theme.ThemeMode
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
)

class MainViewModel(
    private val preferencesRepository: MassVoidPreferencesRepository,
    private val storageAuditRepository: StorageAuditRepository,
    private val whitelistRepository: WhitelistRepository,
    private val scanCoordinator: SpaceScanCoordinator,
    private val appUpdateCoordinator: AppUpdateCoordinator,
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

    private val _exploreUiState = MutableStateFlow<ExploreScanUiState>(ExploreScanUiState.Idle)
    val exploreUiState: StateFlow<ExploreScanUiState> = _exploreUiState.asStateFlow()

    val updateUiState: StateFlow<UpdateUiState> = appUpdateCoordinator.updateUiState
    val manualUpdateCheckStatus: StateFlow<ManualUpdateCheckStatus> = appUpdateCoordinator.manualCheckStatus

    private var activeLargeOldConfig = LargeOldFilterConfig()
    private var activeExploreCategory: ExploreToolCategory? = null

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
                if (activeExploreCategory == ExploreToolCategory.CORPSE_FINDER) {
                    startExploreScan(category = ExploreToolCategory.CORPSE_FINDER, isPullRefresh = true)
                }
            } else {
                emitSnackbar(R.string.explore_corpse_shizuku_denied)
            }
        }
    }

    init {
        ShizukuBridge.addPermissionResultListener(shizukuPermissionListener)
        if (isDeviceSdkSupported) {
            refreshStorageStats()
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
                    runCatching { appContext.startActivity(intent) }.getOrNull()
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
                        listOf(com.massvoid.massbim.BuildConfig.VERSION_NAME),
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

    fun onUpdateInstallerLaunched() {
        appUpdateCoordinator.onInstallerLaunched()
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
                appUpdateCoordinator = app.appUpdateCoordinator,
                appContext = app.applicationContext,
            ) as T
        }
    }
}
