package com.massbim.massvoid.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlexBox
import androidx.compose.foundation.layout.FlexWrap
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.SdCard
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.massbim.massvoid.R
import com.massbim.massvoid.core.util.LocaleFormatters
import com.massbim.massvoid.core.util.OemBatteryAdvice
import com.massbim.massvoid.domain.scanner.DetectedStorageVolume
import com.massbim.massvoid.domain.scanner.ScanProgressState
import com.massbim.massvoid.ui.theme.LocalReduceMotion
import com.massbim.massvoid.ui.theme.MassVoidTextStyles

@Composable
fun rememberSharedShimmerProgress(): () -> Float {
    val reduceMotion = LocalReduceMotion.current
    if (reduceMotion) return { 0f }
    val transition = rememberInfiniteTransition(label = "skeleton_shimmer")
    val progress = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmer_progress",
    )
    return { progress.value }
}

private fun Modifier.shimmerBand(
    reduceMotion: Boolean,
    baseColor: Color,
    highlightColor: Color,
    progressProvider: () -> Float,
): Modifier = if (reduceMotion) {
    this.background(baseColor)
} else {
    this.drawWithCache {
        val bandWidth = (size.width * 0.6f).coerceAtLeast(120f)
        val brush = Brush.horizontalGradient(
            colors = listOf(Color.Transparent, highlightColor, Color.Transparent),
            startX = 0f,
            endX = bandWidth,
        )
        onDrawBehind {
            drawRect(color = baseColor)
            val travel = size.width + bandWidth
            val offsetX = (progressProvider() * travel) - bandWidth
            translate(left = offsetX) {
                drawRect(
                    brush = brush,
                    size = Size(bandWidth, size.height),
                )
            }
        }
    }
}

@Composable
fun SkeletonShimmerCard(
    modifier: Modifier = Modifier,
    progressProvider: (() -> Float)? = null,
) {
    val reduceMotion = LocalReduceMotion.current
    val resolvedProgress = progressProvider ?: rememberSharedShimmerProgress()
    val baseColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val highlightColor = MaterialTheme.colorScheme.surfaceContainerLowest

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_skeleton_shimmer"),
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
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.45f)
                    .height(18.dp)
                    .clip(MaterialTheme.shapes.extraSmall)
                    .shimmerBand(reduceMotion, baseColor, highlightColor, resolvedProgress),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.7f)
                    .height(32.dp)
                    .clip(MaterialTheme.shapes.small)
                    .shimmerBand(reduceMotion, baseColor, highlightColor, resolvedProgress),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .clip(CircleShape)
                    .shimmerBand(reduceMotion, baseColor, highlightColor, resolvedProgress),
            )
        }
    }
}

@Composable
fun StorageVolumesCard(
    volumes: List<DetectedStorageVolume>,
    selectedVolumeId: String,
    onSelectVolume: (DetectedStorageVolume) -> Unit,
    onRequestSafAccess: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_volumes_card"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.home_volumes_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            FlexBox(
                modifier = Modifier.fillMaxWidth(),
                config = {
                    wrap(FlexWrap.Wrap)
                    gap(10.dp)
                },
            ) {
                for (volume in volumes) {
                    val isSelected = volume.id == selectedVolumeId
                    Surface(
                        onClick = { onSelectVolume(volume) },
                        modifier = Modifier
                            .semantics(mergeDescendants = true) {}
                            .testTag("volume_chip_${volume.id}"),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLowest
                        },
                        shape = MaterialTheme.shapes.medium,
                        border = if (isSelected) {
                            BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                        } else {
                            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (volume.isPrimary) {
                                    Icons.Outlined.PhoneAndroid
                                } else {
                                    Icons.Outlined.SdCard
                                },
                                contentDescription = null,
                                tint = if (isSelected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                modifier = Modifier.size(20.dp),
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                val removableFallback = stringResource(R.string.home_volume_removable)
                                val volumeTitle = when {
                                    volume.isPrimary -> stringResource(R.string.home_volume_internal)
                                    volume.label.isBlank() ||
                                        volume.label.equals(removableFallback, ignoreCase = true) ->
                                        removableFallback
                                    else -> stringResource(R.string.home_volume_removable_named, volume.label)
                                }
                                Text(
                                    text = volumeTitle,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                )
                                if (volume.totalBytes > 0L) {
                                    Text(
                                        text = stringResource(
                                            R.string.home_volume_used_of,
                                            LocaleFormatters.formatShortFileSizeDisplay(context, volume.usedBytes),
                                            LocaleFormatters.formatShortFileSizeDisplay(context, volume.totalBytes),
                                        ),
                                        style = MassVoidTextStyles.CapacityCaption,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val selectedVolume = volumes.firstOrNull { it.id == selectedVolumeId }
            if (selectedVolume != null && selectedVolume.needsSafAccess) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.home_audit_saf_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        OutlinedButton(
                            onClick = onRequestSafAccess,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("home_volume_saf_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(text = stringResource(R.string.home_audit_grant_saf_action))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LiveScanProgressCard(
    progress: ScanProgressState,
    onStopScan: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    val etaLabel = when (val eta = progress.estimatedRemainingSeconds) {
        null -> stringResource(R.string.home_audit_eta_calculating)
        in 0L..59L -> stringResource(R.string.home_audit_eta_seconds, eta.coerceAtLeast(1L).toInt())
        else -> {
            val minutes = (eta / 60L).toInt()
            val seconds = (eta % 60L).toInt()
            stringResource(R.string.home_audit_eta_minutes, minutes, seconds)
        }
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_live_scan_card"),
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
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.home_audit_scanning_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        text = progress.volumeLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                Text(
                    text = etaLabel,
                    style = MassVoidTextStyles.CapacityCaption,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }

            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.home_audit_files_checked, progress.filesScanned),
                        style = MassVoidTextStyles.CapacityMetric,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        text = LocaleFormatters.formatFileSizeDisplay(context, progress.totalDiskBytes),
                        style = MassVoidTextStyles.CapacityCaption,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                Text(
                    text = String.format(
                        LocaleFormatters.DISPLAY_LOCALE,
                        stringResource(R.string.home_audit_speed_fps),
                        progress.filesPerSecond,
                    ),
                    style = MassVoidTextStyles.CapacityCaption,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }

            if (progress.currentFolder.isNotBlank()) {
                Text(
                    text = stringResource(R.string.home_audit_current_folder, progress.currentFolder),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (progress.isThrottlingActive) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Thermostat,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.home_audit_throttle_active),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }

            Button(
                onClick = onStopScan,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("home_stop_scan_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.StopCircle,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text(text = stringResource(R.string.home_audit_stop_cta))
            }
        }
    }
}

@Composable
fun OemBatteryAdviceCard(
    advice: OemBatteryAdvice,
    onOpenBatterySettings: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_oem_battery_card"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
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
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.BatteryAlert,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = advice.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("home_oem_battery_dismiss_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.home_oem_battery_dismiss),
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
            }

            Text(
                text = advice.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )

            OutlinedButton(
                onClick = onOpenBatterySettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("home_oem_battery_settings_button"),
            ) {
                Text(text = stringResource(R.string.home_oem_battery_action))
            }
        }
    }
}
