package com.massbim.massvoid.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.massbim.massvoid.R
import com.massbim.massvoid.core.util.LocaleFormatters
import com.massbim.massvoid.domain.WhitelistMatcher
import com.massbim.massvoid.domain.scanner.CategoryBreakdown
import com.massbim.massvoid.domain.scanner.SpaceAuditResult
import com.massbim.massvoid.domain.scanner.SpaceCategory
import com.massbim.massvoid.domain.scanner.TreemapLayoutCalculator
import com.massbim.massvoid.domain.scanner.TreemapNodeInput
import com.massbim.massvoid.ui.theme.LocalReduceMotion
import com.massbim.massvoid.ui.theme.MassVoidTextStyles
import kotlin.math.roundToInt

private data class TreemapPalettePair(
    val container: Color,
    val onContainer: Color,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StorageTreemapCard(
    auditResult: SpaceAuditResult,
    onSelectCategory: (CategoryBreakdown) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val reduceMotion = LocalReduceMotion.current

    var revealed by remember(auditResult.completedAtEpochMs) { mutableStateOf(false) }
    LaunchedEffect(auditResult.completedAtEpochMs) {
        revealed = true
    }

    val revealScale by animateFloatAsState(
        targetValue = if (revealed) 1f else 0.94f,
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "treemap_reveal",
    )

    val categoryMap = remember(auditResult) {
        auditResult.categories.associateBy { it.category.id }
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_treemap_card"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.small,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PieChart,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(20.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.home_treemap_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.home_treemap_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Text(
                text = stringResource(
                    R.string.home_treemap_summary_line,
                    auditResult.totalFiles,
                    LocaleFormatters.formatFileSizeDisplay(context, auditResult.totalDiskBytes),
                ),
                style = MassVoidTextStyles.CapacityCaption,
                color = MaterialTheme.colorScheme.primary,
            )

            if (auditResult.categories.isEmpty() || auditResult.totalDiskBytes <= 0L) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Text(
                        text = stringResource(R.string.home_treemap_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                    )
                }
            } else {
                val inputs = remember(auditResult) {
                    auditResult.categories.map {
                        TreemapNodeInput(
                            id = it.category.id,
                            label = it.category.label,
                            valueBytes = it.totalDiskBytes,
                        )
                    }
                }

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .alpha(revealScale),
                ) {
                    val widthPx = with(density) { maxWidth.toPx() }
                    val heightPx = with(density) { maxHeight.toPx() }
                    val rects = remember(inputs, widthPx, heightPx) {
                        TreemapLayoutCalculator.calculateRects(
                            items = inputs,
                            width = widthPx,
                            height = heightPx,
                        )
                    }

                    Box(modifier = Modifier.fillMaxSize()) {
                        for (rect in rects) {
                            val breakdown = categoryMap[rect.id] ?: continue
                            val palette = treemapColorsForCategory(breakdown.category)
                            val blockWidthDp = with(density) { rect.width.toDp() }
                            val blockHeightDp = with(density) { rect.height.toDp() }
                            val gapPadding = 2.dp
                            val showDetailsInside = blockWidthDp >= 92.dp && blockHeightDp >= 54.dp

                            Surface(
                                onClick = { onSelectCategory(breakdown) },
                                modifier = Modifier
                                    .offset {
                                        IntOffset(
                                            x = rect.left.roundToInt(),
                                            y = rect.top.roundToInt(),
                                        )
                                    }
                                    .width((blockWidthDp - gapPadding).coerceAtLeast(12.dp))
                                    .height((blockHeightDp - gapPadding).coerceAtLeast(12.dp))
                                    .semantics(mergeDescendants = true) {}
                                    .testTag("treemap_block_${rect.id}"),
                                color = palette.container,
                                contentColor = palette.onContainer,
                                shape = MaterialTheme.shapes.small,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.surface),
                            ) {
                                if (showDetailsInside) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(10.dp),
                                        verticalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = rect.label,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = palette.onContainer,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Column {
                                            Text(
                                                text = LocaleFormatters.formatFileSizeDisplay(
                                                    context,
                                                    rect.valueBytes,
                                                ),
                                                style = MassVoidTextStyles.CapacityCaption,
                                                color = palette.onContainer,
                                                maxLines = 1,
                                            )
                                            Text(
                                                text = LocaleFormatters.formatPercentageDisplay(rect.fraction),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = palette.onContainer,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Legend chip interaktif memastikan blok kecil tetap memenuhi area sentuh >= 48dp
                FlexBox(
                    modifier = Modifier.fillMaxWidth(),
                    config = {
                        wrap(FlexWrap.Wrap)
                        gap(8.dp)
                    },
                ) {
                    for (categoryItem in auditResult.categories) {
                        val palette = treemapColorsForCategory(categoryItem.category)
                        val fraction = if (auditResult.totalDiskBytes > 0L) {
                            (categoryItem.totalDiskBytes.toFloat() / auditResult.totalDiskBytes.toFloat())
                                .coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        FilterChip(
                            selected = false,
                            onClick = { onSelectCategory(categoryItem) },
                            leadingIcon = {
                                Surface(
                                    color = palette.container,
                                    shape = CircleShape,
                                    modifier = Modifier.size(12.dp),
                                    border = BorderStroke(1.dp, palette.onContainer.copy(alpha = 0.3f)),
                                ) {}
                            },
                            label = {
                                Text(
                                    text = "${categoryItem.category.label} • ${
                                        LocaleFormatters.formatShortFileSizeDisplay(
                                            context,
                                            categoryItem.totalDiskBytes,
                                        )
                                    } (${LocaleFormatters.formatPercentageDisplay(fraction)})",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            modifier = Modifier.testTag("treemap_chip_${categoryItem.category.id}"),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TreemapCategoryDetailSheet(
    category: CategoryBreakdown,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = category.category.label,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(
                        R.string.home_treemap_summary_line,
                        category.fileCount,
                        LocaleFormatters.formatFileSizeDisplay(context, category.totalDiskBytes),
                    ),
                    style = MassVoidTextStyles.CapacityMetric,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Text(
                text = stringResource(R.string.home_treemap_sheet_folders_header),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (category.topFolders.isEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Text(
                        text = stringResource(R.string.home_treemap_sheet_empty_folders),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(
                        items = category.topFolders,
                        key = { it.canonicalPath },
                    ) { folder ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics(mergeDescendants = true) {},
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = MaterialTheme.shapes.medium,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = folder.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = WhitelistMatcher.formatConcisePath(folder.canonicalPath),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = LocaleFormatters.formatFileSizeDisplay(
                                            context,
                                            folder.diskBytes,
                                        ),
                                        style = MassVoidTextStyles.CapacityCaption,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = "${folder.fileCount} file",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("treemap_sheet_close_button"),
            ) {
                Text(text = stringResource(R.string.home_treemap_sheet_close))
            }
        }
    }
}

@Composable
private fun treemapColorsForCategory(category: SpaceCategory): TreemapPalettePair {
    return when (category) {
        SpaceCategory.DCIM -> TreemapPalettePair(
            container = MaterialTheme.colorScheme.primaryContainer,
            onContainer = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        SpaceCategory.DOWNLOAD -> TreemapPalettePair(
            container = MaterialTheme.colorScheme.secondaryContainer,
            onContainer = MaterialTheme.colorScheme.onSecondaryContainer,
        )
        SpaceCategory.DOCUMENTS -> TreemapPalettePair(
            container = MaterialTheme.colorScheme.tertiaryContainer,
            onContainer = MaterialTheme.colorScheme.onTertiaryContainer,
        )
        SpaceCategory.MESSENGER_MEDIA -> TreemapPalettePair(
            container = MaterialTheme.colorScheme.surfaceContainerHighest,
            onContainer = MaterialTheme.colorScheme.onSurface,
        )
        SpaceCategory.OTHER -> TreemapPalettePair(
            container = MaterialTheme.colorScheme.surfaceVariant,
            onContainer = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
