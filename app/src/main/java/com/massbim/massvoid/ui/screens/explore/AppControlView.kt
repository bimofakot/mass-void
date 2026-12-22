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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.QueryStats
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import com.massbim.massvoid.domain.appcontrol.AppControlAnalyzer
import com.massbim.massvoid.domain.appcontrol.AppControlFilterTab
import com.massbim.massvoid.domain.appcontrol.AppControlSortOrder
import com.massbim.massvoid.domain.appcontrol.AppControlUiSession
import com.massbim.massvoid.domain.appcontrol.InstalledAppRecord
import com.massbim.massvoid.ui.theme.MassVoidTextStyles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun AppControlScreen(
    session: AppControlUiSession,
    onNavigateBack: () -> Unit,
    onRefresh: () -> Unit,
    onRequestUsageAccess: () -> Unit,
    onTabChange: (AppControlFilterTab) -> Unit,
    onSortChange: (AppControlSortOrder) -> Unit,
    onUnusedThresholdChange: (Int) -> Unit,
    onToggleSystemApps: (Boolean) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onExtractApk: (InstalledAppRecord) -> Unit,
    onShareApk: (InstalledAppRecord) -> Unit,
    onOpenAppInfo: (InstalledAppRecord) -> Unit,
    onUninstallApp: (InstalledAppRecord) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler { onNavigateBack() }

    LifecycleResumeEffect(Unit) {
        onRefresh()
        onPauseOrDispose { }
    }

    var showSortMenu by remember { mutableStateOf(false) }
    val filteredApps = remember(
        session.snapshot,
        session.activeTab,
        session.sortOrder,
        session.unusedThresholdDays,
        session.includeSystemApps,
        session.searchQuery,
    ) {
        AppControlAnalyzer.filterAndSort(session)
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
                    .testTag("appcontrol_back_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = stringResource(R.string.explore_results_back_desc),
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.appcontrol_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.appcontrol_subtitle_count, filteredApps.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Box {
                IconButton(
                    onClick = { showSortMenu = true },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("appcontrol_sort_button"),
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
                        text = { Text(stringResource(R.string.appcontrol_sort_largest)) },
                        onClick = {
                            showSortMenu = false
                            onSortChange(AppControlSortOrder.LARGEST_SIZE)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.appcontrol_sort_least_used)) },
                        onClick = {
                            showSortMenu = false
                            onSortChange(AppControlSortOrder.LEAST_RECENTLY_USED)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.appcontrol_sort_name)) },
                        onClick = {
                            showSortMenu = false
                            onSortChange(AppControlSortOrder.NAME_ASC)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.appcontrol_sort_newest)) },
                        onClick = {
                            showSortMenu = false
                            onSortChange(AppControlSortOrder.NEWEST_INSTALLED)
                        },
                    )
                }
            }

            IconButton(
                onClick = onRefresh,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("appcontrol_refresh_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = stringResource(R.string.appcontrol_refresh_desc),
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = contentMaxWidth)
                .testTag("appcontrol_list"),
            contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!session.snapshot.hasUsageAccess) {
                item(key = "appcontrol_usage_access_card") {
                    UsageAccessJitBanner(onGrantClick = onRequestUsageAccess)
                }
            }

            session.snapshot.isRestrictedByOem.let { restricted ->
                if (restricted) {
                    item(key = "appcontrol_oem_notice") {
                        OemPackageRestrictionNoticeCard(
                            noticeMessage = stringResource(R.string.appcontrol_oem_restricted_notice),
                        )
                    }
                }
            }

            item(key = "appcontrol_search_and_filters") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = session.searchQuery,
                        onValueChange = onSearchQueryChange,
                        placeholder = { Text(stringResource(R.string.appcontrol_search_hint)) },
                        leadingIcon = {
                            Icon(imageVector = Icons.Outlined.Search, contentDescription = null)
                        },
                        trailingIcon = {
                            if (session.searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { onSearchQueryChange("") },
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
                            .testTag("appcontrol_search_input"),
                    )

                    FlexBox(
                        modifier = Modifier.fillMaxWidth(),
                        config = {
                            wrap(FlexWrap.Wrap)
                            gap(8.dp)
                        },
                    ) {
                        FilterChip(
                            selected = session.activeTab == AppControlFilterTab.ALL_APPS,
                            onClick = { onTabChange(AppControlFilterTab.ALL_APPS) },
                            label = { Text(stringResource(R.string.appcontrol_tab_all)) },
                            modifier = Modifier.testTag("appcontrol_tab_all"),
                        )
                        FilterChip(
                            selected = session.activeTab == AppControlFilterTab.UNUSED_APPS,
                            onClick = { onTabChange(AppControlFilterTab.UNUSED_APPS) },
                            label = { Text(stringResource(R.string.appcontrol_tab_unused)) },
                            modifier = Modifier.testTag("appcontrol_tab_unused"),
                        )
                        FilterChip(
                            selected = session.activeTab == AppControlFilterTab.LARGEST_APPS,
                            onClick = { onTabChange(AppControlFilterTab.LARGEST_APPS) },
                            label = { Text(stringResource(R.string.appcontrol_tab_largest)) },
                            modifier = Modifier.testTag("appcontrol_tab_largest"),
                        )
                        FilterChip(
                            selected = session.activeTab == AppControlFilterTab.SPLIT_APKS,
                            onClick = { onTabChange(AppControlFilterTab.SPLIT_APKS) },
                            label = { Text(stringResource(R.string.appcontrol_tab_split)) },
                            modifier = Modifier.testTag("appcontrol_tab_split"),
                        )
                    }

                    if (session.activeTab == AppControlFilterTab.UNUSED_APPS) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.appcontrol_unused_threshold_label),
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
                                for (days in AppControlUiSession.ALLOWED_UNUSED_THRESHOLDS) {
                                    FilterChip(
                                        selected = session.unusedThresholdDays == days,
                                        onClick = { onUnusedThresholdChange(days) },
                                        label = { Text(stringResource(R.string.explore_threshold_days, days)) },
                                        modifier = Modifier.testTag("appcontrol_unused_${days}d"),
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.appcontrol_include_system_apps),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp),
                        )
                        Switch(
                            checked = session.includeSystemApps,
                            onCheckedChange = onToggleSystemApps,
                            modifier = Modifier.testTag("appcontrol_system_apps_switch"),
                        )
                    }
                }
            }

            if (filteredApps.isEmpty()) {
                item(key = "appcontrol_empty") {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("appcontrol_empty_card"),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Android,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(36.dp),
                            )
                            Text(
                                text = if (session.activeTab == AppControlFilterTab.UNUSED_APPS && !session.snapshot.hasUsageAccess) {
                                    stringResource(R.string.appcontrol_unused_needs_permission_title)
                                } else {
                                    stringResource(R.string.appcontrol_empty_title)
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = if (session.activeTab == AppControlFilterTab.UNUSED_APPS && !session.snapshot.hasUsageAccess) {
                                    stringResource(R.string.appcontrol_unused_needs_permission_desc)
                                } else {
                                    stringResource(R.string.appcontrol_empty_desc)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (session.activeTab == AppControlFilterTab.UNUSED_APPS && !session.snapshot.hasUsageAccess) {
                                Button(
                                    onClick = onRequestUsageAccess,
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text(text = stringResource(R.string.appcontrol_usage_access_cta))
                                }
                            }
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
                            InstalledAppControlCard(
                                app = app,
                                hasUsageAccess = session.snapshot.hasUsageAccess,
                                isExtracting = session.extractingPackageName == app.packageName,
                                onExtractApk = { onExtractApk(app) },
                                onShareApk = { onShareApk(app) },
                                onOpenAppInfo = { onOpenAppInfo(app) },
                                onUninstallApp = { onUninstallApp(app) },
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
        }
    }
}

@Composable
private fun UsageAccessJitBanner(
    onGrantClick: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
        ),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("appcontrol_usage_access_banner"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.QueryStats,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = stringResource(R.string.appcontrol_usage_access_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Text(
                text = stringResource(R.string.appcontrol_usage_access_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Button(
                onClick = onGrantClick,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("appcontrol_grant_usage_access_button"),
            ) {
                Text(text = stringResource(R.string.appcontrol_usage_access_cta))
            }
        }
    }
}

@Composable
private fun InstalledAppControlCard(
    app: InstalledAppRecord,
    hasUsageAccess: Boolean,
    isExtracting: Boolean,
    onExtractApk: () -> Unit,
    onShareApk: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onUninstallApp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val appIconBitmap by produceState<ImageBitmap?>(initialValue = null, app.packageName) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val drawable = context.packageManager.getApplicationIcon(app.packageName)
                drawableToBitmap(drawable).asImageBitmap()
            }.getOrNull()
        }
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        shape = MaterialTheme.shapes.large,
        modifier = modifier
            .fillMaxWidth()
            .testTag("appcontrol_card_${app.packageName}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (appIconBitmap != null) {
                    Image(
                        bitmap = appIconBitmap!!,
                        contentDescription = app.appLabel,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(MaterialTheme.shapes.small),
                    )
                } else {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.Android,
                                contentDescription = null,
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
                        text = "${app.packageName} • v${app.versionName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = LocaleFormatters.formatFileSizeDisplay(context, app.effectiveTotalBytes),
                        style = MassVoidTextStyles.CapacityCaption,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            FlexBox(
                modifier = Modifier.fillMaxWidth(),
                config = {
                    wrap(FlexWrap.Wrap)
                    gap(6.dp)
                },
            ) {
                if (app.isSplitApk) {
                    AppControlTagPill(
                        text = stringResource(
                            R.string.appcontrol_badge_split_apk,
                            app.splitApkPaths.size + 1,
                        ),
                        highlighted = true,
                    )
                } else {
                    AppControlTagPill(
                        text = stringResource(R.string.appcontrol_badge_single_apk),
                        highlighted = false,
                    )
                }

                if (app.isSystemApp) {
                    AppControlTagPill(
                        text = stringResource(R.string.appcontrol_badge_system),
                        highlighted = false,
                    )
                }

                if (hasUsageAccess) {
                    val usageText = when {
                        app.daysSinceLastUsed == 0 -> stringResource(R.string.appcontrol_used_today)
                        app.daysSinceLastUsed != null -> stringResource(
                            R.string.appcontrol_used_days_ago,
                            app.daysSinceLastUsed,
                        )
                        else -> stringResource(R.string.appcontrol_used_never_recent)
                    }
                    AppControlTagPill(
                        text = usageText,
                        highlighted = (app.daysSinceLastUsed ?: 999) >= 30,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onExtractApk,
                    enabled = !isExtracting,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("appcontrol_extract_${app.packageName}"),
                ) {
                    if (isExtracting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(
                        text = stringResource(
                            if (app.isSplitApk) R.string.appcontrol_action_extract_bundle else R.string.appcontrol_action_extract,
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                IconButton(
                    onClick = onShareApk,
                    enabled = !isExtracting,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("appcontrol_share_${app.packageName}"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Share,
                        contentDescription = stringResource(R.string.appcontrol_action_share),
                    )
                }

                IconButton(
                    onClick = onOpenAppInfo,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("appcontrol_info_${app.packageName}"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = stringResource(R.string.appcontrol_action_info),
                    )
                }

                if (!app.isSystemApp) {
                    IconButton(
                        onClick = onUninstallApp,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("appcontrol_uninstall_${app.packageName}"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = stringResource(R.string.appcontrol_action_uninstall),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppControlTagPill(
    text: String,
    highlighted: Boolean,
) {
    Surface(
        color = if (highlighted) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        shape = MaterialTheme.shapes.extraSmall,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = if (highlighted) {
                MaterialTheme.colorScheme.onSecondaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

private fun drawableToBitmap(drawable: Drawable): Bitmap {
    if (drawable is BitmapDrawable && drawable.bitmap != null) {
        return drawable.bitmap
    }
    val w = drawable.intrinsicWidth.coerceAtLeast(48)
    val h = drawable.intrinsicHeight.coerceAtLeast(48)
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    drawable.setBounds(0, 0, canvas.width, canvas.height)
    drawable.draw(canvas)
    return bitmap
}
