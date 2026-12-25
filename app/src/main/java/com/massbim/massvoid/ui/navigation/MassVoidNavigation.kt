package com.massbim.massvoid.ui.navigation

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.massbim.massvoid.R
import com.massbim.massvoid.core.util.OemBatteryAdvice
import com.massbim.massvoid.data.local.entity.VoidTrashEntity
import com.massbim.massvoid.data.local.entity.WhitelistEntity
import com.massbim.massvoid.data.preferences.UserPreferencesState
import com.massbim.massvoid.domain.scanner.DetectedStorageVolume
import com.massbim.massvoid.domain.scanner.ExploreToolCategory
import com.massbim.massvoid.domain.scanner.FindingTypeFilter
import com.massbim.massvoid.domain.scanner.LargeOldFilterConfig
import com.massbim.massvoid.domain.scanner.ScanFindingItem
import com.massbim.massvoid.domain.scanner.ScanProgressState
import com.massbim.massvoid.domain.scanner.ScanResultSortOrder
import com.massbim.massvoid.domain.scanner.ScreenshotAgeFilter
import com.massbim.massvoid.domain.scanner.SpaceAuditResult
import com.massbim.massvoid.domain.scanner.ZoneFilter
import com.massbim.massvoid.domain.status.SystemStatusSnapshot
import com.massbim.massvoid.domain.trash.CleanupMode
import com.massbim.massvoid.domain.trash.CleanupValidationSummary
import com.massbim.massvoid.domain.trash.DisasterRecoveryCandidate
import com.massbim.massvoid.domain.trash.PendingMediaStoreBatchConsent
import com.massbim.massvoid.domain.update.ManualUpdateCheckStatus
import com.massbim.massvoid.shortcuts.MassVoidShortcutAction
import com.massbim.massvoid.ui.StorageDashboardUiState
import com.massbim.massvoid.ui.UiSnackbarMessage
import com.massbim.massvoid.ui.screens.explore.ExploreScanUiState
import com.massbim.massvoid.ui.screens.explore.ExploreScreen
import com.massbim.massvoid.ui.screens.explore.V07ToolsActions
import com.massbim.massvoid.ui.screens.explore.V08CacheCleanerActions
import com.massbim.massvoid.ui.screens.home.HomeScreen
import com.massbim.massvoid.ui.screens.settings.SettingsScreen
import com.massbim.massvoid.ui.screens.settings.SystemStatusScreen
import com.massbim.massvoid.ui.screens.settings.WhitelistScreen
import com.massbim.massvoid.ui.screens.trash.TrashScreen
import com.massbim.massvoid.ui.theme.MassVoidTextStyles
import com.massbim.massvoid.ui.theme.ThemeMode
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import java.io.File

@Serializable
sealed interface MassVoidTabKey : NavKey

@Serializable
data object HomeKey : MassVoidTabKey

@Serializable
data object ExploreKey : MassVoidTabKey

@Serializable
data object TrashKey : MassVoidTabKey

@Serializable
data object SettingsKey : MassVoidTabKey

@Serializable
data object WhitelistKey : MassVoidTabKey

@Serializable
data object SystemStatusKey : MassVoidTabKey

enum class MassVoidDestination(
    val key: MassVoidTabKey,
    @param:StringRes val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
) {
    HOME(
        key = HomeKey,
        labelRes = R.string.nav_home,
        selectedIcon = Icons.Filled.Home,
        unselectedIcon = Icons.Outlined.Home,
        testTag = "nav_tab_home",
    ),
    EXPLORE(
        key = ExploreKey,
        labelRes = R.string.nav_explore,
        selectedIcon = Icons.Filled.Explore,
        unselectedIcon = Icons.Outlined.Explore,
        testTag = "nav_tab_explore",
    ),
    TRASH(
        key = TrashKey,
        labelRes = R.string.nav_trash,
        selectedIcon = Icons.Filled.Delete,
        unselectedIcon = Icons.Outlined.DeleteOutline,
        testTag = "nav_tab_trash",
    ),
    SETTINGS(
        key = SettingsKey,
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        testTag = "nav_tab_settings",
    ),
}

@Composable
fun MassVoidMainShell(
    preferencesState: StateFlow<UserPreferencesState>,
    storageDashboardState: StateFlow<StorageDashboardUiState>,
    detectedVolumesState: StateFlow<List<DetectedStorageVolume>>,
    selectedVolumeIdState: StateFlow<String>,
    scanProgressState: StateFlow<ScanProgressState>,
    auditResultState: StateFlow<SpaceAuditResult?>,
    oemBatteryAdviceState: StateFlow<OemBatteryAdvice?>,
    whitelistEntriesState: StateFlow<List<WhitelistEntity>>,
    snackbarEvents: SharedFlow<UiSnackbarMessage>,
    isRefreshingState: StateFlow<Boolean>,
    onRefreshStorage: () -> Unit,
    onSelectVolume: (String) -> Unit,
    onStartSpaceAudit: (File?) -> Unit,
    onStartSpaceAuditSafUri: (Uri) -> Unit,
    onStopSpaceAudit: () -> Unit,
    onDismissOemAdvice: () -> Unit,
    exploreStateFlow: StateFlow<ExploreScanUiState>,
    onStartExploreToolScan: (ExploreToolCategory) -> Unit,
    onRefreshExploreScan: () -> Unit,
    onCloseExploreResults: () -> Unit,
    onToggleExploreItem: (String) -> Unit,
    onLongPressExploreItem: (String) -> Unit,
    onExitExploreMultiSelect: () -> Unit,
    onSelectExploreSafeOnly: () -> Unit,
    onClearExploreSelection: () -> Unit,
    onSelectAllInFolder: (String) -> Unit,
    onProtectFolderFromExplore: (ScanFindingItem) -> Unit,
    onExploreSearchQueryChange: (String) -> Unit,
    onExploreZoneFilterChange: (ZoneFilter) -> Unit,
    onExploreTypeFilterChange: (FindingTypeFilter) -> Unit,
    onExploreSortOrderChange: (ScanResultSortOrder) -> Unit,
    onExploreScreenshotAgeFilterChange: (ScreenshotAgeFilter) -> Unit,
    onConnectShizukuForCorpseFinder: () -> Unit,
    onResetExploreFilters: () -> Unit,
    onUpdateLargeOldConfig: (LargeOldFilterConfig) -> Unit,
    v07ToolsActions: V07ToolsActions,
    v08CacheCleanerActions: V08CacheCleanerActions,
    pendingCleanupSummaryState: StateFlow<CleanupValidationSummary?>,
    isCleanupExecutingState: StateFlow<Boolean>,
    pendingMediaStoreConsentState: StateFlow<PendingMediaStoreBatchConsent?>,
    onRequestCleanupConfirmation: () -> Unit,
    onConfirmCleanup: (CleanupMode) -> Unit,
    onDismissCleanupConfirmation: () -> Unit,
    onMediaStoreConsentCompleted: () -> Unit,
    trashedItemsState: StateFlow<List<VoidTrashEntity>>,
    disasterRecoveryCandidateState: StateFlow<DisasterRecoveryCandidate?>,
    isTrashBusyState: StateFlow<Boolean>,
    onRefreshTrashState: () -> Unit,
    onRestoreTrashItems: (List<VoidTrashEntity>) -> Unit,
    onPermanentlyDeleteTrashItems: (List<VoidTrashEntity>) -> Unit,
    onRecoverTrashFromManifest: () -> Unit,
    manualUpdateCheckStatusState: StateFlow<ManualUpdateCheckStatus>,
    onCheckForUpdates: () -> Unit,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onSelectTrashRetentionDays: (Int) -> Unit,
    onSelectAuditReminderDays: (Int) -> Unit,
    onAuditReminderNeedsNotificationPermission: () -> Unit,
    systemStatusSnapshotState: StateFlow<SystemStatusSnapshot?>,
    onRefreshSystemStatus: () -> Unit,
    onConnectShizukuFromStatus: () -> Unit,
    pendingShortcutActionState: StateFlow<MassVoidShortcutAction?>,
    onConsumeShortcutAction: () -> Unit,
    onAddWhitelistSafUri: (Uri) -> Unit,
    onAddWhitelistInternalDir: (File) -> Unit,
    onRemoveWhitelistEntry: (WhitelistEntity) -> Unit,
    onSystemSettingsUnavailable: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val backStack = rememberNavBackStack(HomeKey)
    val currentKey = backStack.lastOrNull() ?: HomeKey
    val activeTabKey = if (currentKey is WhitelistKey || currentKey is SystemStatusKey) {
        SettingsKey
    } else {
        currentKey
    }
    val pendingMediaStoreConsent by pendingMediaStoreConsentState.collectAsStateWithLifecycle()
    val pendingShortcutAction by pendingShortcutActionState.collectAsStateWithLifecycle()
    val trashedItemsForBadge by trashedItemsState.collectAsStateWithLifecycle()
    val trashBadgeCount = trashedItemsForBadge.size

    val mediaStoreConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) {
        onMediaStoreConsentCompleted()
    }

    LaunchedEffect(pendingMediaStoreConsent) {
        val consent = pendingMediaStoreConsent ?: return@LaunchedEffect
        val launched = runCatching {
            val request = IntentSenderRequest.Builder(consent.intentSender).build()
            mediaStoreConsentLauncher.launch(request)
            true
        }.getOrDefault(false)
        if (!launched) {
            onMediaStoreConsentCompleted()
        }
    }

    LaunchedEffect(snackbarEvents) {
        snackbarEvents.collect { event ->
            val args = event.formatArgs.toTypedArray()
            val message = event.rawMessage ?: if (args.isEmpty()) {
                context.getString(event.messageRes)
            } else {
                context.getString(event.messageRes, *args)
            }
            val _ = snackbarHostState.showSnackbar(message = message)
        }
    }

    LaunchedEffect(pendingShortcutAction) {
        val shortcut = pendingShortcutAction ?: return@LaunchedEffect
        while (backStack.size > 1) {
            val _ = backStack.removeLastOrNull()
        }
        when (shortcut) {
            MassVoidShortcutAction.OPEN_AUDIT -> {
                onStartSpaceAudit(null)
            }
            MassVoidShortcutAction.OPEN_SAFE_JUNK -> {
                backStack.add(ExploreKey)
                onStartExploreToolScan(ExploreToolCategory.SAFE_JUNK)
            }
            MassVoidShortcutAction.OPEN_CACHE_CLEANER -> {
                backStack.add(ExploreKey)
                onStartExploreToolScan(ExploreToolCategory.APP_CACHE_CLEANER)
            }
            MassVoidShortcutAction.OPEN_TRASH -> {
                backStack.add(TrashKey)
                onRefreshTrashState()
            }
        }
        onConsumeShortcutAction()
    }

    val itemColors = NavigationSuiteDefaults.itemColors(
        navigationBarItemColors = NavigationBarItemDefaults.colors(
            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedTextColor = MaterialTheme.colorScheme.onSurface,
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        navigationRailItemColors = NavigationRailItemDefaults.colors(
            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedTextColor = MaterialTheme.colorScheme.onSurface,
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
    )

    val destinationLabels = MassVoidDestination.entries.associateWith { destination ->
        stringResource(destination.labelRes)
    }
    val trashBadgeA11yDesc = if (trashBadgeCount > 0) {
        stringResource(R.string.nav_trash_badge_desc, trashBadgeCount)
    } else {
        null
    }

    NavigationSuiteScaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        navigationSuiteItems = {
            MassVoidDestination.entries.forEach { destination ->
                val isSelected = activeTabKey == destination.key
                val labelText = destinationLabels.getValue(destination)
                val showTrashBadge = destination == MassVoidDestination.TRASH && trashBadgeCount > 0
                val badgeA11yDesc = if (showTrashBadge) trashBadgeA11yDesc else null
                item(
                    selected = isSelected,
                    onClick = {
                        if ((currentKey is WhitelistKey || currentKey is SystemStatusKey) &&
                            destination.key == SettingsKey
                        ) {
                            val _ = backStack.removeLastOrNull()
                        } else if (!isSelected) {
                            while (backStack.size > 1) {
                                val _ = backStack.removeLastOrNull()
                            }
                            if (destination.key != HomeKey) {
                                backStack.add(destination.key)
                            }
                        }
                    },
                    icon = {
                        if (showTrashBadge) {
                            BadgedBox(
                                badge = {
                                    Badge(
                                        containerColor = MaterialTheme.colorScheme.secondary,
                                        contentColor = MaterialTheme.colorScheme.onSecondary,
                                    ) {
                                        Text(
                                            text = if (trashBadgeCount > 99) "99+" else trashBadgeCount.toString(),
                                            style = MassVoidTextStyles.CapacityCaption.copy(
                                                fontSize = MaterialTheme.typography.labelSmall.fontSize,
                                                lineHeight = MaterialTheme.typography.labelSmall.lineHeight,
                                            ),
                                        )
                                    }
                                },
                            ) {
                                Icon(
                                    imageVector = if (isSelected) destination.selectedIcon else destination.unselectedIcon,
                                    contentDescription = null,
                                )
                            }
                        } else {
                            Icon(
                                imageVector = if (isSelected) destination.selectedIcon else destination.unselectedIcon,
                                contentDescription = null,
                            )
                        }
                    },
                    label = {
                        Text(
                            text = labelText,
                            maxLines = 2,
                            textAlign = TextAlign.Center,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    colors = itemColors,
                    modifier = Modifier
                        .testTag(destination.testTag)
                        .then(
                            if (badgeA11yDesc != null) {
                                Modifier.semantics {
                                    contentDescription = "$labelText, $badgeA11yDesc"
                                }
                            } else {
                                Modifier
                            },
                        ),
                )
            }
        },
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding),
            ) {
                NavDisplay(
                    modifier = Modifier.fillMaxSize(),
                    backStack = backStack,
                    onBack = {
                        if (backStack.size > 1) {
                            val _ = backStack.removeLastOrNull()
                        }
                    },
                    entryDecorators = listOf(
                        rememberSaveableStateHolderNavEntryDecorator(),
                        rememberViewModelStoreNavEntryDecorator(),
                    ),
                    entryProvider = { key ->
                        when (key) {
                            is HomeKey -> NavEntry(key) {
                                // Collect state inside NavEntry so updates recompose immediately despite NavDisplay caching entries by backStack.
                                val uiState by storageDashboardState.collectAsStateWithLifecycle()
                                val detectedVolumes by detectedVolumesState.collectAsStateWithLifecycle()
                                val selectedVolumeId by selectedVolumeIdState.collectAsStateWithLifecycle()
                                val scanProgress by scanProgressState.collectAsStateWithLifecycle()
                                val auditResult by auditResultState.collectAsStateWithLifecycle()
                                val oemBatteryAdvice by oemBatteryAdviceState.collectAsStateWithLifecycle()
                                val isRefreshing by isRefreshingState.collectAsStateWithLifecycle()

                                HomeScreen(
                                    uiState = uiState,
                                    detectedVolumes = detectedVolumes,
                                    selectedVolumeId = selectedVolumeId,
                                    scanProgress = scanProgress,
                                    auditResult = auditResult,
                                    oemBatteryAdvice = oemBatteryAdvice,
                                    isRefreshing = isRefreshing,
                                    onRefresh = onRefreshStorage,
                                    onSelectVolume = onSelectVolume,
                                    onStartSpaceAudit = onStartSpaceAudit,
                                    onStartSpaceAuditSafUri = onStartSpaceAuditSafUri,
                                    onStopSpaceAudit = onStopSpaceAudit,
                                    onDismissOemAdvice = onDismissOemAdvice,
                                )
                            }

                            is ExploreKey -> NavEntry(key) {
                                val dashboardState by storageDashboardState.collectAsStateWithLifecycle()
                                val detectedVolumes by detectedVolumesState.collectAsStateWithLifecycle()
                                val selectedVolumeId by selectedVolumeIdState.collectAsStateWithLifecycle()
                                val exploreState by exploreStateFlow.collectAsStateWithLifecycle()
                                val pendingCleanupSummary by pendingCleanupSummaryState.collectAsStateWithLifecycle()
                                val isCleanupExecuting by isCleanupExecutingState.collectAsStateWithLifecycle()
                                val preferences by preferencesState.collectAsStateWithLifecycle()
                                val hasPermission = (dashboardState as? StorageDashboardUiState.Ready)
                                    ?.snapshot
                                    ?.hasStoragePermission
                                    ?: true
                                val activeVolLabel = detectedVolumes
                                    .firstOrNull { it.id == selectedVolumeId }
                                    ?.label
                                    ?: stringResource(R.string.home_volume_internal)

                                ExploreScreen(
                                    exploreState = exploreState,
                                    hasStoragePermission = hasPermission,
                                    selectedVolumeLabel = activeVolLabel,
                                    onRefreshPermission = onRefreshStorage,
                                    onStartToolScan = onStartExploreToolScan,
                                    onPullToRefresh = onRefreshExploreScan,
                                    onCloseResults = onCloseExploreResults,
                                    onToggleItemSelection = onToggleExploreItem,
                                    onLongPressItem = onLongPressExploreItem,
                                    onExitMultiSelect = onExitExploreMultiSelect,
                                    onSelectSafeZoneOnly = onSelectExploreSafeOnly,
                                    onClearAllSelection = onClearExploreSelection,
                                    onSelectAllInFolder = onSelectAllInFolder,
                                    onProtectFolderToWhitelist = onProtectFolderFromExplore,
                                    onSearchQueryChange = onExploreSearchQueryChange,
                                    onZoneFilterChange = onExploreZoneFilterChange,
                                    onTypeFilterChange = onExploreTypeFilterChange,
                                    onSortOrderChange = onExploreSortOrderChange,
                                    onScreenshotAgeFilterChange = onExploreScreenshotAgeFilterChange,
                                    onConnectShizuku = onConnectShizukuForCorpseFinder,
                                    onResetFilters = onResetExploreFilters,
                                    onLargeOldConfigChange = onUpdateLargeOldConfig,
                                    v07ToolsActions = v07ToolsActions,
                                    v08CacheCleanerActions = v08CacheCleanerActions,
                                    pendingCleanupSummary = pendingCleanupSummary,
                                    trashRetentionDays = preferences.trashRetentionDays,
                                    isCleanupExecuting = isCleanupExecuting,
                                    onRequestCleanupConfirmation = onRequestCleanupConfirmation,
                                    onConfirmCleanup = onConfirmCleanup,
                                    onDismissCleanupConfirmation = onDismissCleanupConfirmation,
                                )
                            }

                            is TrashKey -> NavEntry(key) {
                                val trashedItems by trashedItemsState.collectAsStateWithLifecycle()
                                val preferences by preferencesState.collectAsStateWithLifecycle()
                                val disasterRecoveryCandidate by disasterRecoveryCandidateState.collectAsStateWithLifecycle()
                                val isTrashBusy by isTrashBusyState.collectAsStateWithLifecycle()

                                TrashScreen(
                                    trashedItems = trashedItems,
                                    retentionDays = preferences.trashRetentionDays,
                                    disasterRecoveryCandidate = disasterRecoveryCandidate,
                                    isTrashBusy = isTrashBusy,
                                    onRefreshTrashState = onRefreshTrashState,
                                    onRestoreItems = onRestoreTrashItems,
                                    onPermanentlyDeleteItems = onPermanentlyDeleteTrashItems,
                                    onRecoverFromManifest = onRecoverTrashFromManifest,
                                )
                            }

                            is SettingsKey -> NavEntry(key) {
                                val preferences by preferencesState.collectAsStateWithLifecycle()
                                val whitelistEntries by whitelistEntriesState.collectAsStateWithLifecycle()
                                val manualUpdateCheckStatus by manualUpdateCheckStatusState.collectAsStateWithLifecycle()

                                SettingsScreen(
                                    preferences = preferences,
                                    whitelistCount = whitelistEntries.size,
                                    manualUpdateCheckStatus = manualUpdateCheckStatus,
                                    onCheckForUpdates = onCheckForUpdates,
                                    onSelectThemeMode = onSelectThemeMode,
                                    onToggleDynamicColor = onToggleDynamicColor,
                                    onSelectTrashRetentionDays = onSelectTrashRetentionDays,
                                    onSelectAuditReminderDays = onSelectAuditReminderDays,
                                    onAuditReminderNeedsNotificationPermission = onAuditReminderNeedsNotificationPermission,
                                    onOpenWhitelist = {
                                        if (backStack.lastOrNull() != WhitelistKey) {
                                            backStack.add(WhitelistKey)
                                        }
                                    },
                                    onOpenSystemStatus = {
                                        if (backStack.lastOrNull() != SystemStatusKey) {
                                            onRefreshSystemStatus()
                                            backStack.add(SystemStatusKey)
                                        }
                                    },
                                )
                            }

                            is SystemStatusKey -> NavEntry(key) {
                                val systemStatusSnapshot by systemStatusSnapshotState.collectAsStateWithLifecycle()

                                SystemStatusScreen(
                                    snapshot = systemStatusSnapshot,
                                    onNavigateBack = {
                                        if (backStack.size > 1) {
                                            val _ = backStack.removeLastOrNull()
                                        }
                                    },
                                    onRefresh = onRefreshSystemStatus,
                                    onConnectShizuku = onConnectShizukuFromStatus,
                                    onSettingsIntentFailed = onSystemSettingsUnavailable,
                                )
                            }

                            is WhitelistKey -> NavEntry(key) {
                                val whitelistEntries by whitelistEntriesState.collectAsStateWithLifecycle()

                                WhitelistScreen(
                                    entries = whitelistEntries,
                                    onNavigateBack = {
                                        if (backStack.size > 1) {
                                            val _ = backStack.removeLastOrNull()
                                        }
                                    },
                                    onAddSafUri = onAddWhitelistSafUri,
                                    onAddInternalDirectory = onAddWhitelistInternalDir,
                                    onRemoveEntry = onRemoveWhitelistEntry,
                                )
                            }

                            else -> NavEntry(key) {
                                val uiState by storageDashboardState.collectAsStateWithLifecycle()
                                val detectedVolumes by detectedVolumesState.collectAsStateWithLifecycle()
                                val selectedVolumeId by selectedVolumeIdState.collectAsStateWithLifecycle()
                                val scanProgress by scanProgressState.collectAsStateWithLifecycle()
                                val auditResult by auditResultState.collectAsStateWithLifecycle()
                                val oemBatteryAdvice by oemBatteryAdviceState.collectAsStateWithLifecycle()
                                val isRefreshing by isRefreshingState.collectAsStateWithLifecycle()

                                HomeScreen(
                                    uiState = uiState,
                                    detectedVolumes = detectedVolumes,
                                    selectedVolumeId = selectedVolumeId,
                                    scanProgress = scanProgress,
                                    auditResult = auditResult,
                                    oemBatteryAdvice = oemBatteryAdvice,
                                    isRefreshing = isRefreshing,
                                    onRefresh = onRefreshStorage,
                                    onSelectVolume = onSelectVolume,
                                    onStartSpaceAudit = onStartSpaceAudit,
                                    onStartSpaceAuditSafUri = onStartSpaceAuditSafUri,
                                    onStopSpaceAudit = onStopSpaceAudit,
                                    onDismissOemAdvice = onDismissOemAdvice,
                                )
                            }
                        }
                    },
                )
            }
        }
    }
}
