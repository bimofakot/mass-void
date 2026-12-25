package com.massbim.massvoid.ui.screens.settings

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.massbim.massvoid.R
import com.massbim.massvoid.data.local.entity.WhitelistEntity
import com.massbim.massvoid.domain.WhitelistMatcher
import com.massbim.massvoid.ui.components.InAppFolderPickerSheet
import java.io.File

@Composable
fun WhitelistScreen(
    entries: List<WhitelistEntity>,
    onNavigateBack: () -> Unit,
    onAddSafUri: (Uri) -> Unit,
    onAddInternalDirectory: (File) -> Unit,
    onRemoveEntry: (WhitelistEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showInternalFolderPicker by rememberSaveable { mutableStateOf(false) }
    var entryPendingDelete by remember { mutableStateOf<WhitelistEntity?>(null) }

    BackHandler(onBack = onNavigateBack)

    val safFolderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            onAddSafUri(uri)
        }
    }

    val launchFolderPicker = {
        try {
            safFolderPickerLauncher.launch(null)
        } catch (_: ActivityNotFoundException) {
            showInternalFolderPicker = true
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "whitelist_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("whitelist_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.whitelist_back_desc),
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.whitelist_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.whitelist_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item(key = "whitelist_add_action") {
                Button(
                    onClick = launchFolderPicker,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("whitelist_add_folder_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CreateNewFolder,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(text = stringResource(R.string.whitelist_add_folder))
                }
            }

            if (entries.isEmpty()) {
                item(key = "whitelist_empty_card") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics(mergeDescendants = true) {}
                            .testTag("whitelist_empty_state"),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = MaterialTheme.shapes.medium,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Shield,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier
                                        .padding(12.dp)
                                        .size(28.dp),
                                )
                            }
                            Text(
                                text = stringResource(R.string.whitelist_empty_title),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.whitelist_empty_desc),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                items(
                    items = entries,
                    key = { it.id },
                ) { entry ->
                    WhitelistEntryCard(
                        entry = entry,
                        onRequestDelete = { entryPendingDelete = entry },
                    )
                }
            }
        }
    }

    if (showInternalFolderPicker) {
        InAppFolderPickerSheet(
            onSelectFolder = { selectedDir ->
                showInternalFolderPicker = false
                onAddInternalDirectory(selectedDir)
            },
            onDismiss = { showInternalFolderPicker = false },
        )
    }

    entryPendingDelete?.let { entry ->
        AlertDialog(
            onDismissRequest = { entryPendingDelete = null },
            title = {
                Text(text = stringResource(R.string.whitelist_remove_dialog_title))
            },
            text = {
                Text(
                    text = stringResource(
                        R.string.whitelist_remove_dialog_body,
                        entry.displayName,
                    ),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRemoveEntry(entry)
                        entryPendingDelete = null
                    },
                    modifier = Modifier.testTag("whitelist_confirm_delete_button"),
                ) {
                    Text(text = stringResource(R.string.whitelist_remove_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { entryPendingDelete = null },
                    modifier = Modifier.testTag("whitelist_cancel_delete_button"),
                ) {
                    Text(text = stringResource(R.string.whitelist_remove_cancel))
                }
            },
        )
    }
}

@Composable
private fun WhitelistEntryCard(
    entry: WhitelistEntity,
    onRequestDelete: () -> Unit,
) {
    val concisePath = remember(entry.canonicalPath) {
        WhitelistMatcher.formatConcisePath(entry.canonicalPath)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("whitelist_item_${entry.id}"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = MaterialTheme.shapes.small,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier
                        .padding(10.dp)
                        .size(22.dp),
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .semantics(mergeDescendants = true) {},
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = entry.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = concisePath,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Surface(
                    color = if (entry.treeUriString != null) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    shape = MaterialTheme.shapes.extraSmall,
                ) {
                    Text(
                        text = if (entry.treeUriString != null) {
                            stringResource(R.string.whitelist_badge_saf)
                        } else {
                            stringResource(R.string.whitelist_badge_local)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (entry.treeUriString != null) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }

            IconButton(
                onClick = onRequestDelete,
                modifier = Modifier.testTag("whitelist_delete_${entry.id}"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = stringResource(R.string.whitelist_remove_desc, entry.displayName),
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}
