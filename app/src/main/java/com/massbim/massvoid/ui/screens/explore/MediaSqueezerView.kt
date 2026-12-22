package com.massbim.massvoid.ui.screens.explore

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.HdrOn
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MotionPhotosOn
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.massbim.massvoid.R
import com.massbim.massvoid.core.util.LocaleFormatters
import com.massbim.massvoid.domain.WhitelistMatcher
import com.massbim.massvoid.domain.squeezer.CompressionPreset
import com.massbim.massvoid.domain.squeezer.MediaSqueezeCandidate
import com.massbim.massvoid.domain.squeezer.MediaSqueezerUiSession
import com.massbim.massvoid.domain.squeezer.SqueezeProtectionStatus
import com.massbim.massvoid.domain.squeezer.SqueezerExecutionSummary
import com.massbim.massvoid.domain.squeezer.SqueezerFilterMode
import com.massbim.massvoid.ui.theme.MassVoidTextStyles
import java.io.File

@Composable
fun MediaSqueezerScreen(
    session: MediaSqueezerUiSession,
    onNavigateBack: () -> Unit,
    onToggleCandidate: (String) -> Unit,
    onSelectAllReady: () -> Unit,
    onClearSelection: () -> Unit,
    onSelectPreset: (CompressionPreset) -> Unit,
    onToggleProtectMotionAndHdr: (Boolean) -> Unit,
    onToggleBackupToTrash: (Boolean) -> Unit,
    onFilterModeChange: (SqueezerFilterMode) -> Unit,
    onExecuteCompress: () -> Unit,
    onRescan: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler {
        if (!session.isCompressing) {
            onNavigateBack()
        }
    }

    val context = LocalContext.current
    val filtered = session.filteredCandidates
    val selectedCandidates = session.activeSelectedCandidates
    val selectedBytesDisplay = LocaleFormatters.formatFileSizeDisplay(context, session.selectedTotalDiskBytes)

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
        // Header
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
                enabled = !session.isCompressing,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("squeezer_back_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = stringResource(R.string.explore_results_back_desc),
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.squeezer_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${session.volumeLabel} • ${session.candidates.size} ${stringResource(R.string.squeezer_candidates_suffix)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            IconButton(
                onClick = onRescan,
                enabled = !session.isCompressing,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("squeezer_rescan_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = stringResource(R.string.squeezer_rescan_desc),
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = contentMaxWidth)
                .testTag("squeezer_list"),
            contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (session.isCompressing && session.progress != null) {
                item(key = "squeezer_progress_card") {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                        ),
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("squeezer_progress_card"),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.squeezer_progress_title,
                                    session.progress.currentIndex,
                                    session.progress.totalCount,
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Text(
                                text = session.progress.activeFileName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val fraction = if (session.progress.totalCount > 0) {
                                (session.progress.currentIndex.toFloat() / session.progress.totalCount.toFloat())
                                    .coerceIn(0f, 1f)
                            } else {
                                0f
                            }
                            LinearProgressIndicator(
                                progress = { fraction },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            session.lastSummary?.let { summary ->
                item(key = "squeezer_summary_card") {
                    SqueezerExecutionSummaryCard(summary = summary)
                }
            }

            // Config Card
            item(key = "squeezer_config_card") {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.squeezer_preset_header),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        FlexBox(
                            modifier = Modifier.fillMaxWidth(),
                            config = {
                                wrap(FlexWrap.Wrap)
                                gap(8.dp)
                            },
                        ) {
                            FilterChip(
                                selected = session.preset == CompressionPreset.HIGH_QUALITY,
                                onClick = { onSelectPreset(CompressionPreset.HIGH_QUALITY) },
                                enabled = !session.isCompressing,
                                label = { Text(stringResource(R.string.squeezer_preset_high)) },
                                modifier = Modifier.testTag("squeezer_preset_high"),
                            )
                            FilterChip(
                                selected = session.preset == CompressionPreset.BALANCED,
                                onClick = { onSelectPreset(CompressionPreset.BALANCED) },
                                enabled = !session.isCompressing,
                                label = { Text(stringResource(R.string.squeezer_preset_balanced)) },
                                modifier = Modifier.testTag("squeezer_preset_balanced"),
                            )
                            FilterChip(
                                selected = session.preset == CompressionPreset.MAX_SAVING,
                                onClick = { onSelectPreset(CompressionPreset.MAX_SAVING) },
                                enabled = !session.isCompressing,
                                label = { Text(stringResource(R.string.squeezer_preset_max)) },
                                modifier = Modifier.testTag("squeezer_preset_max"),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.squeezer_protect_hdr_motion_title),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(R.string.squeezer_protect_hdr_motion_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = session.protectMotionAndHdr,
                                onCheckedChange = onToggleProtectMotionAndHdr,
                                enabled = !session.isCompressing,
                                modifier = Modifier.testTag("squeezer_protect_hdr_switch"),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.squeezer_backup_trash_title),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(R.string.squeezer_backup_trash_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = session.backupOriginalToTrash,
                                onCheckedChange = onToggleBackupToTrash,
                                enabled = !session.isCompressing,
                                modifier = Modifier.testTag("squeezer_backup_trash_switch"),
                            )
                        }
                    }
                }
            }

            // Filter & quick select bar
            item(key = "squeezer_filter_row") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FlexBox(
                        modifier = Modifier.fillMaxWidth(),
                        config = {
                            wrap(FlexWrap.Wrap)
                            gap(8.dp)
                        },
                    ) {
                        FilterChip(
                            selected = session.filterMode == SqueezerFilterMode.ALL,
                            onClick = { onFilterModeChange(SqueezerFilterMode.ALL) },
                            label = { Text(stringResource(R.string.explore_filter_all)) },
                        )
                        FilterChip(
                            selected = session.filterMode == SqueezerFilterMode.READY_ONLY,
                            onClick = { onFilterModeChange(SqueezerFilterMode.READY_ONLY) },
                            label = { Text(stringResource(R.string.squeezer_filter_ready)) },
                        )
                        FilterChip(
                            selected = session.filterMode == SqueezerFilterMode.PROTECTED_ONLY,
                            onClick = { onFilterModeChange(SqueezerFilterMode.PROTECTED_ONLY) },
                            label = { Text(stringResource(R.string.squeezer_filter_protected)) },
                        )
                    }

                    FlexBox(
                        modifier = Modifier.fillMaxWidth(),
                        config = {
                            wrap(FlexWrap.Wrap)
                            gap(4.dp)
                        },
                    ) {
                        TextButton(
                            onClick = onSelectAllReady,
                            enabled = !session.isCompressing,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(text = stringResource(R.string.squeezer_select_all_ready))
                        }
                        if (selectedCandidates.isNotEmpty()) {
                            TextButton(
                                onClick = onClearSelection,
                                enabled = !session.isCompressing,
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(text = stringResource(R.string.explore_select_clear))
                            }
                        }
                    }
                }
            }

            if (filtered.isEmpty()) {
                item(key = "squeezer_empty") {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PhotoCamera,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(36.dp),
                            )
                            Text(
                                text = stringResource(R.string.squeezer_empty_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.squeezer_empty_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                val candidateRows = filtered.chunked(itemColumns)
                items(
                    items = candidateRows,
                    key = { row -> row.joinToString("_") { it.id } },
                ) { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        for (candidate in rowItems) {
                            val selectable = session.isCandidateSelectable(candidate)
                            val checked = selectable && candidate.id in session.selectedIds
                            MediaSqueezeCandidateCard(
                                candidate = candidate,
                                isSelectable = selectable,
                                isChecked = checked,
                                enabled = !session.isCompressing,
                                onToggle = { onToggleCandidate(candidate.id) },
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

        // Bottom CTA Bar
        if (selectedCandidates.isNotEmpty() || session.isCompressing) {
            Surface(
                tonalElevation = 3.dp,
                color = MaterialTheme.colorScheme.surfaceContainer,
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
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.squeezer_bottom_selected,
                                    selectedCandidates.size,
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.squeezer_bottom_original_size, selectedBytesDisplay),
                                style = MassVoidTextStyles.CapacityCaption,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Button(
                            onClick = onExecuteCompress,
                            enabled = selectedCandidates.isNotEmpty() && !session.isCompressing,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("squeezer_execute_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Compress,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(text = stringResource(R.string.squeezer_execute_cta))
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun SqueezerExecutionSummaryCard(
    summary: SqueezerExecutionSummary,
) {
    val context = LocalContext.current
    val savedDisplay = LocaleFormatters.formatFileSizeDisplay(context, summary.savedDiskBytes)
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
        ),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("squeezer_summary_card"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = Icons.Outlined.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(24.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(
                        R.string.squeezer_summary_title,
                        summary.compressedCount,
                        savedDisplay,
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(
                    text = stringResource(
                        R.string.squeezer_summary_detail,
                        summary.skippedOptimalCount,
                        summary.skippedProtectedCount,
                        summary.backedUpToTrashCount,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }
}

@Composable
private fun MediaSqueezeCandidateCard(
    candidate: MediaSqueezeCandidate,
    isSelectable: Boolean,
    isChecked: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    Surface(
        color = if (isChecked) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(
            width = if (isChecked) 1.5.dp else 1.dp,
            color = if (isChecked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(enabled = enabled && isSelectable, onClick = onToggle)
            .testTag("squeezer_item_${candidate.id.hashCode()}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isSelectable) {
                Checkbox(
                    checked = isChecked,
                    onCheckedChange = { if (enabled) onToggle() },
                    enabled = enabled,
                    modifier = Modifier.size(48.dp),
                )
            } else {
                Box(
                    modifier = Modifier.size(48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = stringResource(R.string.squeezer_badge_locked_desc),
                        tint = MaterialTheme.colorScheme.secondary,
                    )
                }
            }

            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(File(candidate.canonicalPath))
                    .build(),
                contentDescription = candidate.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(56.dp)
                    .clip(MaterialTheme.shapes.small),
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = candidate.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${LocaleFormatters.formatFileSizeDisplay(context, candidate.diskBytes)} • ${candidate.resolutionLabel}",
                    style = MassVoidTextStyles.CapacityCaption,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = WhitelistMatcher.formatConcisePath(candidate.parentFolderPath),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                FlexBox(
                    modifier = Modifier.fillMaxWidth(),
                    config = {
                        wrap(FlexWrap.Wrap)
                        gap(6.dp)
                    },
                ) {
                    if (candidate.exifSummary.hasExif) {
                        MetadataPill(
                            text = stringResource(
                                if (candidate.exifSummary.hasGps) {
                                    R.string.squeezer_badge_exif_gps
                                } else {
                                    R.string.squeezer_badge_exif_preserved
                                },
                            ),
                            isHighlighted = false,
                        )
                    }
                    when (candidate.protectionStatus) {
                        SqueezeProtectionStatus.PROTECTED_MOTION_PHOTO -> {
                            MetadataPill(
                                text = stringResource(R.string.squeezer_badge_motion_locked),
                                isHighlighted = true,
                            )
                        }
                        SqueezeProtectionStatus.ULTRA_HDR_PRESERVABLE -> {
                            MetadataPill(
                                text = stringResource(R.string.squeezer_badge_ultrahdr_preserved),
                                isHighlighted = true,
                            )
                        }
                        SqueezeProtectionStatus.PROTECTED_ULTRA_HDR_LEGACY_API -> {
                            MetadataPill(
                                text = stringResource(R.string.squeezer_badge_ultrahdr_locked),
                                isHighlighted = true,
                            )
                        }
                        SqueezeProtectionStatus.READY -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun MetadataPill(
    text: String,
    isHighlighted: Boolean,
) {
    Surface(
        color = if (isHighlighted) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        shape = MaterialTheme.shapes.extraSmall,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = if (isHighlighted) {
                MaterialTheme.colorScheme.onSecondaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}
