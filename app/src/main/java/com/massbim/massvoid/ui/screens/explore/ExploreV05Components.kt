package com.massbim.massvoid.ui.screens.explore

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
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.massbim.massvoid.R
import com.massbim.massvoid.core.util.LocaleFormatters
import com.massbim.massvoid.domain.scanner.ScanFindingItem
import com.massbim.massvoid.domain.scanner.ScreenshotAgeFilter
import com.massbim.massvoid.ui.theme.MassVoidTextStyles
import java.io.File

@Composable
fun OemPackageRestrictionNoticeCard(
    noticeMessage: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .testTag("apk_oem_notice_card"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = noticeMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
        }
    }
}

@Composable
fun CorpseShizukuStatusCard(
    shizukuActive: Boolean,
    onConnectShizuku: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("corpse_shizuku_card"),
        colors = CardDefaults.cardColors(
            containerColor = if (shizukuActive) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        ),
        shape = MaterialTheme.shapes.medium,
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
                    imageVector = if (shizukuActive) Icons.Outlined.Shield else Icons.Outlined.Terminal,
                    contentDescription = null,
                    tint = if (shizukuActive) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = if (shizukuActive) {
                        stringResource(R.string.explore_corpse_shizuku_active)
                    } else {
                        stringResource(R.string.explore_corpse_android11_title)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = if (shizukuActive) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
            }

            if (!shizukuActive) {
                Text(
                    text = stringResource(R.string.explore_corpse_android11_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = onConnectShizuku,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("corpse_connect_shizuku_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Terminal,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(text = stringResource(R.string.explore_corpse_shizuku_cta))
                }
            }
        }
    }
}

@Composable
fun ScreenshotAgeFilterBar(
    selectedAgeFilter: ScreenshotAgeFilter,
    onSelectAgeFilter: (ScreenshotAgeFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlexBox(
        modifier = modifier.fillMaxWidth(),
        config = {
            wrap(FlexWrap.Wrap)
            gap(8.dp)
        },
    ) {
        FilterChip(
            selected = selectedAgeFilter == ScreenshotAgeFilter.ALL,
            onClick = { onSelectAgeFilter(ScreenshotAgeFilter.ALL) },
            label = { Text(stringResource(R.string.explore_screenshot_age_all)) },
            modifier = Modifier.testTag("screenshot_age_all"),
        )
        FilterChip(
            selected = selectedAgeFilter == ScreenshotAgeFilter.OLDER_THAN_30_DAYS,
            onClick = { onSelectAgeFilter(ScreenshotAgeFilter.OLDER_THAN_30_DAYS) },
            label = { Text(stringResource(R.string.explore_screenshot_age_30)) },
            modifier = Modifier.testTag("screenshot_age_30"),
        )
        FilterChip(
            selected = selectedAgeFilter == ScreenshotAgeFilter.OLDER_THAN_90_DAYS,
            onClick = { onSelectAgeFilter(ScreenshotAgeFilter.OLDER_THAN_90_DAYS) },
            label = { Text(stringResource(R.string.explore_screenshot_age_90)) },
            modifier = Modifier.testTag("screenshot_age_90"),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ScreenshotGridCard(
    item: ScanFindingItem,
    isSelected: Boolean,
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

    Surface(
        color = if (isSelected) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        shape = MaterialTheme.shapes.medium,
        border = if (isSelected) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        },
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .combinedClickable(
                onClick = onTapBody,
                onLongClick = onLongPress,
                onLongClickLabel = stringResource(R.string.explore_screenshot_longclick_label),
            )
            .testTag("screenshot_grid_card_${item.id.hashCode()}"),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.1f),
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(File(item.canonicalPath))
                        .build(),
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                )
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onToggleSelect() },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .size(48.dp),
                )
                Box(
                    modifier = Modifier.align(Alignment.TopEnd),
                ) {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = stringResource(R.string.explore_item_menu_desc, item.name),
                            tint = MaterialTheme.colorScheme.onSurface,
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

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = item.groupBadgeLabel ?: stringResource(R.string.swiper_filter_screenshots),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = LocaleFormatters.formatShortFileSizeDisplay(context, item.diskBytes),
                        style = MassVoidTextStyles.CapacityCaption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
internal fun ExploreToolHeaderRow(
    title: String,
    subtitle: String,
    backButtonTag: String,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    backEnabled: Boolean = true,
    subtitleStyle: TextStyle = MaterialTheme.typography.bodySmall,
    subtitleMaxLines: Int = Int.MAX_VALUE,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        IconButton(
            onClick = onNavigateBack,
            enabled = backEnabled,
            modifier = Modifier
                .size(48.dp)
                .testTag(backButtonTag),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = stringResource(R.string.explore_results_back_desc),
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = subtitleStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = subtitleMaxLines,
                overflow = if (subtitleMaxLines < Int.MAX_VALUE) {
                    TextOverflow.Ellipsis
                } else {
                    TextOverflow.Clip
                },
            )
        }

        actions()
    }
}

@Composable
internal fun ExploreToolAdaptiveScaffold(
    title: String,
    subtitle: String,
    backButtonTag: String,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    backEnabled: Boolean = true,
    subtitleMaxLines: Int = Int.MAX_VALUE,
    listModifier: Modifier = Modifier,
    headerActions: @Composable RowScope.() -> Unit = {},
    bottomBar: @Composable (contentMaxWidth: Dp, horizontalPadding: Dp) -> Unit = { _, _ -> },
    listContent: LazyListScope.(itemColumns: Int) -> Unit,
) {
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
            ExploreToolHeaderRow(
                title = title,
                subtitle = subtitle,
                backButtonTag = backButtonTag,
                onNavigateBack = onNavigateBack,
                backEnabled = backEnabled,
                subtitleMaxLines = subtitleMaxLines,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = contentMaxWidth)
                    .padding(horizontal = horizontalPadding, vertical = 10.dp),
                actions = headerActions,
            )

            LazyColumn(
                modifier = listModifier
                    .weight(1f)
                    .fillMaxWidth()
                    .widthIn(max = contentMaxWidth),
                contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                listContent(itemColumns)
            }

            bottomBar(contentMaxWidth, horizontalPadding)
        }
    }
}

@Composable
internal fun ExploreToolBottomActionBar(
    contentMaxWidth: Dp,
    horizontalPadding: Dp,
    containerColor: Color = Color.Unspecified,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(12.dp),
    content: @Composable RowScope.() -> Unit,
) {
    Surface(
        tonalElevation = 3.dp,
        color = if (containerColor == Color.Unspecified) {
            MaterialTheme.colorScheme.surface
        } else {
            containerColor
        },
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
                horizontalArrangement = horizontalArrangement,
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }
    }
}

internal fun <T> LazyListScope.adaptiveTwoColumnItems(
    itemsList: List<T>,
    columns: Int,
    itemKey: (T) -> Any,
    itemContent: @Composable (item: T, modifier: Modifier) -> Unit,
) {
    val rows = itemsList.chunked(columns)
    items(
        items = rows,
        key = { row -> row.joinToString("_") { itemKey(it).toString() } },
    ) { rowItems ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            for (item in rowItems) {
                itemContent(item, Modifier.weight(1f))
            }
            repeat(columns - rowItems.size) {
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

