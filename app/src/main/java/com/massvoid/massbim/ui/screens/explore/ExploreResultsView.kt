package com.massvoid.massbim.ui.screens.explore

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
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
import androidx.compose.material.icons.outlined.Sort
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
import coil3.request.crossfade
import com.massvoid.massbim.R
import com.massvoid.massbim.core.util.LocaleFormatters
import com.massvoid.massbim.domain.WhitelistMatcher
import com.massvoid.massbim.domain.scanner.ExploreScanResult
import com.massvoid.massbim.domain.scanner.ExploreToolCategory
import com.massvoid.massbim.domain.scanner.FindingTypeFilter
import com.massvoid.massbim.domain.scanner.JunkFindingKind
import com.massvoid.massbim.domain.scanner.LargeOldFilterConfig
import com.massvoid.massbim.domain.scanner.PreviewMediaType
import com.massvoid.massbim.domain.scanner.ScanFilterSortState
import com.massvoid.massbim.domain.scanner.ScanFindingItem
import com.massvoid.massbim.domain.scanner.ScanResultFilterSort
import com.massvoid.massbim.domain.scanner.ScanResultSortOrder
import com.massvoid.massbim.domain.scanner.ScanZone
import com.massvoid.massbim.domain.scanner.ScreenshotAgeFilter
import com.massvoid.massbim.domain.scanner.ZoneFilter
import com.massvoid.massbim.ui.components.SafeMediaPreviewBottomSheet
import com.massvoid.massbim.ui.theme.LocalReduceMotion
import com.massvoid.massbim.ui.theme.MassVoidTextStyles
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
    var showAuditConfirmDialog by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }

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

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Header Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 920.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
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
                            toolTitleForCategory(state.result.toolCategory)
                        },
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${state.result.volumeLabel} • ${state.result.items.size} temuan",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (state.isMultiSelectMode) {
                    TextButton(
                        onClick = onExitMultiSelect,
                        modifier = Modifier
                            .height(48.dp)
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
                                imageVector = Icons.Outlined.Sort,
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
                        maxLines = 1,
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
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter,
            ) {
                val screenshotColumns = when {
                    maxWidth >= 840.dp -> 4
                    maxWidth >= 600.dp -> 3
                    else -> 2
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 920.dp)
                        .testTag("explore_results_list"),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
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
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = onSelectSafeZoneOnly,
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("explore_select_safe_only_button"),
                                    ) {
                                        Text(text = stringResource(R.string.explore_select_safe_only))
                                    }
                                    OutlinedButton(
                                        onClick = onClearAllSelection,
                                        modifier = Modifier
                                            .height(48.dp)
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
                            items(
                                items = safeFiltered,
                                key = { "safe_${it.id}" },
                            ) { item ->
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
                                )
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
                                items(
                                    items = reviewFiltered,
                                    key = { "review_${it.id}" },
                                ) { item ->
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
                                    )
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
                            .widthIn(max = 920.dp)
                            .padding(horizontal = 20.dp, vertical = 12.dp),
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
                            onClick = { showAuditConfirmDialog = true },
                            enabled = selectedItems.isNotEmpty(),
                            modifier = Modifier
                                .height(48.dp)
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

    previewItem?.let { item ->
        SafeMediaPreviewBottomSheet(
            item = item,
            isSelected = item.id in state.selectedIds,
            onToggleSelect = { onToggleItemSelection(it.id) },
            onProtectFolder = onProtectFolderToWhitelist,
            onDismiss = { previewItem = null },
        )
    }

    if (showAuditConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showAuditConfirmDialog = false },
            title = { Text(text = stringResource(R.string.explore_audit_dialog_title)) },
            text = {
                Text(
                    text = stringResource(
                        R.string.explore_audit_dialog_body,
                        selectedItems.size,
                        LocaleFormatters.formatFileSizeDisplay(context, selectedDiskBytes),
                        selectedSafeCount,
                        selectedReviewCount,
                    ),
                )
            },
            confirmButton = {
                Button(
                    onClick = { showAuditConfirmDialog = false },
                    modifier = Modifier.height(48.dp),
                ) {
                    Text(text = stringResource(R.string.explore_audit_dialog_close))
                }
            },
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
        buildList {
            add(FindingTypeFilter.ALL to "Semua Tipe")
            if (result.items.any { it.messengerApp?.id == "wa_personal" }) {
                add(FindingTypeFilter.WA_PERSONAL to "WA Pribadi")
            }
            if (result.items.any { it.messengerApp?.id == "wa_business" }) {
                add(FindingTypeFilter.WA_BUSINESS to "WA Business")
            }
            if (result.items.any { it.messengerApp?.id == "telegram" }) {
                add(FindingTypeFilter.TELEGRAM to "Telegram")
            }
            if (result.items.any { it.kind == JunkFindingKind.MESSENGER_VOICE_NOTE }) {
                add(FindingTypeFilter.VOICE_NOTES to "Voice Notes")
            }
            if (result.items.any { it.kind == JunkFindingKind.MESSENGER_STICKER }) {
                add(FindingTypeFilter.STICKERS to "Stickers")
            }
            if (result.items.any { it.kind == JunkFindingKind.MESSENGER_STATUS }) {
                add(FindingTypeFilter.STATUSES to ".Statuses")
            }
            if (result.items.any { it.kind == JunkFindingKind.MESSENGER_SENT_MEDIA }) {
                add(FindingTypeFilter.SENT_PROTECTED to "Folder Sent/")
            }
            if (result.items.any { it.kind == JunkFindingKind.MESSENGER_OLD_BACKUP }) {
                add(FindingTypeFilter.OLD_BACKUPS to "Backup Lama")
            }
            if (result.items.any { it.kind == JunkFindingKind.THUMBNAIL_CACHE }) {
                add(FindingTypeFilter.THUMBNAILS to ".thumbnails")
            }
            if (result.items.any { it.kind == JunkFindingKind.TEMP_FILE }) {
                add(FindingTypeFilter.TEMP_FILES to "File Temp")
            }
            if (result.items.any { it.kind == JunkFindingKind.ZERO_BYTE_FILE }) {
                add(FindingTypeFilter.ZERO_BYTE to "0 Byte")
            }
            if (result.items.any { it.kind == JunkFindingKind.EMPTY_FOLDER }) {
                add(FindingTypeFilter.EMPTY_FOLDERS to "Folder Kosong")
            }
            if (result.items.any { it.kind == JunkFindingKind.ORPHAN_TRASHED }) {
                add(FindingTypeFilter.ORPHAN_TRASHED to ".trashed-*")
            }
            if (result.items.any { it.kind == JunkFindingKind.NOMEDIA_MARKER }) {
                add(FindingTypeFilter.NOMEDIA to ".nomedia")
            }
            if (result.items.any { it.kind == JunkFindingKind.LARGE_OR_OLD_FILE }) {
                add(FindingTypeFilter.LARGE_OLD to "Besar/Lama")
            }
            if (result.items.any { it.kind == JunkFindingKind.DUPLICATE_ORIGINAL }) {
                add(FindingTypeFilter.DUPLICATE_ORIGINAL to "Asli (Dilindungi)")
            }
            if (result.items.any { it.kind == JunkFindingKind.DUPLICATE_COPY }) {
                add(FindingTypeFilter.DUPLICATE_COPIES to "Salinan Duplikat")
            }
            if (result.items.any { it.kind == JunkFindingKind.SIMILAR_PHOTO }) {
                add(FindingTypeFilter.SIMILAR_PHOTOS to "Foto Mirip")
            }
            if (result.items.any { it.kind == JunkFindingKind.BLURRY_PHOTO }) {
                add(FindingTypeFilter.BLURRY_PHOTOS to "Foto Buram")
            }
            if (result.items.any { it.kind == JunkFindingKind.APK_INSTALLED_OBSOLETE }) {
                add(FindingTypeFilter.APK_OBSOLETE to "APK Terpasang")
            }
            if (result.items.any { it.kind == JunkFindingKind.APK_REVIEW }) {
                add(FindingTypeFilter.APK_REVIEW to "APK Tinjau")
            }
            if (result.items.any { it.kind == JunkFindingKind.CORPSE_FOLDER }) {
                add(FindingTypeFilter.CORPSE_FOLDERS to "Sisa Aplikasi")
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
                label = { Text("${stringResource(R.string.explore_filter_safe)} (${result.safeItemsCount})") },
                modifier = Modifier.testTag("filter_zone_safe"),
            )
        }
        item(key = "zone_review") {
            FilterChip(
                selected = filterSort.zoneFilter == ZoneFilter.REVIEW,
                onClick = { onZoneFilterChange(ZoneFilter.REVIEW) },
                label = { Text("${stringResource(R.string.explore_filter_review)} (${result.reviewItemsCount})") },
                modifier = Modifier.testTag("filter_zone_review"),
            )
        }
        items(
            items = availableTypes.drop(1),
            key = { "type_${it.first.name}" },
        ) { (type, label) ->
            FilterChip(
                selected = filterSort.typeFilter == type,
                onClick = {
                    val next = if (filterSort.typeFilter == type) FindingTypeFilter.ALL else type
                    onTypeFilterChange(next)
                },
                label = { Text(label) },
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
                    text = "$itemCount item",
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
) {
    val context = LocalContext.current
    val reduceMotion = LocalReduceMotion.current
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
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .combinedClickable(
                onClick = onTapBody,
                onLongClick = if (item.isProtectedOriginal) null else onLongPress,
                onLongClickLabel = "Pilih beberapa item",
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
                        .crossfade(!reduceMotion)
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
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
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
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    item.groupBadgeLabel?.takeIf { !item.isProtectedOriginal }?.let { badge ->
                        Text(
                            text = "• $badge",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    item.messengerApp?.let { app ->
                        Text(
                            text = "• ${app.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
                Text(
                    text = item.secondaryDetail ?: WhitelistMatcher.formatConcisePath(item.parentFolderPath),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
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
                        text = if (isSelected) "Dipilih" else "Ketuk",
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
                    modifier = Modifier.height(48.dp),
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

private fun kindLabel(item: ScanFindingItem): String = when (item.kind) {
    JunkFindingKind.THUMBNAIL_CACHE -> "Thumbnail (.thumbnails)"
    JunkFindingKind.TEMP_FILE -> "File Sementara"
    JunkFindingKind.ZERO_BYTE_FILE -> "File 0 Byte"
    JunkFindingKind.EMPTY_FOLDER -> "Folder Kosong"
    JunkFindingKind.ORPHAN_TRASHED -> "Residu .trashed-*"
    JunkFindingKind.NOMEDIA_MARKER -> "Auditor .nomedia"
    JunkFindingKind.LARGE_OR_OLD_FILE -> "Besar / Lama"
    JunkFindingKind.MESSENGER_VOICE_NOTE -> "Voice Notes"
    JunkFindingKind.MESSENGER_STICKER -> "Stickers"
    JunkFindingKind.MESSENGER_STATUS -> "Status (.Statuses)"
    JunkFindingKind.MESSENGER_OLD_BACKUP -> "Backup Lama"
    JunkFindingKind.MESSENGER_MEDIA -> "Media & Dokumen"
    JunkFindingKind.MESSENGER_SENT_MEDIA -> "Folder Sent/ (Tinjau)"
    JunkFindingKind.DUPLICATE_ORIGINAL -> "Asli (Dilindungi)"
    JunkFindingKind.DUPLICATE_COPY -> "Salinan Duplikat"
    JunkFindingKind.SIMILAR_PHOTO -> "Foto Mirip / Burst"
    JunkFindingKind.BLURRY_PHOTO -> "Foto Buram"
    JunkFindingKind.APK_INSTALLED_OBSOLETE -> "APK Sudah Terpasang"
    JunkFindingKind.APK_REVIEW -> "APK Tinjau Dulu"
    JunkFindingKind.SCREENSHOT_IMAGE -> "Screenshot"
    JunkFindingKind.CORPSE_FOLDER -> "Sisa Aplikasi"
}

fun toolTitleForCategory(category: ExploreToolCategory): String = when (category) {
    ExploreToolCategory.SAFE_JUNK -> "Sampah Aman & Temp"
    ExploreToolCategory.MESSENGER_CLEANER -> "Messenger Cleaner"
    ExploreToolCategory.LARGE_OLD_FILES -> "File Besar & Lama"
    ExploreToolCategory.NOMEDIA_AUDITOR -> "Auditor .nomedia"
    ExploreToolCategory.DUPLICATE_FILES -> "File Duplikat"
    ExploreToolCategory.SIMILAR_BLURRY_PHOTOS -> "Foto Mirip & Buram"
    ExploreToolCategory.SMART_APK_MANAGER -> "Smart APK Manager"
    ExploreToolCategory.SCREENSHOT_MANAGER -> "Screenshot Manager"
    ExploreToolCategory.CORPSE_FINDER -> "CorpseFinder"
    ExploreToolCategory.ALL -> "Sampah & Messenger"
}
