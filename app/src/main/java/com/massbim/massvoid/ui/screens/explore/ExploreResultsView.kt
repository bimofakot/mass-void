package com.massbim.massvoid.ui.screens.explore

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderDelete
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Screenshot
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.massbim.massvoid.R
import com.massbim.massvoid.core.util.LocaleFormatters
import com.massbim.massvoid.domain.WhitelistMatcher
import com.massbim.massvoid.domain.scanner.ExploreScanResult
import com.massbim.massvoid.domain.scanner.ExploreToolCategory
import com.massbim.massvoid.domain.scanner.FindingTypeFilter
import com.massbim.massvoid.domain.scanner.JunkFindingKind
import com.massbim.massvoid.domain.scanner.LargeOldFilterConfig
import com.massbim.massvoid.domain.scanner.PreviewMediaType
import com.massbim.massvoid.domain.scanner.ScanFilterSortState
import com.massbim.massvoid.domain.scanner.ScanFindingItem
import com.massbim.massvoid.domain.scanner.ScanResultFilterSort
import com.massbim.massvoid.domain.scanner.ScanResultSortOrder
import com.massbim.massvoid.domain.scanner.ScanZone
import com.massbim.massvoid.domain.scanner.ScreenshotAgeFilter
import com.massbim.massvoid.domain.scanner.ZoneFilter
import com.massbim.massvoid.domain.trash.CleanupMode
import com.massbim.massvoid.domain.trash.CleanupValidationSummary
import com.massbim.massvoid.ui.components.CleanupConfirmDialog
import com.massbim.massvoid.ui.components.SafeMediaPreviewBottomSheet
import com.massbim.massvoid.ui.theme.MassVoidTextStyles
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExploreResultsView(
    state: ExploreScanUiState.Ready,
    onNavigateBack: () -> Unit,
    onPullToRefresh: () -> Unit,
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
    pendingCleanupSummary: CleanupValidationSummary?,
    trashRetentionDays: Int,
    isCleanupExecuting: Boolean,
    onRequestCleanupConfirmation: () -> Unit,
    onConfirmCleanup: (CleanupMode) -> Unit,
    onDismissCleanupConfirmation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler {
        if (state.isMultiSelectMode) {
            onExitMultiSelect()
        } else {
            onNavigateBack()
        }
    }

    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var previewItem by remember { mutableStateOf<ScanFindingItem?>(null) }
    var showSortMenu by rememberSaveable { mutableStateOf(false) }

    val filteredItems = remember(state.result.items, state.filterSort) {
        ScanResultFilterSort.apply(state.result.items, state.filterSort)
    }
    val safeFiltered = remember(filteredItems) {
        filteredItems.filter { it.zone == ScanZone.SAFE }
    }
    val reviewFiltered = remember(filteredItems) {
        filteredItems.filter { it.zone == ScanZone.REVIEW }
    }

    val selectedItems = remember(state.result.items, state.selectedIds) {
        state.result.items.filter { it.id in state.selectedIds }
    }
    val selectedDiskBytes = remember(selectedItems) {
        selectedItems.sumOf { it.diskBytes }
    }
    val selectedSafeCount = remember(selectedItems) {
        selectedItems.count { it.zone == ScanZone.SAFE }
    }
    val selectedReviewCount = remember(selectedItems) {
        selectedItems.count { it.zone == ScanZone.REVIEW }
    }

    val renderFindingItem: @Composable (ScanFindingItem, Modifier) -> Unit = { item, itemModifier ->
        ScanFindingItemRow(
            item = item,
            isSelected = item.id in state.selectedIds,
            isMultiSelectMode = state.isMultiSelectMode,
            onToggleSelect = { onToggleItemSelection(item.id) },
            onTapBody = {
                if (state.isMultiSelectMode) {
                    onToggleItemSelection(item.id)
                } else {
                    previewItem = item
                }
            },
            onLongPress = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onLongPressItem(item.id)
            },
            onOpenPreview = { previewItem = item },
            onProtectFolder = { onProtectFolderToWhitelist(item) },
            onSelectFolder = { onSelectAllInFolder(item.parentFolderPath) },
            modifier = itemModifier,
        )
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
    ) {
        val isWideLayout = maxWidth >= 600.dp
        val itemColumns = if (maxWidth >= 840.dp) 2 else 1
        val contentMaxWidth = if (isWideLayout) 1040.dp else 720.dp
        val horizontalPadding = if (isWideLayout) 24.dp else 16.dp
        val screenshotColumns = when {
            maxWidth >= 840.dp -> 4
            maxWidth >= 600.dp -> 3
            else -> 2
        }

        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
        // Header Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = contentMaxWidth)
                .padding(horizontal = horizontalPadding, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconButton(
                    onClick = {
                        if (state.isMultiSelectMode) onExitMultiSelect() else onNavigateBack()
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("explore_results_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = stringResource(R.string.explore_results_back_desc),
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (state.isMultiSelectMode) {
                            stringResource(R.string.explore_multiselect_active, state.selectedIds.size)
                        } else {
                            stringResource(toolTitleResForCategory(state.result.toolCategory))
                        },
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(
                            R.string.explore_results_subtitle_count,
                            state.result.volumeLabel,
                            state.result.items.size,
                        ),
                        style = MassVoidTextStyles.CapacityCaption.copy(
                            fontFamily = MaterialTheme.typography.bodySmall.fontFamily,
                            fontSize = MaterialTheme.typography.bodySmall.fontSize,
                            lineHeight = MaterialTheme.typography.bodySmall.lineHeight,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (state.isMultiSelectMode) {
                    TextButton(
                        onClick = onExitMultiSelect,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("explore_multiselect_exit_button"),
                    ) {
                        Text(text = stringResource(R.string.explore_multiselect_exit))
                    }
                } else {
                    Box {
                        IconButton(
                            onClick = { showSortMenu = true },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("explore_sort_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.Sort,
                                contentDescription = stringResource(R.string.explore_sort_label),
                            )
                        }
                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.explore_sort_size_desc)) },
                                onClick = {
                                    showSortMenu = false
                                    onSortOrderChange(ScanResultSortOrder.SIZE_DESC)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.explore_sort_oldest)) },
                                onClick = {
                                    showSortMenu = false
                                    onSortOrderChange(ScanResultSortOrder.OLDEST_FIRST)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.explore_sort_name_asc)) },
                                onClick = {
                                    showSortMenu = false
                                    onSortOrderChange(ScanResultSortOrder.NAME_ASC)
                                },
                            )
                        }
                    }
                }
            }

            if (!state.isMultiSelectMode) {
                TwoStepFlowStrip(activeStep = 2)
            }

            // Search Bar Real-Time
            OutlinedTextField(
                value = state.filterSort.searchQuery,
                onValueChange = onSearchQueryChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("explore_search_input"),
                placeholder = {
                    Text(
                        text = stringResource(R.string.explore_search_hint),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                    )
                },
                trailingIcon = {
                    if (state.filterSort.searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onSearchQueryChange("") },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = stringResource(R.string.explore_reset_filter),
                            )
                        }
                    }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
            )

            // Adjustable Large & Old Thresholds
            if (state.result.toolCategory == ExploreToolCategory.LARGE_OLD_FILES ||
                state.result.toolCategory == ExploreToolCategory.ALL
            ) {
                LargeOldThresholdBar(
                    config = state.largeOldConfig,
                    onConfigChange = onLargeOldConfigChange,
                )
            }

            // Screenshot Age Filter Bar
            if (state.result.toolCategory == ExploreToolCategory.SCREENSHOT_MANAGER) {
                ScreenshotAgeFilterBar(
                    selectedAgeFilter = state.filterSort.screenshotAgeFilter,
                    onSelectAgeFilter = onScreenshotAgeFilterChange,
                )
            }

            // Filter Chips (Zona + Jenis)
            FilterChipsRow(
                result = state.result,
                filterSort = state.filterSort,
                onZoneFilterChange = onZoneFilterChange,
                onTypeFilterChange = onTypeFilterChange,
            )
        }

        // Scrollable Results List with Pull-to-Refresh
        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = onPullToRefresh,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter,
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = contentMaxWidth)
                        .testTag("explore_results_list"),
                    contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    state.result.oemNotice?.let { oemNotice ->
                        item(key = "apk_oem_notice") {
                            OemPackageRestrictionNoticeCard(noticeMessage = oemNotice)
                        }
                    }

                    if (state.result.toolCategory == ExploreToolCategory.CORPSE_FINDER) {
                        item(key = "corpse_shizuku_status") {
                            CorpseShizukuStatusCard(
                                shizukuActive = state.result.shizukuActive,
                                onConnectShizuku = onConnectShizuku,
                            )
                        }
                    }
                    if (state.result.items.isEmpty()) {
                        item(key = "empty_scan_results") {
                            ExploreResultsEmptyCard(
                                title = stringResource(R.string.explore_empty_results_title),
                                description = stringResource(R.string.explore_empty_results_desc),
                                showResetButton = false,
                                onReset = onResetFilters,
                            )
                        }
                    } else if (filteredItems.isEmpty()) {
                        item(key = "empty_filter_results") {
                            ExploreResultsEmptyCard(
                                title = stringResource(R.string.explore_empty_filter_title),
                                description = stringResource(R.string.explore_empty_filter_desc),
                                showResetButton = true,
                                onReset = onResetFilters,
                            )
                        }
                    } else {
                        if (state.result.items.isNotEmpty()) {
                            item(key = "quick_select_actions") {
                                FlexBox(
                                    modifier = Modifier.fillMaxWidth(),
                                    config = {
                                        wrap(FlexWrap.Wrap)
                                        gap(8.dp)
                                    },
                                ) {
                                    OutlinedButton(
                                        onClick = onSelectSafeZoneOnly,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("explore_select_safe_only_button"),
                                    ) {
                                        Text(text = stringResource(R.string.explore_select_safe_only))
                                    }
                                    OutlinedButton(
                                        onClick = onClearAllSelection,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("explore_clear_selection_button"),
                                    ) {
                                        Text(text = stringResource(R.string.explore_select_clear))
                                    }
                                }
                            }
                        }

                        if (safeFiltered.isNotEmpty()) {
                            item(key = "header_safe_zone") {
                                ZoneSectionHeaderCard(
                                    zone = ScanZone.SAFE,
                                    itemCount = safeFiltered.size,
                                    totalDiskBytes = safeFiltered.sumOf { it.diskBytes },
                                )
                            }
                            val safeRows = safeFiltered.chunked(itemColumns)
                            items(
                                items = safeRows,
                                key = { row -> "safe_${row.joinToString("_") { it.id }}" },
                            ) { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    for (item in rowItems) {
                                        renderFindingItem(item, Modifier.weight(1f))
                                    }
                                    repeat(itemColumns - rowItems.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }

                        if (reviewFiltered.isNotEmpty()) {
                            item(key = "header_review_zone") {
                                ZoneSectionHeaderCard(
                                    zone = ScanZone.REVIEW,
                                    itemCount = reviewFiltered.size,
                                    totalDiskBytes = reviewFiltered.sumOf { it.diskBytes },
                                )
                            }
                            if (state.result.toolCategory == ExploreToolCategory.SCREENSHOT_MANAGER) {
                                val gridRows = reviewFiltered.chunked(screenshotColumns)
                                items(
                                    items = gridRows,
                                    key = { row -> "ss_row_${row.joinToString("_") { it.id }}" },
                                ) { rowItems ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        for (item in rowItems) {
                                            ScreenshotGridCard(
                                                item = item,
                                                isSelected = item.id in state.selectedIds,
                                                onToggleSelect = { onToggleItemSelection(item.id) },
                                                onTapBody = {
                                                    if (state.isMultiSelectMode) {
                                                        onToggleItemSelection(item.id)
                                                    } else {
                                                        previewItem = item
                                                    }
                                                },
                                                onLongPress = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    onLongPressItem(item.id)
                                                },
                                                onOpenPreview = { previewItem = item },
                                                onProtectFolder = { onProtectFolderToWhitelist(item) },
                                                onSelectFolder = { onSelectAllInFolder(item.parentFolderPath) },
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                        repeat(screenshotColumns - rowItems.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            } else {
                                val reviewRows = reviewFiltered.chunked(itemColumns)
                                items(
                                    items = reviewRows,
                                    key = { row -> "review_${row.joinToString("_") { it.id }}" },
                                ) { rowItems ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        for (item in rowItems) {
                                            renderFindingItem(item, Modifier.weight(1f))
                                        }
                                        repeat(itemColumns - rowItems.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item(key = "results_bottom_spacer") {
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }
            }
        }

        // Thumb-friendly Bottom Action Bar
        if (state.result.items.isNotEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 4.dp,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("explore_bottom_action_bar"),
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = contentMaxWidth)
                            .padding(horizontal = horizontalPadding, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.explore_bottom_selected_count,
                                    selectedItems.size,
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = LocaleFormatters.formatFileSizeDisplay(context, selectedDiskBytes),
                                style = MassVoidTextStyles.CapacityMetric,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }

                        Button(
                            onClick = onRequestCleanupConfirmation,
                            enabled = selectedItems.isNotEmpty() && !isCleanupExecuting,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("explore_bottom_review_button"),
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.explore_bottom_cta,
                                    LocaleFormatters.formatShortFileSizeDisplay(context, selectedDiskBytes),
                                ),
                            )
                        }
                    }
                }
            }
        }
        }
    }

    previewItem?.let { item ->
        SafeMediaPreviewBottomSheet(
            item = item,
            isSelected = item.id in state.selectedIds,
            onToggleSelect = { onToggleItemSelection(it.id) },
            onProtectFolder = onProtectFolderToWhitelist,
            onDismiss = { previewItem = null },
        )
    }

    pendingCleanupSummary?.let { summary ->
        CleanupConfirmDialog(
            summary = summary,
            retentionDays = trashRetentionDays,
            onConfirm = onConfirmCleanup,
            onDismiss = onDismissCleanupConfirmation,
        )
    }
}

@Composable
private fun LargeOldThresholdBar(
    config: LargeOldFilterConfig,
    onConfigChange: (LargeOldFilterConfig) -> Unit,
) {
    val sizeOptionsMb = listOf(25, 50, 100)
    val ageOptionsDays = listOf(90, 180, 365)

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.explore_large_threshold_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlexBox(
                modifier = Modifier.fillMaxWidth(),
                config = {
                    wrap(FlexWrap.Wrap)
                    gap(8.dp)
                },
            ) {
                for (mb in sizeOptionsMb) {
                    val bytes = mb.toLong() * 1_000_000L
                    FilterChip(
                        selected = config.minLargeSizeBytes == bytes,
                        onClick = { onConfigChange(config.copy(minLargeSizeBytes = bytes)) },
                        label = { Text(stringResource(R.string.explore_threshold_mb, mb)) },
                    )
                }
            }
            Text(
                text = stringResource(R.string.explore_old_threshold_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlexBox(
                modifier = Modifier.fillMaxWidth(),
                config = {
                    wrap(FlexWrap.Wrap)
                    gap(8.dp)
                },
            ) {
                for (days in ageOptionsDays) {
                    FilterChip(
                        selected = config.minOldAgeDays == days,
                        onClick = { onConfigChange(config.copy(minOldAgeDays = days)) },
                        label = { Text(stringResource(R.string.explore_threshold_days, days)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterChipsRow(
    result: ExploreScanResult,
    filterSort: ScanFilterSortState,
    onZoneFilterChange: (ZoneFilter) -> Unit,
    onTypeFilterChange: (FindingTypeFilter) -> Unit,
) {
    val availableTypes = remember(result.items) {
        buildList<Pair<FindingTypeFilter, Int>> {
            add(FindingTypeFilter.ALL to R.string.explore_type_all)
            if (result.items.any { it.messengerApp?.id == "wa_personal" }) {
                add(FindingTypeFilter.WA_PERSONAL to R.string.explore_type_wa_personal)
            }
            if (result.items.any { it.messengerApp?.id == "wa_business" }) {
                add(FindingTypeFilter.WA_BUSINESS to R.string.explore_type_wa_business)
            }
            if (result.items.any { it.messengerApp?.id == "telegram" }) {
                add(FindingTypeFilter.TELEGRAM to R.string.explore_type_telegram)
            }
            if (result.items.any { it.kind == JunkFindingKind.MESSENGER_VOICE_NOTE }) {
                add(FindingTypeFilter.VOICE_NOTES to R.string.explore_type_voice_notes)
            }
            if (result.items.any { it.kind == JunkFindingKind.MESSENGER_STICKER }) {
                add(FindingTypeFilter.STICKERS to R.string.explore_type_stickers)
            }
            if (result.items.any { it.kind == JunkFindingKind.MESSENGER_STATUS }) {
                add(FindingTypeFilter.STATUSES to R.string.explore_type_statuses)
            }
            if (result.items.any { it.kind == JunkFindingKind.MESSENGER_SENT_MEDIA }) {
                add(FindingTypeFilter.SENT_PROTECTED to R.string.explore_type_sent_folder)
            }
            if (result.items.any { it.kind == JunkFindingKind.MESSENGER_OLD_BACKUP }) {
                add(FindingTypeFilter.OLD_BACKUPS to R.string.explore_type_old_backups)
            }
            if (result.items.any { it.kind == JunkFindingKind.THUMBNAIL_CACHE }) {
                add(FindingTypeFilter.THUMBNAILS to R.string.explore_type_thumbnails)
            }
            if (result.items.any { it.kind == JunkFindingKind.TEMP_FILE }) {
                add(FindingTypeFilter.TEMP_FILES to R.string.explore_type_temp_files)
            }
            if (result.items.any { it.kind == JunkFindingKind.ZERO_BYTE_FILE }) {
                add(FindingTypeFilter.ZERO_BYTE to R.string.explore_type_zero_byte)
            }
            if (result.items.any { it.kind == JunkFindingKind.EMPTY_FOLDER }) {
                add(FindingTypeFilter.EMPTY_FOLDERS to R.string.explore_type_empty_folders)
            }
            if (result.items.any { it.kind == JunkFindingKind.ORPHAN_TRASHED }) {
                add(FindingTypeFilter.ORPHAN_TRASHED to R.string.explore_type_orphan_trashed)
            }
            if (result.items.any { it.kind == JunkFindingKind.NOMEDIA_MARKER }) {
                add(FindingTypeFilter.NOMEDIA to R.string.explore_type_nomedia)
            }
            if (result.items.any { it.kind == JunkFindingKind.LARGE_OR_OLD_FILE }) {
                add(FindingTypeFilter.LARGE_OLD to R.string.explore_type_large_old)
            }
            if (result.items.any { it.kind == JunkFindingKind.DUPLICATE_ORIGINAL }) {
                add(FindingTypeFilter.DUPLICATE_ORIGINAL to R.string.explore_duplicate_protected_badge)
            }
            if (result.items.any { it.kind == JunkFindingKind.DUPLICATE_COPY }) {
                add(FindingTypeFilter.DUPLICATE_COPIES to R.string.explore_type_duplicate_copy)
            }
            if (result.items.any { it.kind == JunkFindingKind.SIMILAR_PHOTO }) {
                add(FindingTypeFilter.SIMILAR_PHOTOS to R.string.explore_type_similar_photo)
            }
            if (result.items.any { it.kind == JunkFindingKind.BLURRY_PHOTO }) {
                add(FindingTypeFilter.BLURRY_PHOTOS to R.string.explore_type_blurry_photo)
            }
            if (result.items.any { it.kind == JunkFindingKind.APK_INSTALLED_OBSOLETE }) {
                add(FindingTypeFilter.APK_OBSOLETE to R.string.explore_type_apk_obsolete)
            }
            if (result.items.any { it.kind == JunkFindingKind.APK_REVIEW }) {
                add(FindingTypeFilter.APK_REVIEW to R.string.explore_type_apk_review)
            }
            if (result.items.any { it.kind == JunkFindingKind.CORPSE_FOLDER }) {
                add(FindingTypeFilter.CORPSE_FOLDERS to R.string.explore_type_corpse_folder)
            }
        }
    }

    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "zone_all") {
            FilterChip(
                selected = filterSort.zoneFilter == ZoneFilter.ALL,
                onClick = { onZoneFilterChange(ZoneFilter.ALL) },
                label = { Text(stringResource(R.string.explore_filter_all)) },
                modifier = Modifier.testTag("filter_zone_all"),
            )
        }
        item(key = "zone_safe") {
            FilterChip(
                selected = filterSort.zoneFilter == ZoneFilter.SAFE,
                onClick = { onZoneFilterChange(ZoneFilter.SAFE) },
                label = {
                    Text(
                        stringResource(
                            R.string.explore_filter_count_format,
                            stringResource(R.string.explore_filter_safe),
                            result.safeItemsCount,
                        ),
                    )
                },
                modifier = Modifier.testTag("filter_zone_safe"),
            )
        }
        item(key = "zone_review") {
            FilterChip(
                selected = filterSort.zoneFilter == ZoneFilter.REVIEW,
                onClick = { onZoneFilterChange(ZoneFilter.REVIEW) },
                label = {
                    Text(
                        stringResource(
                            R.string.explore_filter_count_format,
                            stringResource(R.string.explore_filter_review),
                            result.reviewItemsCount,
                        ),
                    )
                },
                modifier = Modifier.testTag("filter_zone_review"),
            )
        }
        items(
            items = availableTypes.drop(1),
            key = { "type_${it.first.name}" },
        ) { (type, labelRes) ->
            FilterChip(
                selected = filterSort.typeFilter == type,
                onClick = {
                    val next = if (filterSort.typeFilter == type) FindingTypeFilter.ALL else type
                    onTypeFilterChange(next)
                },
                label = { Text(stringResource(labelRes)) },
            )
        }
    }
}

@Composable
private fun ZoneSectionHeaderCard(
    zone: ScanZone,
    itemCount: Int,
    totalDiskBytes: Long,
) {
    val context = LocalContext.current
    val isSafe = zone == ScanZone.SAFE

    Surface(
        color = if (isSafe) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.tertiaryContainer
        },
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .testTag(if (isSafe) "zone_header_safe" else "zone_header_review"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (isSafe) Icons.Outlined.Shield else Icons.Outlined.WarningAmber,
                contentDescription = null,
                tint = if (isSafe) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onTertiaryContainer
                },
                modifier = Modifier.size(22.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(
                        if (isSafe) R.string.explore_zone_safe_title else R.string.explore_zone_review_title,
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isSafe) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onTertiaryContainer
                    },
                )
                Text(
                    text = stringResource(
                        if (isSafe) R.string.explore_zone_safe_desc else R.string.explore_zone_review_desc,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isSafe) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onTertiaryContainer
                    },
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = stringResource(R.string.explore_zone_item_count, itemCount),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isSafe) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onTertiaryContainer
                    },
                )
                Text(
                    text = LocaleFormatters.formatShortFileSizeDisplay(context, totalDiskBytes),
                    style = MassVoidTextStyles.CapacityCaption,
                    color = if (isSafe) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onTertiaryContainer
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ScanFindingItemRow(
    item: ScanFindingItem,
    isSelected: Boolean,
    isMultiSelectMode: Boolean,
    onToggleSelect: () -> Unit,
    onTapBody: () -> Unit,
    onLongPress: () -> Unit,
    onOpenPreview: () -> Unit,
    onProtectFolder: () -> Unit,
    onSelectFolder: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var menuExpanded by remember { mutableStateOf(false) }

    val borderStroke = when {
        item.isProtectedOriginal ->
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.secondary)
        isSelected && item.zone == ScanZone.SAFE ->
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.secondary)
        isSelected ->
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        else ->
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }

    Surface(
        color = when {
            item.isProtectedOriginal -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)
            isSelected -> MaterialTheme.colorScheme.surfaceContainerHigh
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        shape = MaterialTheme.shapes.medium,
        border = borderStroke,
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .combinedClickable(
                onClick = onTapBody,
                onLongClick = if (item.isProtectedOriginal) null else onLongPress,
                onLongClickLabel = stringResource(R.string.explore_multiselect_longclick_label),
            )
            .testTag("scan_finding_item_${item.id.hashCode()}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (item.isProtectedOriginal) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("finding_locked_original_${item.id.hashCode()}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = stringResource(R.string.explore_duplicate_protected_badge),
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            } else {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onToggleSelect() },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("finding_checkbox_${item.id.hashCode()}"),
                )
            }

            // Thumbnail or Kind Icon
            if (item.previewType == PreviewMediaType.IMAGE) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(File(item.canonicalPath))
                        .build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(MaterialTheme.shapes.small),
                )
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.size(42.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = iconForFinding(item),
                            contentDescription = null,
                            tint = when {
                                item.isProtectedOriginal -> MaterialTheme.colorScheme.secondary
                                item.zone == ScanZone.REVIEW -> MaterialTheme.colorScheme.tertiary
                                else -> MaterialTheme.colorScheme.primary
                            },
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                FlexBox(
                    modifier = Modifier.fillMaxWidth(),
                    config = {
                        wrap(FlexWrap.Wrap)
                        columnGap(6.dp)
                        rowGap(2.dp)
                    },
                ) {
                    if (item.isProtectedOriginal) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = MaterialTheme.shapes.extraSmall,
                        ) {
                            Text(
                                text = stringResource(R.string.explore_duplicate_protected_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    } else {
                        Text(
                            text = kindLabel(item),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (item.zone == ScanZone.REVIEW) {
                                MaterialTheme.colorScheme.tertiary
                            } else {
                                MaterialTheme.colorScheme.secondary
                            },
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    item.groupBadgeLabel?.takeIf { !item.isProtectedOriginal }?.let { badge ->
                        Text(
                            text = "• $badge",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    item.messengerApp?.let { app ->
                        Text(
                            text = "• ${app.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Text(
                    text = item.secondaryDetail ?: WhitelistMatcher.formatConcisePath(item.parentFolderPath),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.zone == ScanZone.REVIEW && !item.warningReason.isNullOrBlank()) {
                    Text(
                        text = item.warningReason,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (item.isProtectedOriginal) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.tertiary
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = LocaleFormatters.formatFileSizeDisplay(context, item.diskBytes),
                    style = MassVoidTextStyles.CapacityCaption,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (isMultiSelectMode) {
                    Text(
                        text = stringResource(
                            if (isSelected) {
                                R.string.explore_multiselect_state_selected
                            } else {
                                R.string.explore_multiselect_state_tap
                            },
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("finding_menu_button_${item.id.hashCode()}"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MoreVert,
                        contentDescription = stringResource(R.string.explore_item_menu_desc, item.name),
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.explore_menu_preview)) },
                        onClick = {
                            menuExpanded = false
                            onOpenPreview()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.explore_menu_whitelist_folder)) },
                        onClick = {
                            menuExpanded = false
                            onProtectFolder()
                        },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.explore_menu_select_folder)) },
                        onClick = {
                            menuExpanded = false
                            onSelectFolder()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ExploreResultsEmptyCard(
    title: String,
    description: String,
    showResetButton: Boolean,
    onReset: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
            .semantics(mergeDescendants = true) {},
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.CleaningServices,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (showResetButton) {
                OutlinedButton(
                    onClick = onReset,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(text = stringResource(R.string.explore_reset_filter))
                }
            }
        }
    }
}

private fun iconForFinding(item: ScanFindingItem) = when (item.kind) {
    JunkFindingKind.THUMBNAIL_CACHE -> Icons.Outlined.Image
    JunkFindingKind.EMPTY_FOLDER -> Icons.Outlined.FolderOff
    JunkFindingKind.NOMEDIA_MARKER -> Icons.Outlined.VisibilityOff
    JunkFindingKind.MESSENGER_VOICE_NOTE -> Icons.Outlined.AudioFile
    JunkFindingKind.MESSENGER_SENT_MEDIA -> Icons.Outlined.WarningAmber
    JunkFindingKind.DUPLICATE_ORIGINAL -> Icons.Outlined.Shield
    JunkFindingKind.DUPLICATE_COPY -> Icons.Outlined.ContentCopy
    JunkFindingKind.SIMILAR_PHOTO -> Icons.Outlined.PhotoLibrary
    JunkFindingKind.BLURRY_PHOTO -> Icons.Outlined.BlurOn
    JunkFindingKind.APK_INSTALLED_OBSOLETE,
    JunkFindingKind.APK_REVIEW -> Icons.Outlined.Android
    JunkFindingKind.SCREENSHOT_IMAGE -> Icons.Outlined.Screenshot
    JunkFindingKind.CORPSE_FOLDER -> Icons.Outlined.FolderDelete
    else -> if (item.isDirectory) Icons.Outlined.Folder else Icons.Outlined.Description
}

@Composable
private fun kindLabel(item: ScanFindingItem): String = stringResource(
    when (item.kind) {
        JunkFindingKind.THUMBNAIL_CACHE -> R.string.explore_type_thumbnail_label
        JunkFindingKind.TEMP_FILE -> R.string.explore_type_temp_files
        JunkFindingKind.ZERO_BYTE_FILE -> R.string.explore_type_zero_byte_file
        JunkFindingKind.EMPTY_FOLDER -> R.string.explore_type_empty_folders
        JunkFindingKind.ORPHAN_TRASHED -> R.string.explore_type_orphan_trashed_label
        JunkFindingKind.NOMEDIA_MARKER -> R.string.explore_tool_nomedia_title
        JunkFindingKind.LARGE_OR_OLD_FILE -> R.string.explore_type_large_old
        JunkFindingKind.MESSENGER_VOICE_NOTE -> R.string.explore_type_voice_notes
        JunkFindingKind.MESSENGER_STICKER -> R.string.explore_type_stickers
        JunkFindingKind.MESSENGER_STATUS -> R.string.explore_type_status_label
        JunkFindingKind.MESSENGER_OLD_BACKUP -> R.string.explore_type_old_backups
        JunkFindingKind.MESSENGER_MEDIA -> R.string.explore_type_messenger_media
        JunkFindingKind.MESSENGER_SENT_MEDIA -> R.string.explore_type_sent_review
        JunkFindingKind.DUPLICATE_ORIGINAL -> R.string.explore_duplicate_protected_badge
        JunkFindingKind.DUPLICATE_COPY -> R.string.explore_type_duplicate_copy
        JunkFindingKind.SIMILAR_PHOTO -> R.string.explore_type_similar_photo_burst
        JunkFindingKind.BLURRY_PHOTO -> R.string.explore_type_blurry_photo
        JunkFindingKind.APK_INSTALLED_OBSOLETE -> R.string.explore_type_apk_obsolete_label
        JunkFindingKind.APK_REVIEW -> R.string.explore_type_apk_review_label
        JunkFindingKind.SCREENSHOT_IMAGE -> R.string.swiper_filter_screenshots
        JunkFindingKind.CORPSE_FOLDER -> R.string.explore_type_corpse_folder
        JunkFindingKind.SWIPE_DECLUTTER_MEDIA -> R.string.explore_tool_swiper_title
    },
)

@StringRes
fun toolTitleResForCategory(category: ExploreToolCategory): Int = when (category) {
    ExploreToolCategory.SAFE_JUNK -> R.string.explore_tool_safe_junk_title
    ExploreToolCategory.MESSENGER_CLEANER -> R.string.explore_tool_messenger_title
    ExploreToolCategory.LARGE_OLD_FILES -> R.string.explore_tool_large_old_title
    ExploreToolCategory.NOMEDIA_AUDITOR -> R.string.explore_tool_nomedia_title
    ExploreToolCategory.DUPLICATE_FILES -> R.string.explore_tool_duplicate_title
    ExploreToolCategory.SIMILAR_BLURRY_PHOTOS -> R.string.explore_tool_similar_title
    ExploreToolCategory.SMART_APK_MANAGER -> R.string.explore_tool_apk_title
    ExploreToolCategory.SCREENSHOT_MANAGER -> R.string.explore_tool_screenshot_title
    ExploreToolCategory.CORPSE_FINDER -> R.string.explore_tool_corpse_title
    ExploreToolCategory.SWIPE_DECLUTTER -> R.string.explore_tool_swiper_title
    ExploreToolCategory.MEDIA_SQUEEZER -> R.string.explore_tool_squeezer_title
    ExploreToolCategory.APP_CONTROL -> R.string.explore_tool_appcontrol_title
    ExploreToolCategory.APP_CACHE_CLEANER -> R.string.explore_tool_cache_cleaner_title
    ExploreToolCategory.ALL -> R.string.explore_cat_all
}
