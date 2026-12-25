package com.massbim.massvoid.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlexBox
import androidx.compose.foundation.layout.FlexWrap
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.massbim.massvoid.R
import com.massbim.massvoid.core.util.StorageStatsProvider
import com.massbim.massvoid.domain.SafUriResolver
import com.massbim.massvoid.domain.StorageRootOption
import com.massbim.massvoid.domain.WhitelistMatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InAppFolderPickerSheet(
    onSelectFolder: (File) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    var refreshTrigger by remember { mutableIntStateOf(0) }
    var availableRoots by remember { mutableStateOf<List<StorageRootOption>>(emptyList()) }
    var selectedRoot by remember { mutableStateOf<StorageRootOption?>(null) }
    var currentDirectory by remember { mutableStateOf<File?>(null) }
    var subdirectories by remember { mutableStateOf<List<File>>(emptyList()) }
    var hasStoragePermission by remember { mutableStateOf(true) }

    val permissionLauncher = rememberStoragePermissionLauncher {
        refreshTrigger++
    }

    LaunchedEffect(refreshTrigger) {
        val roots = withContext(Dispatchers.IO) {
            SafUriResolver.listAvailableStorageRoots(context)
        }
        availableRoots = roots
        hasStoragePermission = StorageStatsProvider.hasFullStoragePermission(context)
        if (selectedRoot == null && roots.isNotEmpty()) {
            val primary = roots.firstOrNull { it.isPrimary } ?: roots.first()
            selectedRoot = primary
            currentDirectory = primary.rootDirectory
        }
    }

    LaunchedEffect(currentDirectory, refreshTrigger) {
        val dir = currentDirectory ?: return@LaunchedEffect
        hasStoragePermission = StorageStatsProvider.hasFullStoragePermission(context)
        subdirectories = withContext(Dispatchers.IO) {
            dir.listFiles()
                ?.filter { child ->
                    val isSymlink = runCatching { Files.isSymbolicLink(child.toPath()) }.getOrDefault(false)
                    child.isDirectory && !isSymlink && child.canRead()
                }
                ?.sortedWith { a, b -> WhitelistMatcher.compareCaseInsensitiveRoot(a.name, b.name) }
                ?: emptyList()
        }
    }

    val activeDir = currentDirectory
    val activeRoot = selectedRoot
    val canNavigateUp = remember(activeDir, activeRoot) {
        if (activeDir == null || activeRoot == null) {
            false
        } else {
            WhitelistMatcher.toCanonicalPath(activeDir) != activeRoot.canonicalPath &&
                activeDir.parentFile != null
        }
    }

    BackHandler(enabled = canNavigateUp) {
        activeDir?.parentFile?.let { parent ->
            currentDirectory = parent
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.folder_picker_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.folder_picker_fallback_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (availableRoots.size > 1) {
                FlexBox(
                    modifier = Modifier.fillMaxWidth(),
                    config = {
                        wrap(FlexWrap.Wrap)
                        gap(8.dp)
                    },
                ) {
                    for (root in availableRoots) {
                        val isRootSelected = selectedRoot?.id == root.id
                        FilterChip(
                            selected = isRootSelected,
                            onClick = {
                                selectedRoot = root
                                currentDirectory = root.rootDirectory
                            },
                            label = {
                                Text(
                                    text = if (root.isPrimary) {
                                        stringResource(R.string.folder_picker_root_internal)
                                    } else {
                                        root.label
                                    },
                                )
                            },
                            modifier = Modifier.testTag("folder_picker_root_${root.id}"),
                        )
                    }
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = MaterialTheme.shapes.medium,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (canNavigateUp) {
                        IconButton(
                            onClick = {
                                val parent = activeDir?.parentFile
                                if (parent != null) {
                                    currentDirectory = parent
                                }
                            },
                            modifier = Modifier.testTag("folder_picker_up_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = stringResource(R.string.folder_picker_up_folder),
                            )
                        }
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.FolderOpen,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .size(22.dp),
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.folder_picker_current_label),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = activeDir?.let {
                                WhitelistMatcher.formatConcisePath(WhitelistMatcher.toCanonicalPath(it))
                            } ?: "",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (!hasStoragePermission) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.folder_picker_permission_needed),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = { permissionLauncher.launch() },
                            modifier = Modifier.testTag("folder_picker_permission_button"),
                        ) {
                            Text(text = stringResource(R.string.folder_picker_grant_permission))
                        }
                    }
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp, max = 300.dp),
            ) {
                if (subdirectories.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FolderOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(28.dp),
                            )
                            Text(
                                text = stringResource(R.string.folder_picker_empty_subfolders),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(
                            items = subdirectories,
                            key = { it.absolutePath },
                        ) { folder ->
                            Card(
                                onClick = { currentDirectory = folder },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp)
                                    .semantics(mergeDescendants = true) {}
                                    .testTag("folder_picker_item_${folder.name}"),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                ),
                                shape = MaterialTheme.shapes.small,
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
                                    Text(
                                        text = folder.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Icon(
                                        imageVector = Icons.Outlined.ChevronRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("folder_picker_cancel_button"),
                ) {
                    Text(text = stringResource(R.string.folder_picker_cancel))
                }
                Button(
                    onClick = {
                        activeDir?.let { selected ->
                            onSelectFolder(selected)
                        }
                    },
                    enabled = activeDir != null,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("folder_picker_select_button"),
                ) {
                    Spacer(modifier = Modifier.size(2.dp))
                    Text(text = stringResource(R.string.folder_picker_select_this))
                }
            }
        }
    }
}
