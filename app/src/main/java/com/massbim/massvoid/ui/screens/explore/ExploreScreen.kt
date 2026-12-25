package com.massbim.massvoid.ui.screens.explore

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlexBox
import androidx.compose.foundation.layout.FlexWrap
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.AutoAwesomeMotion
import androidx.compose.material.icons.outlined.Cached
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderDelete
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Screenshot
import androidx.compose.material.icons.outlined.Swipe
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.massbim.massvoid.R
import com.massbim.massvoid.domain.scanner.ExploreToolCategory
import com.massbim.massvoid.domain.scanner.FindingTypeFilter
import com.massbim.massvoid.domain.scanner.LargeOldFilterConfig
import com.massbim.massvoid.domain.scanner.ScanFindingItem
import com.massbim.massvoid.domain.scanner.ScanResultSortOrder
import com.massbim.massvoid.domain.scanner.ScreenshotAgeFilter
import com.massbim.massvoid.domain.scanner.ZoneFilter
import com.massbim.massvoid.domain.trash.CleanupMode
import com.massbim.massvoid.domain.trash.CleanupValidationSummary
import com.massbim.massvoid.ui.components.CleanupConfirmDialog
import com.massbim.massvoid.ui.components.ModulePreviewBottomSheet
import com.massbim.massvoid.ui.components.SkeletonShimmerCard
import com.massbim.massvoid.ui.components.rememberStoragePermissionLauncher
import com.massbim.massvoid.ui.model.RoadmapCatalog
import com.massbim.massvoid.ui.model.UpcomingModuleSpec

import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import com.massbim.massvoid.ui.theme.MassVoidTextStyles

private enum class ToolGroupTone {
    PRIMARY,
    SECONDARY,
    TERTIARY,
}

private data class ActiveToolCardSpec(
    val category: ExploreToolCategory,
    val titleRes: Int,
    val descRes: Int,
    val icon: ImageVector,
)

private data class ActiveToolGroupSpec(
    val id: String,
    val titleRes: Int,
    val descRes: Int,
    val tone: ToolGroupTone,
    val tools: List<ActiveToolCardSpec>,
)

private val ACTIVE_TOOL_GROUPS = listOf(
    ActiveToolGroupSpec(
        id = "quick_clean",
        titleRes = R.string.explore_group_quick_title,
        descRes = R.string.explore_group_quick_desc,
        tone = ToolGroupTone.PRIMARY,
        tools = listOf(
            ActiveToolCardSpec(
                category = ExploreToolCategory.SAFE_JUNK,
                titleRes = R.string.explore_tool_safe_junk_title,
                descRes = R.string.explore_tool_safe_junk_desc,
                icon = Icons.Outlined.CleaningServices,
            ),
            ActiveToolCardSpec(
                category = ExploreToolCategory.MESSENGER_CLEANER,
                titleRes = R.string.explore_tool_messenger_title,
                descRes = R.string.explore_tool_messenger_desc,
                icon = Icons.AutoMirrored.Outlined.Chat,
            ),
            ActiveToolCardSpec(
                category = ExploreToolCategory.LARGE_OLD_FILES,
                titleRes = R.string.explore_tool_large_old_title,
                descRes = R.string.explore_tool_large_old_desc,
                icon = Icons.Outlined.Schedule,
            ),
            ActiveToolCardSpec(
                category = ExploreToolCategory.NOMEDIA_AUDITOR,
                titleRes = R.string.explore_tool_nomedia_title,
                descRes = R.string.explore_tool_nomedia_desc,
                icon = Icons.Outlined.VisibilityOff,
            ),
        ),
    ),
    ActiveToolGroupSpec(
        id = "media_files",
        titleRes = R.string.explore_group_media_title,
        descRes = R.string.explore_group_media_desc,
        tone = ToolGroupTone.SECONDARY,
        tools = listOf(
            ActiveToolCardSpec(
                category = ExploreToolCategory.DUPLICATE_FILES,
                titleRes = R.string.explore_tool_duplicate_title,
                descRes = R.string.explore_tool_duplicate_desc,
                icon = Icons.Outlined.ContentCopy,
            ),
            ActiveToolCardSpec(
                category = ExploreToolCategory.SIMILAR_BLURRY_PHOTOS,
                titleRes = R.string.explore_tool_similar_title,
                descRes = R.string.explore_tool_similar_desc,
                icon = Icons.Outlined.PhotoLibrary,
            ),
            ActiveToolCardSpec(
                category = ExploreToolCategory.SCREENSHOT_MANAGER,
                titleRes = R.string.explore_tool_screenshot_title,
                descRes = R.string.explore_tool_screenshot_desc,
                icon = Icons.Outlined.Screenshot,
            ),
            ActiveToolCardSpec(
                category = ExploreToolCategory.SWIPE_DECLUTTER,
                titleRes = R.string.explore_tool_swiper_title,
                descRes = R.string.explore_tool_swiper_desc,
                icon = Icons.Outlined.Swipe,
            ),
            ActiveToolCardSpec(
                category = ExploreToolCategory.MEDIA_SQUEEZER,
                titleRes = R.string.explore_tool_squeezer_title,
                descRes = R.string.explore_tool_squeezer_desc,
                icon = Icons.Outlined.Compress,
            ),
        ),
    ),
    ActiveToolGroupSpec(
        id = "apps_residue",
        titleRes = R.string.explore_group_apps_title,
        descRes = R.string.explore_group_apps_desc,
        tone = ToolGroupTone.TERTIARY,
        tools = listOf(
            ActiveToolCardSpec(
                category = ExploreToolCategory.SMART_APK_MANAGER,
                titleRes = R.string.explore_tool_apk_title,
                descRes = R.string.explore_tool_apk_desc,
                icon = Icons.Outlined.Android,
            ),
            ActiveToolCardSpec(
                category = ExploreToolCategory.APP_CONTROL,
                titleRes = R.string.explore_tool_appcontrol_title,
                descRes = R.string.explore_tool_appcontrol_desc,
                icon = Icons.Outlined.Apps,
            ),
            ActiveToolCardSpec(
                category = ExploreToolCategory.APP_CACHE_CLEANER,
                titleRes = R.string.explore_tool_cache_cleaner_title,
                descRes = R.string.explore_tool_cache_cleaner_desc,
                icon = Icons.Outlined.Cached,
            ),
            ActiveToolCardSpec(
                category = ExploreToolCategory.CORPSE_FINDER,
                titleRes = R.string.explore_tool_corpse_title,
                descRes = R.string.explore_tool_corpse_desc,
                icon = Icons.Outlined.FolderDelete,
            ),
        ),
    ),
)

@Composable
fun ExploreScreen(
    exploreState: ExploreScanUiState,
    hasStoragePermission: Boolean,
    selectedVolumeLabel: String,
    onRefreshPermission: () -> Unit,
    onStartToolScan: (ExploreToolCategory) -> Unit,
    onPullToRefresh: () -> Unit,
    onCloseResults: () -> Unit,
    onToggleItemSelection: (String) -> Unit,
    onLongPressItem: (String) -> Unit,
    onExitMultiSelect: () -> Unit,
    onSelectSafeZoneOnly: () -> Unit,
    onClearAllSelection: () -> Unit,
    onSelectAllInFolder: (String) -> Unit,
    onProtectFolderToWhitelist: (ScanFindingItem) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onZoneFilterChange: (ZoneFilter) -> Unit,
    onTypeFilterChange: (FindingTypeFilter) -> Unit,
    onSortOrderChange: (ScanResultSortOrder) -> Unit,
    onScreenshotAgeFilterChange: (ScreenshotAgeFilter) -> Unit,
    onConnectShizuku: () -> Unit,
    onResetFilters: () -> Unit,
    onLargeOldConfigChange: (LargeOldFilterConfig) -> Unit,
    v07ToolsActions: V07ToolsActions,
    v08CacheCleanerActions: V08CacheCleanerActions,
    pendingCleanupSummary: CleanupValidationSummary?,
    trashRetentionDays: Int,
    isCleanupExecuting: Boolean,
    onRequestCleanupConfirmation: () -> Unit,
    onConfirmCleanup: (CleanupMode) -> Unit,
    onDismissCleanupConfirmation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val permissionLauncher = rememberStoragePermissionLauncher {
        onRefreshPermission()
    }
    var selectedUpcomingModule by remember { mutableStateOf<UpcomingModuleSpec?>(null) }

    when (exploreState) {
        is ExploreScanUiState.Ready -> {
            ExploreResultsView(
                state = exploreState,
                onNavigateBack = onCloseResults,
                onPullToRefresh = onPullToRefresh,
                onToggleItemSelection = onToggleItemSelection,
                onLongPressItem = onLongPressItem,
                onExitMultiSelect = onExitMultiSelect,
                onSelectSafeZoneOnly = onSelectSafeZoneOnly,
                onClearAllSelection = onClearAllSelection,
                onSelectAllInFolder = onSelectAllInFolder,
                onProtectFolderToWhitelist = onProtectFolderToWhitelist,
                onSearchQueryChange = onSearchQueryChange,
                onZoneFilterChange = onZoneFilterChange,
                onTypeFilterChange = onTypeFilterChange,
                onSortOrderChange = onSortOrderChange,
                onScreenshotAgeFilterChange = onScreenshotAgeFilterChange,
                onConnectShizuku = onConnectShizuku,
                onResetFilters = onResetFilters,
                onLargeOldConfigChange = onLargeOldConfigChange,
                pendingCleanupSummary = pendingCleanupSummary,
                trashRetentionDays = trashRetentionDays,
                isCleanupExecuting = isCleanupExecuting,
                onRequestCleanupConfirmation = onRequestCleanupConfirmation,
                onConfirmCleanup = onConfirmCleanup,
                onDismissCleanupConfirmation = onDismissCleanupConfirmation,
                modifier = modifier,
            )
        }

        is ExploreScanUiState.SwipeDeclutter -> {
            SwipeDeclutterScreen(
                session = exploreState.session,
                onNavigateBack = onCloseResults,
                onDecision = v07ToolsActions.onSwipeDecision,
                onUndo = v07ToolsActions.onSwipeUndo,
                onResetSession = v07ToolsActions.onSwipeResetSession,
                onFilterChange = v07ToolsActions.onSwipeFilterChange,
                onSortChange = v07ToolsActions.onSwipeSortChange,
                onProtectCurrentFolder = v07ToolsActions.onSwipeProtectFolder,
                onProcessTrashQueue = v07ToolsActions.onSwipeProcessTrashQueue,
                onRescan = { onStartToolScan(ExploreToolCategory.SWIPE_DECLUTTER) },
                modifier = modifier,
            )
            pendingCleanupSummary?.let { summary ->
                CleanupConfirmDialog(
                    summary = summary,
                    retentionDays = trashRetentionDays,
                    onConfirm = onConfirmCleanup,
                    onDismiss = onDismissCleanupConfirmation,
                )
            }
        }

        is ExploreScanUiState.MediaSqueezer -> {
            MediaSqueezerScreen(
                session = exploreState.session,
                onNavigateBack = onCloseResults,
                onToggleCandidate = v07ToolsActions.onSqueezerToggleCandidate,
                onSelectAllReady = v07ToolsActions.onSqueezerSelectAllReady,
                onClearSelection = v07ToolsActions.onSqueezerClearSelection,
                onSelectPreset = v07ToolsActions.onSqueezerSelectPreset,
                onToggleProtectMotionAndHdr = v07ToolsActions.onSqueezerToggleProtectMotionHdr,
                onToggleBackupToTrash = v07ToolsActions.onSqueezerToggleBackupToTrash,
                onFilterModeChange = v07ToolsActions.onSqueezerFilterChange,
                onExecuteCompress = v07ToolsActions.onSqueezerExecuteCompress,
                onRescan = { onStartToolScan(ExploreToolCategory.MEDIA_SQUEEZER) },
                modifier = modifier,
            )
        }

        is ExploreScanUiState.AppControl -> {
            AppControlScreen(
                session = exploreState.session,
                onNavigateBack = onCloseResults,
                onRefresh = v07ToolsActions.onAppControlRefresh,
                onRequestUsageAccess = v07ToolsActions.onAppControlRequestUsageAccess,
                onTabChange = v07ToolsActions.onAppControlTabChange,
                onSortChange = v07ToolsActions.onAppControlSortChange,
                onUnusedThresholdChange = v07ToolsActions.onAppControlUnusedThresholdChange,
                onToggleSystemApps = v07ToolsActions.onAppControlToggleSystemApps,
                onSearchQueryChange = v07ToolsActions.onAppControlSearchQueryChange,
                onExtractApk = v07ToolsActions.onAppControlExtractApk,
                onShareApk = v07ToolsActions.onAppControlShareApk,
                onOpenAppInfo = v07ToolsActions.onAppControlOpenAppInfo,
                onUninstallApp = v07ToolsActions.onAppControlUninstallApp,
                modifier = modifier,
            )
        }

        is ExploreScanUiState.AppCacheCleaner -> {
            CacheCleanerScreen(
                session = exploreState.session,
                actions = v08CacheCleanerActions,
                onNavigateBack = onCloseResults,
                modifier = modifier,
            )
        }

        is ExploreScanUiState.Scanning -> {
            BackHandler { onCloseResults() }
            Box(
                modifier = modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 680.dp)
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("explore_scanning_card"),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                        ),
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            TwoStepFlowStrip(activeStep = 1)
                            Text(
                                text = stringResource(
                                    R.string.explore_scanning_title,
                                    stringResource(toolTitleResForCategory(exploreState.category)),
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Text(
                                text = "${exploreState.volumeLabel} • ${stringResource(R.string.explore_scanning_desc)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedButton(
                                onClick = onCloseResults,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("explore_scanning_cancel_button"),
                            ) {
                                Text(text = stringResource(R.string.explore_scanning_cancel))
                            }
                        }
                    }
                    SkeletonShimmerCard()
                }
            }
        }

        is ExploreScanUiState.Error -> {
            BackHandler { onCloseResults() }
            Box(
                modifier = modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 680.dp)
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("explore_error_card"),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                        ),
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(28.dp),
                            )
                            Text(
                                text = exploreState.message,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            FlexBox(
                                modifier = Modifier.fillMaxWidth(),
                                config = {
                                    wrap(FlexWrap.Wrap)
                                    gap(10.dp)
                                },
                            ) {
                                OutlinedButton(
                                    onClick = onCloseResults,
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text(text = stringResource(R.string.explore_results_back_desc))
                                }
                                Button(
                                    onClick = { onStartToolScan(exploreState.category) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("explore_error_retry_button"),
                                ) {
                                    Text(text = stringResource(R.string.explore_error_retry))
                                }
                            }
                        }
                    }
                }
            }
        }

        is ExploreScanUiState.Idle -> {
            BoxWithConstraints(
                modifier = modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter,
            ) {
                val isWideLayout = maxWidth >= 600.dp
                val contentMaxWidth = if (isWideLayout) 1040.dp else 680.dp
                val horizontalPadding = if (isWideLayout) 24.dp else 20.dp

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = contentMaxWidth),
                    contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    item(key = "explore_header") {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(R.string.explore_title),
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "${stringResource(R.string.explore_subtitle)} • $selectedVolumeLabel",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    if (!hasStoragePermission) {
                        item(key = "explore_perm_banner") {
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("explore_permission_banner"),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                ),
                                shape = MaterialTheme.shapes.medium,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.FolderOff,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.home_perm_banner_title),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        )
                                        Text(
                                            text = stringResource(R.string.home_perm_banner_desc),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        )
                                    }
                                    Button(
                                        onClick = { permissionLauncher.launch() },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Text(text = stringResource(R.string.home_perm_banner_action))
                                    }
                                }
                            }
                        }
                    }

                    item(key = "explore_flow_strip") {
                        TwoStepFlowStrip(activeStep = 1)
                    }

                    item(key = "explore_quick_scan_hero") {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ),
                            shape = MaterialTheme.shapes.large,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primary,
                                        shape = MaterialTheme.shapes.medium,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.AutoAwesome,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier
                                                .padding(10.dp)
                                                .size(22.dp),
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.explore_scan_all_cta),
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = stringResource(R.string.explore_scan_all_card_desc),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Button(
                                    onClick = { onStartToolScan(ExploreToolCategory.ALL) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("explore_scan_all_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Radar,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.size(8.dp))
                                    Text(text = stringResource(R.string.explore_scan_all_cta))
                                }
                            }
                        }
                    }

                    ACTIVE_TOOL_GROUPS.forEach { group ->
                        item(key = "explore_group_header_${group.id}") {
                            Column(
                                modifier = Modifier.padding(top = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = stringResource(group.titleRes),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(group.descRes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        if (isWideLayout) {
                            val rows = group.tools.chunked(2)
                            items(
                                items = rows,
                                key = { pair -> "${group.id}_${pair.joinToString("_") { it.category.id }}" },
                            ) { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    for (tool in rowItems) {
                                        ActiveScannerToolCard(
                                            tool = tool,
                                            tone = group.tone,
                                            onClick = { onStartToolScan(tool.category) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("explore_tool_${tool.category.id}"),
                                        )
                                    }
                                    if (rowItems.size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        } else {
                            items(
                                items = group.tools,
                                key = { it.category.id },
                            ) { tool ->
                                ActiveScannerToolCard(
                                    tool = tool,
                                    tone = group.tone,
                                    onClick = { onStartToolScan(tool.category) },
                                    modifier = Modifier.testTag("explore_tool_${tool.category.id}"),
                                )
                            }
                        }
                    }

                    if (RoadmapCatalog.exploreModules.isNotEmpty()) {
                        item(key = "explore_upcoming_label") {
                            Text(
                                text = stringResource(R.string.explore_upcoming_header),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }

                        items(
                            items = RoadmapCatalog.exploreModules,
                            key = { it.id },
                        ) { module ->
                            UpcomingModuleCard(
                                module = module,
                                onClick = { selectedUpcomingModule = module },
                                modifier = Modifier.testTag("explore_module_${module.id}"),
                            )
                        }
                    }
                }
            }
        }
    }

    selectedUpcomingModule?.let { module ->
        ModulePreviewBottomSheet(
            module = module,
            onDismiss = { selectedUpcomingModule = null },
        )
    }
}

@Composable
internal fun TwoStepFlowStrip(
    activeStep: Int,
    modifier: Modifier = Modifier,
) {
    val isStep1 = activeStep == 1
    FlexBox(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
        config = {
            wrap(FlexWrap.Wrap)
            columnGap(8.dp)
            rowGap(6.dp)
        },
    ) {
        FlowStepPill(
            text = stringResource(R.string.explore_flow_step_1),
            isActive = isStep1,
        )
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(top = 4.dp)
                .size(16.dp),
        )
        FlowStepPill(
            text = stringResource(R.string.explore_flow_step_2),
            isActive = !isStep1,
        )
    }
}

@Composable
private fun FlowStepPill(
    text: String,
    isActive: Boolean,
) {
    val containerColor = if (isActive) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = if (isActive) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        color = containerColor,
        shape = MaterialTheme.shapes.small,
    ) {
        Text(
            text = text,
            style = MassVoidTextStyles.CapacityCaption.copy(
                fontFamily = MaterialTheme.typography.labelMedium.fontFamily,
                fontSize = MaterialTheme.typography.labelMedium.fontSize,
                lineHeight = MaterialTheme.typography.labelMedium.lineHeight,
            ),
            color = contentColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun ActiveScannerToolCard(
    tool: ActiveToolCardSpec,
    tone: ToolGroupTone,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val iconContainerColor: Color
    val iconTintColor: Color
    when (tone) {
        ToolGroupTone.PRIMARY -> {
            iconContainerColor = MaterialTheme.colorScheme.primaryContainer
            iconTintColor = MaterialTheme.colorScheme.onPrimaryContainer
        }
        ToolGroupTone.SECONDARY -> {
            iconContainerColor = MaterialTheme.colorScheme.secondaryContainer
            iconTintColor = MaterialTheme.colorScheme.onSecondaryContainer
        }
        ToolGroupTone.TERTIARY -> {
            iconContainerColor = MaterialTheme.colorScheme.tertiaryContainer
            iconTintColor = MaterialTheme.colorScheme.onTertiaryContainer
        }
    }

    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        shape = MaterialTheme.shapes.large,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                color = iconContainerColor,
                shape = MaterialTheme.shapes.medium,
            ) {
                Icon(
                    imageVector = tool.icon,
                    contentDescription = null,
                    tint = iconTintColor,
                    modifier = Modifier
                        .padding(10.dp)
                        .size(22.dp),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = stringResource(tool.titleRes),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(tool.descRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun UpcomingModuleCard(
    module: UpcomingModuleSpec,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = MaterialTheme.shapes.small,
            ) {
                Icon(
                    imageVector = module.icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(10.dp)
                        .size(22.dp),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FlexBox(
                    modifier = Modifier.fillMaxWidth(),
                    config = {
                        wrap(FlexWrap.Wrap)
                        columnGap(8.dp)
                        rowGap(4.dp)
                    },
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.extraSmall,
                    ) {
                        Text(
                            text = module.targetVersion,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                    Text(
                        text = module.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Text(
                    text = module.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
