package com.massbim.massvoid.ui.screens.explore

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Launch
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.QueryStats
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.massbim.massvoid.R
import com.massbim.massvoid.core.util.LocaleFormatters
import com.massbim.massvoid.domain.cachecleaner.BatchCleanSessionState
import com.massbim.massvoid.domain.cachecleaner.CacheCleanSessionSummary
import com.massbim.massvoid.domain.cachecleaner.CacheCleanerMode
import com.massbim.massvoid.domain.cachecleaner.DeviceProtectionState
import com.massbim.massvoid.domain.cachecleaner.GuidedCacheSession
import com.massbim.massvoid.domain.cachecleaner.OemCacheGuide
import com.massbim.massvoid.domain.scanner.ShizukuConnectionState
import com.massbim.massvoid.ui.theme.MassVoidTextStyles

@Composable
internal fun CacheUsageAccessBannerCard(
    onGrantClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("cache_usage_access_banner"),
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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.QueryStats,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text(
                    text = stringResource(R.string.cache_cleaner_usage_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Text(
                text = stringResource(R.string.cache_cleaner_usage_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Button(
                onClick = onGrantClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("cache_grant_usage_button"),
            ) {
                Text(text = stringResource(R.string.cache_cleaner_usage_cta))
            }
        }
    }
}

@Composable
internal fun CacheProtectionAndOemCards(
    selectedMode: CacheCleanerMode,
    protection: DeviceProtectionState,
    oemGuide: OemCacheGuide,
    onOpenSelfAppDetails: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onConnectShizuku: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Android 17+ Advanced Protection Mode Fallback Card
        if (protection.isAdvancedProtectionEnabled) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("cache_advanced_protection_card"),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                ),
                shape = MaterialTheme.shapes.medium,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Security,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.cache_cleaner_adv_prot_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Text(
                            text = stringResource(R.string.cache_cleaner_adv_prot_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }
        }

        // Android 13+ Restricted Settings Card saat Mode Batch dipilih tetapi Accessibility belum aktif
        if (selectedMode == CacheCleanerMode.ACCESSIBILITY_BATCH && !protection.isAdvancedProtectionEnabled) {
            if (protection.isAccessibilityEnabled) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Text(
                            text = stringResource(R.string.cache_cleaner_a11y_ready_badge),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            } else {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("cache_restricted_settings_card"),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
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
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = if (protection.isRestrictedSettingsRelevant) {
                                    Icons.Outlined.WarningAmber
                                } else {
                                    Icons.Outlined.AccessibilityNew
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                            Text(
                                text = stringResource(R.string.cache_cleaner_restricted_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        }
                        Text(
                            text = stringResource(R.string.cache_cleaner_restricted_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                        Text(
                            text = stringResource(R.string.cache_cleaner_a11y_bank_safety),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (protection.isRestrictedSettingsRelevant) {
                                OutlinedButton(
                                    onClick = onOpenSelfAppDetails,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("cache_open_self_info_button"),
                                ) {
                                    Text(
                                        text = stringResource(R.string.cache_cleaner_restricted_cta_app_info),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Button(
                                onClick = onOpenAccessibilitySettings,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("cache_open_a11y_button"),
                            ) {
                                Text(
                                    text = stringResource(R.string.cache_cleaner_restricted_cta_a11y),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Shizuku Card saat Mode Shizuku dipilih
        if (selectedMode == CacheCleanerMode.SHIZUKU_BATCH) {
            val shizuku = protection.shizukuStatus
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("cache_shizuku_card"),
                colors = CardDefaults.cardColors(
                    containerColor = if (shizuku.isReadyForPrivilegedScan) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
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
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Terminal,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = when (shizuku.connectionState) {
                                ShizukuConnectionState.READY ->
                                    stringResource(R.string.cache_cleaner_shizuku_ready)
                                ShizukuConnectionState.NOT_INSTALLED ->
                                    stringResource(R.string.explore_corpse_shizuku_not_installed)
                                ShizukuConnectionState.NOT_RUNNING ->
                                    stringResource(R.string.explore_corpse_shizuku_not_running)
                                ShizukuConnectionState.NEEDS_PERMISSION ->
                                    stringResource(R.string.explore_corpse_shizuku_denied)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    if (!shizuku.isReadyForPrivilegedScan) {
                        OutlinedButton(
                            onClick = onConnectShizuku,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("cache_connect_shizuku_button"),
                        ) {
                            Text(text = stringResource(R.string.cache_cleaner_shizuku_connect))
                        }
                    }
                }
            }
        }

        // Kartu Panduan OEM untuk Mode Universal
        if (selectedMode == CacheCleanerMode.UNIVERSAL_GUIDED) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("cache_oem_guide_card"),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ),
                shape = MaterialTheme.shapes.medium,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoFixHigh,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(
                                R.string.cache_cleaner_oem_guide_title,
                                oemGuide.oemFamily.displayBrand,
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Text(
                        text = stringResource(
                            R.string.cache_cleaner_oem_guide_steps,
                            oemGuide.step1StorageLabel,
                            oemGuide.step2ClearCacheLabel,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = oemGuide.extraTip,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
internal fun GuidedUniversalSessionCard(
    guided: GuidedCacheSession,
    oemGuide: OemCacheGuide,
    onOpenCurrentAppInfo: () -> Unit,
    onNextApp: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val active = guided.currentItem ?: return
    val isLast = guided.activeIndex >= guided.items.lastIndex

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("cache_guided_session_card"),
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
            Text(
                text = stringResource(
                    R.string.cache_cleaner_guided_header,
                    guided.activeIndex + 1,
                    guided.items.size,
                ),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
                text = active.appLabel,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
                text = stringResource(
                    R.string.cache_cleaner_guided_cache_and_steps,
                    LocaleFormatters.formatFileSizeDisplay(context, active.currentCacheBytes),
                    stringResource(
                        R.string.cache_cleaner_oem_guide_steps,
                        oemGuide.step1StorageLabel,
                        oemGuide.step2ClearCacheLabel,
                    ),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            if (guided.totalReclaimedBytes > 0L) {
                Text(
                    text = stringResource(
                        R.string.cache_cleaner_guided_reclaimed,
                        LocaleFormatters.formatFileSizeDisplay(context, guided.totalReclaimedBytes),
                    ),
                    style = MassVoidTextStyles.CapacityCaption,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onOpenCurrentAppInfo,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("cache_guided_open_info_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Launch,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(
                        text = stringResource(R.string.cache_cleaner_guided_open_app),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OutlinedButton(
                    onClick = { if (isLast) onFinish() else onNextApp() },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("cache_guided_next_button"),
                ) {
                    Text(
                        text = if (isLast) {
                            stringResource(R.string.cache_cleaner_guided_finish)
                        } else {
                            stringResource(R.string.cache_cleaner_guided_next)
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
internal fun BatchRunningBannerCard(
    batchState: BatchCleanSessionState,
    onStopBatch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("cache_batch_running_card"),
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
                Text(
                    text = stringResource(
                        R.string.cache_cleaner_batch_running_title,
                        batchState.completedCount.coerceAtMost(batchState.totalCount),
                        batchState.totalCount.coerceAtLeast(1),
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                )
                if (batchState.mode == CacheCleanerMode.ACCESSIBILITY_BATCH) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Text(
                            text = stringResource(
                                R.string.cache_cleaner_batch_timer,
                                batchState.remainingSecondsForCurrentApp,
                            ),
                            style = MassVoidTextStyles.CapacityCaption,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
            Text(
                text = batchState.currentStepLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            val progress = if (batchState.totalCount > 0) {
                (batchState.completedCount.toFloat() / batchState.totalCount.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = onStopBatch,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("cache_batch_stop_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.StopCircle,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.size(6.dp))
                Text(text = stringResource(R.string.cache_cleaner_batch_stop))
            }
        }
    }
}

@Composable
internal fun CacheCleanSummaryBannerCard(
    summary: CacheCleanSessionSummary,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("cache_session_summary_card"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
        ),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(R.string.cache_cleaner_summary_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Text(
                text = stringResource(
                    R.string.cache_cleaner_summary_desc,
                    summary.processedCount,
                    summary.clearedCount,
                    summary.timedOutCount,
                    LocaleFormatters.formatFileSizeDisplay(context, summary.reclaimedBytes),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}
