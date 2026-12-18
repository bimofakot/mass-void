package com.massbim.massvoid.ui.screens.explore

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlexBox
import androidx.compose.foundation.layout.FlexWrap
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.massbim.massvoid.R
import com.massbim.massvoid.core.util.LocaleFormatters
import com.massbim.massvoid.domain.scanner.ScanFindingItem
import com.massbim.massvoid.domain.scanner.ScreenshotAgeFilter
import com.massbim.massvoid.ui.theme.LocalReduceMotion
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
                        .height(48.dp)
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
    val reduceMotion = LocalReduceMotion.current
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
                onLongClickLabel = "Pilih tangkapan layar",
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
                        .crossfade(!reduceMotion)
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
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = item.groupBadgeLabel ?: "Screenshot",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                        maxLines = 1,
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
