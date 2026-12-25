package com.massbim.massvoid.ui.screens.trash

import android.net.Uri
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoDelete
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.lifecycle.compose.LifecycleResumeEffect
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.massbim.massvoid.R
import com.massbim.massvoid.core.util.LocaleFormatters
import com.massbim.massvoid.data.local.entity.VoidTrashEntity
import com.massbim.massvoid.domain.WhitelistMatcher
import com.massbim.massvoid.domain.trash.DisasterRecoveryCandidate
import com.massbim.massvoid.domain.trash.TrashRetentionPolicy
import com.massbim.massvoid.domain.trash.TrashTierType
import com.massbim.massvoid.ui.theme.MassVoidTextStyles
import java.io.File
import java.util.Locale

private data class PendingPermanentPurgeConfirmation(
    val items: List<VoidTrashEntity>,
    val isEmptyAll: Boolean,
)

@Composable
fun TrashScreen(
    trashedItems: List<VoidTrashEntity>,
    retentionDays: Int,
    disasterRecoveryCandidate: DisasterRecoveryCandidate?,
    isTrashBusy: Boolean,
    onRefreshTrashState: () -> Unit,
    onRestoreItems: (List<VoidTrashEntity>) -> Unit,
    onPermanentlyDeleteItems: (List<VoidTrashEntity>) -> Unit,
    onRecoverFromManifest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var selectedIds by rememberSaveable(
        stateSaver = Saver(
            save = { it.toLongArray() },
            restore = { it.toSet() },
        ),
    ) { mutableStateOf(emptySet<Long>()) }
    var pendingPurgeDialog by remember { mutableStateOf<PendingPermanentPurgeConfirmation?>(null) }

    val validIds = remember(trashedItems) { trashedItems.map { it.id }.toSet() }
    val activeSelectedIds = remember(selectedIds, validIds) { selectedIds.intersect(validIds) }
    val selectedItems = remember(trashedItems, activeSelectedIds) {
        trashedItems.filter { it.id in activeSelectedIds }
    }
    val totalTrashDiskBytes = remember(trashedItems) {
        trashedItems.sumOf { it.diskBlocksBytes }
    }
    val nowMs = remember(trashedItems) { System.currentTimeMillis() }

    LifecycleResumeEffect(Unit) {
        onRefreshTrashState()
        onPauseOrDispose { }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWideLayout = maxWidth >= 600.dp
        val contentMaxWidth = if (isWideLayout) 1040.dp else 720.dp
        val horizontalPadding = if (isWideLayout) 24.dp else 20.dp

        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .widthIn(max = contentMaxWidth)
                    .testTag("trash_list"),
                contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
            item(key = "trash_header") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.trash_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.trash_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.semantics(mergeDescendants = true) {},
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AutoDelete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(R.string.trash_retention_pill, retentionDays),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                    if (isTrashBusy) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }

            if (disasterRecoveryCandidate != null) {
                item(key = "trash_disaster_recovery") {
                    DisasterRecoveryBannerCard(
                        candidate = disasterRecoveryCandidate,
                        enabled = !isTrashBusy,
                        onRecover = onRecoverFromManifest,
                    )
                }
            }

            if (trashedItems.isEmpty()) {
                item(key = "trash_empty_card") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics(mergeDescendants = true) {}
                            .testTag("trash_empty_card"),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = MaterialTheme.shapes.medium,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier
                                        .padding(12.dp)
                                        .size(28.dp),
                                )
                            }
                            Text(
                                text = stringResource(R.string.trash_empty_title),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.trash_empty_desc, retentionDays),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                item(key = "trash_summary_actions") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.trash_summary_count_size,
                                    trashedItems.size,
                                    LocaleFormatters.formatFileSizeDisplay(context, totalTrashDiskBytes),
                                ),
                                style = MassVoidTextStyles.CapacityMetric,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            FlexBox(
                                modifier = Modifier.fillMaxWidth(),
                                config = {
                                    wrap(FlexWrap.Wrap)
                                    gap(8.dp)
                                },
                            ) {
                                val allSelected = activeSelectedIds.size == trashedItems.size
                                OutlinedButton(
                                    onClick = {
                                        selectedIds = if (allSelected) {
                                            emptySet()
                                        } else {
                                            trashedItems.map { it.id }.toSet()
                                        }
                                    },
                                    enabled = !isTrashBusy,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("trash_select_all_button"),
                                ) {
                                    Text(
                                        text = stringResource(
                                            if (allSelected) R.string.trash_clear_selection else R.string.trash_select_all,
                                        ),
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        pendingPurgeDialog = PendingPermanentPurgeConfirmation(
                                            items = trashedItems,
                                            isEmptyAll = true,
                                        )
                                    },
                                    enabled = !isTrashBusy,
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error,
                                    ),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("trash_empty_all_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteForever,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text(text = stringResource(R.string.trash_empty_all_cta))
                                }
                            }
                        }
                    }
                }

                val renderTrashCard: @Composable (VoidTrashEntity, Modifier) -> Unit = { entity, cardModifier ->
                    TrashItemCard(
                        entity = entity,
                        isSelected = entity.id in activeSelectedIds,
                        nowEpochMs = nowMs,
                        enabled = !isTrashBusy,
                        onToggleSelect = {
                            selectedIds = if (entity.id in activeSelectedIds) {
                                activeSelectedIds - entity.id
                            } else {
                                activeSelectedIds + entity.id
                            }
                        },
                        onRestore = {
                            selectedIds = activeSelectedIds - entity.id
                            onRestoreItems(listOf(entity))
                        },
                        onRequestPermanentDelete = {
                            pendingPurgeDialog = PendingPermanentPurgeConfirmation(
                                items = listOf(entity),
                                isEmptyAll = false,
                            )
                        },
                        modifier = cardModifier,
                    )
                }

                if (isWideLayout) {
                    val rows = trashedItems.chunked(2)
                    items(
                        items = rows,
                        key = { row -> row.joinToString("_") { it.id.toString() } },
                    ) { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            for (entity in rowItems) {
                                renderTrashCard(entity, Modifier.weight(1f))
                            }
                            if (rowItems.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    items(
                        items = trashedItems,
                        key = { it.id },
                    ) { entity ->
                        renderTrashCard(entity, Modifier.fillMaxWidth())
                    }
                }
            }
        }

        if (selectedItems.isNotEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 4.dp,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("trash_bulk_action_bar"),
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
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = {
                                val target = selectedItems
                                selectedIds = emptySet()
                                onRestoreItems(target)
                            },
                            enabled = !isTrashBusy,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("trash_bulk_restore_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.RestoreFromTrash,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(text = stringResource(R.string.trash_restore_selected, selectedItems.size))
                        }
                        OutlinedButton(
                            onClick = {
                                pendingPurgeDialog = PendingPermanentPurgeConfirmation(
                                    items = selectedItems,
                                    isEmptyAll = false,
                                )
                            },
                            enabled = !isTrashBusy,
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error,
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("trash_bulk_delete_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteForever,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(text = stringResource(R.string.trash_delete_selected, selectedItems.size))
                        }
                    }
                }
            }
        }
        }
    }

    pendingPurgeDialog?.let { confirmation ->
        val totalBytes = confirmation.items.sumOf { it.diskBlocksBytes }
        val formattedSize = LocaleFormatters.formatFileSizeDisplay(context, totalBytes)
        AlertDialog(
            onDismissRequest = { pendingPurgeDialog = null },
            title = { Text(text = stringResource(R.string.trash_confirm_purge_title)) },
            text = {
                Text(
                    text = if (confirmation.isEmptyAll) {
                        stringResource(
                            R.string.trash_confirm_purge_all_body,
                            confirmation.items.size,
                            formattedSize,
                        )
                    } else {
                        stringResource(
                            R.string.trash_confirm_purge_body,
                            confirmation.items.size,
                            formattedSize,
                        )
                    },
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val toDelete = confirmation.items
                        pendingPurgeDialog = null
                        selectedIds = activeSelectedIds - toDelete.map { it.id }.toSet()
                        onPermanentlyDeleteItems(toDelete)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("trash_confirm_purge_button"),
                ) {
                    Text(text = stringResource(R.string.trash_delete_forever_action))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingPurgeDialog = null },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(text = stringResource(R.string.cleanup_confirm_cancel))
                }
            },
        )
    }
}

@Composable
private fun DisasterRecoveryBannerCard(
    candidate: DisasterRecoveryCandidate,
    enabled: Boolean,
    onRecover: () -> Unit,
) {
    val context = LocalContext.current
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .testTag("trash_disaster_recovery_banner"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
        ),
        shape = MaterialTheme.shapes.large,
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
                    imageVector = Icons.Outlined.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(24.dp),
                )
                Text(
                    text = stringResource(R.string.trash_recovery_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Text(
                text = stringResource(
                    R.string.trash_recovery_desc,
                    candidate.entries.size,
                    LocaleFormatters.formatFileSizeDisplay(context, candidate.totalDiskBytes),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Button(
                onClick = onRecover,
                enabled = enabled,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("trash_recover_manifest_button"),
            ) {
                Text(text = stringResource(R.string.trash_recovery_cta))
            }
        }
    }
}

@Composable
private fun TrashItemCard(
    entity: VoidTrashEntity,
    isSelected: Boolean,
    nowEpochMs: Long,
    enabled: Boolean,
    onToggleSelect: () -> Unit,
    onRestore: () -> Unit,
    onRequestPermanentDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val fileName = remember(entity.originalPath) {
        File(entity.originalPath).name.ifBlank { entity.uuidName }
    }
    val remainingDays = remember(entity.expiresAtEpochMs, nowEpochMs) {
        TrashRetentionPolicy.remainingDays(entity.expiresAtEpochMs, nowEpochMs)
    }
    val isImage = entity.mimeType.lowercase(Locale.ROOT).startsWith("image/")
    val isDirectory = entity.mimeType.lowercase(Locale.ROOT) == "inode/directory"

    Surface(
        color = if (isSelected) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("trash_item_${entity.uuidName}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onToggleSelect() },
                    enabled = enabled,
                    modifier = Modifier.size(48.dp),
                )

                if (isImage) {
                    val imageData: Any = if (entity.tierType == TrashTierType.MEDIASTORE) {
                        Uri.parse(entity.trashPath)
                    } else {
                        File(entity.trashPath)
                    }
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(imageData)
                            .build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(MaterialTheme.shapes.small),
                    )
                } else {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isDirectory) Icons.Outlined.Folder else Icons.Outlined.Description,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = fileName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = WhitelistMatcher.formatConcisePath(entity.originalPath),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    FlexBox(
                        modifier = Modifier.fillMaxWidth(),
                        config = {
                            wrap(FlexWrap.Wrap)
                            gap(8.dp)
                        },
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = MaterialTheme.shapes.extraSmall,
                        ) {
                            Text(
                                text = stringResource(
                                    if (entity.tierType == TrashTierType.MEDIASTORE) {
                                        R.string.trash_tier_mediastore
                                    } else {
                                        R.string.trash_tier_private
                                    },
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        Text(
                            text = if (remainingDays > 0) {
                                stringResource(R.string.trash_days_remaining, remainingDays)
                            } else {
                                stringResource(R.string.trash_expiring_today)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (remainingDays <= 2) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }

                Text(
                    text = LocaleFormatters.formatFileSizeDisplay(context, entity.diskBlocksBytes),
                    style = MassVoidTextStyles.CapacityCaption,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalButton(
                    onClick = onRestore,
                    enabled = enabled,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("trash_restore_item_${entity.uuidName}"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.RestoreFromTrash,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(text = stringResource(R.string.trash_restore_action))
                }
                Spacer(modifier = Modifier.size(8.dp))
                IconButton(
                    onClick = onRequestPermanentDelete,
                    enabled = enabled,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("trash_purge_item_${entity.uuidName}"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteForever,
                        contentDescription = stringResource(R.string.trash_delete_forever_action),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}
