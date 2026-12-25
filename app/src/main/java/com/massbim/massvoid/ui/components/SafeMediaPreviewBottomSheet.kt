package com.massbim.massvoid.ui.components

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlexAlignItems
import androidx.compose.foundation.layout.FlexBox
import androidx.compose.foundation.layout.FlexWrap
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.massbim.massvoid.R
import com.massbim.massvoid.core.util.LocaleFormatters
import com.massbim.massvoid.domain.WhitelistMatcher
import com.massbim.massvoid.domain.scanner.PreviewMediaType
import com.massbim.massvoid.domain.scanner.ScanFindingItem
import com.massbim.massvoid.domain.scanner.ScanZone
import com.massbim.massvoid.ui.theme.LocalReduceMotion
import com.massbim.massvoid.ui.theme.MassVoidTextStyles
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SafeMediaPreviewBottomSheet(
    item: ScanFindingItem,
    isSelected: Boolean,
    onToggleSelect: (ScanFindingItem) -> Unit,
    onProtectFolder: (ScanFindingItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val reduceMotion = LocalReduceMotion.current

    val formattedDate = remember(item.lastModifiedEpochMs) {
        if (item.lastModifiedEpochMs <= 0L) {
            "-"
        } else {
            val pattern = DateFormat.getBestDateTimePattern(
                LocaleFormatters.DISPLAY_LOCALE,
                "dd MMM yyyy HH:mm",
            )
            SimpleDateFormat(pattern, LocaleFormatters.DISPLAY_LOCALE)
                .format(Date(item.lastModifiedEpochMs))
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.explore_preview_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                FlexBox(
                    modifier = Modifier.fillMaxWidth(),
                    config = {
                        wrap(FlexWrap.Wrap)
                        alignItems(FlexAlignItems.Center)
                        gap(8.dp)
                    },
                ) {
                    ZoneBadgeChip(zone = item.zone)
                    item.messengerApp?.let { app ->
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = MaterialTheme.shapes.extraSmall,
                        ) {
                            Text(
                                text = app.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                    item.groupBadgeLabel?.let { badge ->
                        Surface(
                            color = if (item.isProtectedOriginal) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.primaryContainer
                            },
                            shape = MaterialTheme.shapes.extraSmall,
                        ) {
                            Text(
                                text = badge,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (item.isProtectedOriginal) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                },
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }

            item.warningReason?.let { reason ->
                Surface(
                    color = if (item.zone == ScanZone.REVIEW && !item.isProtectedOriginal) {
                        MaterialTheme.colorScheme.tertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (item.zone == ScanZone.REVIEW && !item.isProtectedOriginal) {
                                Icons.Outlined.WarningAmber
                            } else {
                                Icons.Outlined.Shield
                            },
                            contentDescription = null,
                            tint = if (item.zone == ScanZone.REVIEW && !item.isProtectedOriginal) {
                                MaterialTheme.colorScheme.onTertiaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            },
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (item.zone == ScanZone.REVIEW && !item.isProtectedOriginal) {
                                MaterialTheme.colorScheme.onTertiaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            },
                        )
                    }
                }
            }

            when (item.previewType) {
                PreviewMediaType.IMAGE -> {
                    var imageLoadError by remember(item.canonicalPath) { mutableStateOf(false) }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 180.dp, max = 260.dp),
                    ) {
                        if (imageLoadError) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(180.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.BrokenImage,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(36.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.explore_preview_image_error),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        } else {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(File(item.canonicalPath))
                                    .crossfade(!reduceMotion)
                                    .build(),
                                contentDescription = item.name,
                                contentScale = ContentScale.Fit,
                                onError = { imageLoadError = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(220.dp)
                                    .clip(MaterialTheme.shapes.medium)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                            )
                        }
                    }
                }

                PreviewMediaType.AUDIO -> {
                    VoiceNoteAudioPreviewCard(
                        canonicalPath = item.canonicalPath,
                    )
                }

                PreviewMediaType.OTHER -> {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (item.isDirectory) {
                                    Icons.Outlined.Folder
                                } else {
                                    Icons.Outlined.Description
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp),
                            )
                            Text(
                                text = if (item.isDirectory) {
                                    stringResource(R.string.explore_preview_directory_label, item.canonicalPath)
                                } else {
                                    stringResource(
                                        R.string.explore_preview_file_type_label,
                                        item.extensionLower.ifEmpty {
                                            stringResource(R.string.explore_preview_no_extension)
                                        },
                                    )
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = MaterialTheme.shapes.medium,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PreviewMetaRow(
                        label = stringResource(R.string.explore_preview_disk_size),
                        value = LocaleFormatters.formatFileSizeDisplay(context, item.diskBytes),
                        isMonospace = true,
                    )
                    PreviewMetaRow(
                        label = stringResource(R.string.explore_preview_logical_size),
                        value = LocaleFormatters.formatFileSizeDisplay(context, item.logicalBytes),
                        isMonospace = true,
                    )
                    PreviewMetaRow(
                        label = stringResource(R.string.explore_preview_modified),
                        value = formattedDate,
                        isMonospace = false,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.explore_preview_path),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = WhitelistMatcher.formatConcisePath(item.canonicalPath),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        onProtectFolder(item)
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("preview_protect_folder_button"),
                ) {
                    Text(
                        text = stringResource(R.string.explore_preview_protect_folder),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Button(
                    onClick = {
                        onToggleSelect(item)
                        onDismiss()
                    },
                    enabled = !item.isProtectedOriginal,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("preview_toggle_select_button"),
                ) {
                    Text(
                        text = if (item.isProtectedOriginal) {
                            stringResource(R.string.explore_duplicate_protected_badge)
                        } else {
                            stringResource(
                                if (isSelected) {
                                    R.string.explore_preview_toggle_unselect
                                } else {
                                    R.string.explore_preview_toggle_select
                                },
                            )
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun VoiceNoteAudioPreviewCard(
    canonicalPath: String,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    var isPrepared by remember(canonicalPath) { mutableStateOf(false) }
    var isPlaying by remember(canonicalPath) { mutableStateOf(false) }
    var durationMs by remember(canonicalPath) { mutableIntStateOf(0) }
    var positionMs by remember(canonicalPath) { mutableIntStateOf(0) }
    var audioError by remember(canonicalPath) { mutableStateOf(false) }
    var playerRef by remember(canonicalPath) { mutableStateOf<MediaPlayer?>(null) }

    val audioAttributes = remember {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
    }
    val focusRequest = remember(canonicalPath, audioAttributes) {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(audioAttributes)
            .setOnAudioFocusChangeListener { change ->
                if (change == AudioManager.AUDIOFOCUS_LOSS ||
                    change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                ) {
                    val mp = playerRef
                    if (mp != null) {
                        val _ = runCatching {
                            if (mp.isPlaying) {
                                mp.pause()
                            }
                        }
                    }
                    isPlaying = false
                }
            }
            .build()
    }

    DisposableEffect(canonicalPath) {
        var disposed = false
        val created = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(audioAttributes)
                setOnPreparedListener { mp ->
                    if (!disposed) {
                        durationMs = mp.duration.coerceAtLeast(0)
                        isPrepared = true
                    }
                }
                setOnCompletionListener {
                    if (!disposed) {
                        isPlaying = false
                        positionMs = 0
                        audioManager?.abandonAudioFocusRequest(focusRequest)
                    }
                }
                setOnErrorListener { _, _, _ ->
                    if (!disposed) {
                        isPlaying = false
                        isPrepared = false
                        audioError = true
                        audioManager?.abandonAudioFocusRequest(focusRequest)
                    }
                    true
                }
                setDataSource(canonicalPath)
                prepareAsync()
            }
        }.getOrNull()

        if (created != null) {
            playerRef = created
        } else {
            audioError = true
        }

        onDispose {
            disposed = true
            isPlaying = false
            isPrepared = false
            playerRef = null
            audioManager?.abandonAudioFocusRequest(focusRequest)
            created?.let { mp ->
                val _ = runCatching {
                    if (mp.isPlaying) {
                        mp.stop()
                    }
                }
                val _ = runCatching {
                    mp.release()
                }
            }
        }
    }

    DisposableEffect(lifecycleOwner, playerRef, focusRequest) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                val mp = playerRef
                if (mp != null) {
                    val _ = runCatching {
                        if (mp.isPlaying) {
                            mp.pause()
                        }
                    }
                }
                isPlaying = false
                audioManager?.abandonAudioFocusRequest(focusRequest)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(isPlaying, playerRef) {
        val mp = playerRef
        while (isPlaying && mp != null) {
            positionMs = runCatching { mp.currentPosition }.getOrDefault(positionMs)
            delay(250L)
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("preview_audio_player"),
    ) {
        if (audioError) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.AudioFile,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.explore_preview_audio_error),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledIconButton(
                    onClick = {
                        val mp = playerRef ?: return@FilledIconButton
                        if (!isPrepared) return@FilledIconButton
                        if (isPlaying) {
                            val _ = runCatching { mp.pause() }
                            audioManager?.abandonAudioFocusRequest(focusRequest)
                            isPlaying = false
                        } else {
                            val focusResult = audioManager?.requestAudioFocus(focusRequest)
                                ?: AudioManager.AUDIOFOCUS_REQUEST_GRANTED
                            if (focusResult == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                                val started = runCatching {
                                    mp.start()
                                    true
                                }.getOrDefault(false)
                                if (started) {
                                    isPlaying = true
                                } else {
                                    audioManager?.abandonAudioFocusRequest(focusRequest)
                                    audioError = true
                                }
                            }
                        }
                    },
                    enabled = isPrepared,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("preview_audio_play_pause"),
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                        contentDescription = stringResource(
                            if (isPlaying) {
                                R.string.explore_preview_audio_pause
                            } else {
                                R.string.explore_preview_audio_play
                            },
                        ),
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val progress = if (durationMs > 0) {
                        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = formatDurationMs(positionMs),
                            style = MassVoidTextStyles.CapacityCaption,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = formatDurationMs(durationMs),
                            style = MassVoidTextStyles.CapacityCaption,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ZoneBadgeChip(zone: ScanZone) {
    Surface(
        color = if (zone == ScanZone.SAFE) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.tertiaryContainer
        },
        shape = MaterialTheme.shapes.extraSmall,
    ) {
        Text(
            text = stringResource(
                if (zone == ScanZone.SAFE) {
                    R.string.explore_filter_safe
                } else {
                    R.string.explore_filter_review
                },
            ),
            style = MaterialTheme.typography.labelSmall,
            color = if (zone == ScanZone.SAFE) {
                MaterialTheme.colorScheme.onSecondaryContainer
            } else {
                MaterialTheme.colorScheme.onTertiaryContainer
            },
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun PreviewMetaRow(
    label: String,
    value: String,
    isMonospace: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = if (isMonospace) MassVoidTextStyles.CapacityCaption else MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

private fun formatDurationMs(millis: Int): String {
    val totalSeconds = (millis.coerceAtLeast(0) / 1000)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(LocaleFormatters.DISPLAY_LOCALE, "%02d:%02d", minutes, seconds)
}
