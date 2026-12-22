package com.massbim.massvoid.ui.screens.explore

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.massbim.massvoid.R
import com.massbim.massvoid.core.util.LocaleFormatters
import com.massbim.massvoid.domain.cachecleaner.AppCacheRecord
import com.massbim.massvoid.domain.cachecleaner.CacheCleanerMode
import com.massbim.massvoid.domain.cachecleaner.CacheCleanerSortOrder
import com.massbim.massvoid.domain.cachecleaner.CacheCleanerUiSession
import com.massbim.massvoid.domain.cachecleaner.CacheStatsReader
import com.massbim.massvoid.ui.theme.MassVoidTextStyles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun CacheCleanerScreen(
    session: CacheCleanerUiSession,
    actions: V08CacheCleanerActions,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler { onNavigateBack() }

    LifecycleResumeEffect(Unit) {
        actions.onRefresh()
        onPauseOrDispose { }
    }

    val context = LocalContext.current
    var showSortMenu by remember { mutableStateOf(false) }

    val filteredApps = remember(
        session.snapshot,
        session.sortOrder,
        session.includeSystemApps,
        session.onlyClearableCache,
        session.searchQuery,
    ) {
        CacheStatsReader.filterAndSort(session)
    }

    val selectedApps = remember(session.snapshot.apps, session.selectedPackages) {
        session.snapshot.apps.filter { it.packageName in session.selectedPackages }
    }
    val selectedCacheTotalBytes = remember(selectedApps) {
        selectedApps.sumOf { it.cacheBytes }
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
    ) {
        val isWideLayout = maxWidth >= 600.dp
        val itemColumns = if (maxWidth >= 840.dp) 2 else 1
        val contentMaxWidth = if (isWideLayout) 1040.dp else 720.dp
        val horizontalPadding = if (isWideLayout) 24.dp else 16.dp

        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
        // Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = contentMaxWidth)
                .padding(horizontal = horizontalPadding, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IconButton(
                onClick = onNavigateBack,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("cache_cleaner_back_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = stringResource(R.string.explore_results_back_desc),
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.cache_cleaner_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(
                        R.string.cache_cleaner_subtitle_count,
                        filteredApps.size,
                        LocaleFormatters.formatFileSizeDisplay(
                            context,
                            session.snapshot.totalReclaimableCacheBytes,
                        ),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Box {
                IconButton(
                    onClick = { showSortMenu = true },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("cache_cleaner_sort_button"),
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
                        text = { Text(stringResource(R.string.cache_cleaner_sort_largest)) },
                        onClick = {
                            showSortMenu = false
                            actions.onSortChange(CacheCleanerSortOrder.LARGEST_CACHE)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.cache_cleaner_sort_name)) },
                        onClick = {
                            showSortMenu = false
                            actions.onSortChange(CacheCleanerSortOrder.NAME_ASC)
                        },
                    )
                }
            }

            IconButton(
                onClick = actions.onRefresh,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("cache_cleaner_refresh_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = stringResource(R.string.cache_cleaner_refresh_desc),
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = contentMaxWidth),
            contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!session.snapshot.hasUsageAccess) {
                item(key = "usage_access_banner") {
                    CacheUsageAccessBannerCard(onGrantClick = actions.onRequestUsageAccess)
                }
            }

            if (session.snapshot.oemQueryRestricted) {
                item(key = "oem_query_notice") {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.appcontrol_oem_restricted_notice),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }

            if (session.batchState.isRunning) {
                item(key = "batch_running_banner") {
                    BatchRunningBannerCard(
                        batchState = session.batchState,
                        onStopBatch = actions.onStopBatch,
                    )
                }
            }

            session.guidedSession?.let { guided ->
                item(key = "guided_universal_card") {
                    GuidedUniversalSessionCard(
                        guided = guided,
                        oemGuide = session.snapshot.oemGuide,
                        onOpenCurrentAppInfo = actions.onGuidedOpenCurrentAppInfo,
                        onNextApp = actions.onGuidedNextApp,
                        onFinish = actions.onGuidedFinish,
                    )
                }
            }

            session.lastSummary?.takeIf { !session.batchState.isRunning }?.let { summary ->
                item(key = "summary_banner") {
                    CacheCleanSummaryBannerCard(summary = summary)
                }
            }

            item(key = "mode_selector") {
                FlexBox(
                    modifier = Modifier.fillMaxWidth(),
                    config = {
                        wrap(FlexWrap.Wrap)
                        columnGap(8.dp)
                        rowGap(8.dp)
                    },
                ) {
                    FilterChip(
                        selected = session.selectedMode == CacheCleanerMode.UNIVERSAL_GUIDED,
                        onClick = { actions.onSelectMode(CacheCleanerMode.UNIVERSAL_GUIDED) },
                        label = { Text(stringResource(R.string.cache_cleaner_mode_universal)) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("cache_mode_universal"),
                    )
                    FilterChip(
                        selected = session.selectedMode == CacheCleanerMode.ACCESSIBILITY_BATCH,
                        onClick = { actions.onSelectMode(CacheCleanerMode.ACCESSIBILITY_BATCH) },
                        label = { Text(stringResource(R.string.cache_cleaner_mode_batch)) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("cache_mode_batch"),
                    )
                    FilterChip(
                        selected = session.selectedMode == CacheCleanerMode.SHIZUKU_BATCH,
                        onClick = { actions.onSelectMode(CacheCleanerMode.SHIZUKU_BATCH) },
                        label = { Text(stringResource(R.string.cache_cleaner_mode_shizuku)) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("cache_mode_shizuku"),
                    )
                }
            }

            item(key = "protection_and_oem_cards") {
                CacheProtectionAndOemCards(
                    selectedMode = session.selectedMode,
                    protection = session.snapshot.protectionState,
                    oemGuide = session.snapshot.oemGuide,
                    onOpenSelfAppDetails = actions.onOpenSelfAppDetails,
                    onOpenAccessibilitySettings = actions.onOpenAccessibilitySettings,
                    onConnectShizuku = actions.onConnectShizuku,
                )
            }

            item(key = "search_and_filters") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = session.searchQuery,
                        onValueChange = actions.onSearchQueryChange,
                        placeholder = { Text(stringResource(R.string.cache_cleaner_search_hint)) },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        trailingIcon = {
                            if (session.searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { actions.onSearchQueryChange("") },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = stringResource(R.string.explore_select_clear),
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("cache_cleaner_search_input"),
                    )

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FlexBox(
                            modifier = Modifier.fillMaxWidth(),
                            config = {
                                wrap(FlexWrap.Wrap)
                                columnGap(8.dp)
                                rowGap(8.dp)
                            },
                        ) {
                            FilterChip(
                                selected = session.onlyClearableCache,
                                onClick = { actions.onToggleOnlyClearable(!session.onlyClearableCache) },
                                label = { Text(stringResource(R.string.cache_cleaner_only_clearable_chip)) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                            OutlinedButton(
                                onClick = {
                                    if (selectedApps.isEmpty()) {
                                        actions.onSelectAllVisible(filteredApps)
                                    } else {
                                        actions.onClearSelection()
                                    }
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("cache_select_all_button"),
                            ) {
                                Text(
                                    text = if (selectedApps.isEmpty()) {
                                        stringResource(R.string.cache_cleaner_select_all)
                                    } else {
                                        stringResource(R.string.cache_cleaner_clear_selection)
                                    },
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(R.string.appcontrol_include_system_apps),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp),
                            )
                            Switch(
                                checked = session.includeSystemApps,
                                onCheckedChange = actions.onToggleSystemApps,
                                modifier = Modifier.testTag("cache_system_apps_switch"),
                            )
                        }
                    }
                }
            }

            if (filteredApps.isEmpty()) {
                item(key = "cache_empty") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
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
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CleaningServices,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(36.dp),
                            )
                            Text(
                                text = stringResource(R.string.cache_cleaner_empty_title),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = stringResource(R.string.cache_cleaner_empty_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                val appRows = filteredApps.chunked(itemColumns)
                items(
                    items = appRows,
                    key = { row -> row.joinToString("_") { it.packageName } },
                ) { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        for (app in rowItems) {
                            CacheCleanerAppRow(
                                app = app,
                                isSelected = app.packageName in session.selectedPackages,
                                enabled = !session.batchState.isRunning,
                                onToggleSelect = { actions.onTogglePackage(app.packageName) },
                                onOpenInfo = { actions.onOpenSingleAppInfo(app) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(itemColumns - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // Bottom Action Bar
        Surface(
            tonalElevation = 3.dp,
            modifier = Modifier.fillMaxWidth(),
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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.cache_cleaner_bottom_selected, selectedApps.size),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(
                            R.string.cache_cleaner_bottom_cache_size,
                            LocaleFormatters.formatFileSizeDisplay(context, selectedCacheTotalBytes),
                        ),
                        style = MassVoidTextStyles.CapacityCaption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                val ctaLabelRes = when (session.selectedMode) {
                    CacheCleanerMode.UNIVERSAL_GUIDED -> R.string.cache_cleaner_cta_universal
                    CacheCleanerMode.ACCESSIBILITY_BATCH -> {
                        if (session.snapshot.protectionState.isAccessibilityEnabled) {
                            R.string.cache_cleaner_cta_batch
                        } else {
                            R.string.cache_cleaner_cta_enable_a11y
                        }
                    }
                    CacheCleanerMode.SHIZUKU_BATCH -> R.string.cache_cleaner_cta_shizuku
                }

                Button(
                    onClick = actions.onStartPrimaryAction,
                    enabled = !session.batchState.isRunning && selectedApps.isNotEmpty(),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("cache_primary_execute_button"),
                ) {
                    Text(text = stringResource(ctaLabelRes))
                }
            }
            }
        }
        }
    }
}

@Composable
private fun CacheCleanerAppRow(
    app: AppCacheRecord,
    isSelected: Boolean,
    enabled: Boolean,
    onToggleSelect: () -> Unit,
    onOpenInfo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val appIcon by produceState<ImageBitmap?>(initialValue = null, key1 = app.packageName) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val drawable = context.packageManager.getApplicationIcon(app.packageName)
                cacheDrawableToBitmap(drawable)?.asImageBitmap()
            }.getOrNull()
        }
    }

    Card(
        onClick = { if (enabled) onToggleSelect() },
        modifier = modifier
            .fillMaxWidth()
            .testTag("cache_app_row_${app.packageName}"),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            },
        ),
        shape = MaterialTheme.shapes.large,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Checkbox(
                checked = isSelected,
                onCheckedChange = { if (enabled) onToggleSelect() },
                enabled = enabled,
            )

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.size(40.dp),
            ) {
                if (appIcon != null) {
                    Image(
                        bitmap = appIcon!!,
                        contentDescription = app.appLabel,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(4.dp)
                            .clip(MaterialTheme.shapes.small),
                    )
                } else {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Android,
                            contentDescription = app.appLabel,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = app.appLabel,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = app.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (app.externalCacheBytes > 0L) {
                    Text(
                        text = stringResource(
                            R.string.cache_cleaner_external_cache_tag,
                            LocaleFormatters.formatFileSizeDisplay(context, app.externalCacheBytes),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }

            Text(
                text = LocaleFormatters.formatFileSizeDisplay(context, app.cacheBytes),
                style = MassVoidTextStyles.CapacityCaption,
                color = MaterialTheme.colorScheme.primary,
            )

            IconButton(
                onClick = onOpenInfo,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("cache_info_button_${app.packageName}"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = stringResource(R.string.cache_cleaner_quick_info_desc, app.appLabel),
                )
            }
        }
    }
}

private fun cacheDrawableToBitmap(drawable: Drawable): Bitmap? {
    if (drawable is BitmapDrawable && drawable.bitmap != null) {
        return drawable.bitmap
    }
    val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: 96
    val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: 96
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    drawable.setBounds(0, 0, canvas.width, canvas.height)
    drawable.draw(canvas)
    return bitmap
}
