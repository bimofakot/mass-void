package com.massbim.massvoid.ui.screens.home

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.massbim.massvoid.R
import com.massbim.massvoid.core.util.LocaleFormatters
import com.massbim.massvoid.core.util.OemBatteryAdvice
import com.massbim.massvoid.core.util.OemBatteryDetector
import com.massbim.massvoid.core.util.StorageStatsSource
import com.massbim.massvoid.domain.scanner.CategoryBreakdown
import com.massbim.massvoid.domain.scanner.DetectedStorageVolume
import com.massbim.massvoid.domain.scanner.ScanPhase
import com.massbim.massvoid.domain.scanner.ScanProgressState
import com.massbim.massvoid.domain.scanner.SpaceAuditResult
import com.massbim.massvoid.ui.StorageDashboardUiState
import com.massbim.massvoid.ui.components.InAppFolderPickerSheet
import com.massbim.massvoid.ui.components.LiveScanProgressCard
import com.massbim.massvoid.ui.components.OemBatteryAdviceCard
import com.massbim.massvoid.ui.components.SkeletonShimmerCard
import com.massbim.massvoid.ui.components.StorageTreemapCard
import com.massbim.massvoid.ui.components.StorageVolumesCard
import com.massbim.massvoid.ui.components.TreemapCategoryDetailSheet
import com.massbim.massvoid.ui.components.rememberSharedShimmerProgress
import com.massbim.massvoid.ui.components.rememberStoragePermissionLauncher
import com.massbim.massvoid.ui.theme.LocalReduceMotion
import com.massbim.massvoid.ui.theme.MassVoidTextStyles
import java.io.File

@Composable
fun HomeScreen(
    uiState: StorageDashboardUiState,
    detectedVolumes: List<DetectedStorageVolume>,
    selectedVolumeId: String,
    scanProgress: ScanProgressState,
    auditResult: SpaceAuditResult?,
    oemBatteryAdvice: OemBatteryAdvice?,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onSelectVolume: (String) -> Unit,
    onStartSpaceAudit: (File?) -> Unit,
    onStartSpaceAuditSafUri: (Uri) -> Unit,
    onStopSpaceAudit: () -> Unit,
    onDismissOemAdvice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val permissionLauncher = rememberStoragePermissionLauncher {
        onRefresh()
    }
    var selectedCategoryForSheet by remember { mutableStateOf<CategoryBreakdown?>(null) }
    var showSafFallbackFolderPicker by remember { mutableStateOf(false) }

    val safVolumeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            onStartSpaceAuditSafUri(uri)
        }
    }

    LifecycleResumeEffect(Unit) {
        onRefresh()
        onPauseOrDispose { }
    }

    val isScanning = scanProgress.phase == ScanPhase.SCANNING
    val showVolumesCard = detectedVolumes.size > 1 || detectedVolumes.any { it.needsSafAccess }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val isWideLayout = maxWidth >= 600.dp
        val contentMaxWidth = if (isWideLayout) 1040.dp else 680.dp
        val horizontalPadding = if (isWideLayout) 24.dp else 16.dp

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = contentMaxWidth),
            contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "home_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.home_title),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.home_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    FilledTonalIconButton(
                        onClick = onRefresh,
                        enabled = !isRefreshing,
                        modifier = Modifier.testTag("home_refresh_button"),
                    ) {
                        if (isRefreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = stringResource(R.string.home_refresh_desc),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }

            when (uiState) {
                is StorageDashboardUiState.Loading -> {
                    item(key = "loading_shimmer_group") {
                        val sharedProgress = rememberSharedShimmerProgress()
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SkeletonShimmerCard(progressProvider = sharedProgress)
                            SkeletonShimmerCard(progressProvider = sharedProgress)
                        }
                    }
                }

                is StorageDashboardUiState.Error -> {
                    item(key = "error_card") {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                            ),
                            shape = MaterialTheme.shapes.large,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = uiState.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                                Button(
                                    onClick = onRefresh,
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text(text = stringResource(R.string.home_refresh_desc))
                                }
                            }
                        }
                    }
                }

                is StorageDashboardUiState.Ready -> {
                    val snapshot = uiState.snapshot
                    val summary = uiState.cleanupSummary

                    if (!snapshot.hasStoragePermission) {
                        item(key = "permission_banner") {
                            PermissionInvitationBanner(
                                onRequestPermission = { permissionLauncher.launch() },
                            )
                        }
                    }

                    val capacityCard: @Composable () -> Unit = {
                        StorageCapacityDashboardCard(
                            usedFormatted = LocaleFormatters.formatFileSizeDisplay(context, snapshot.usedBytes),
                            freeFormatted = LocaleFormatters.formatFileSizeDisplay(context, snapshot.freeBytes),
                            totalFormatted = LocaleFormatters.formatFileSizeDisplay(context, snapshot.totalBytes),
                            usedPercentage = LocaleFormatters.formatPercentageDisplay(snapshot.usedFraction),
                            usedFraction = snapshot.usedFraction,
                            hasPermission = snapshot.hasStoragePermission,
                            sourceLabel = when (snapshot.source) {
                                StorageStatsSource.STORAGE_STATS_MANAGER ->
                                    stringResource(R.string.home_storage_source_stats_mgr)
                                StorageStatsSource.STAT_FS ->
                                    stringResource(R.string.home_storage_source_statfs)
                            },
                            sourceTechDetail = when (snapshot.source) {
                                StorageStatsSource.STORAGE_STATS_MANAGER ->
                                    stringResource(R.string.home_storage_source_tech_stats_mgr)
                                StorageStatsSource.STAT_FS ->
                                    stringResource(R.string.home_storage_source_tech_statfs)
                            },
                        )
                    }
                    val auditBlock: @Composable () -> Unit = {
                        if (isScanning) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                LiveScanProgressCard(
                                    progress = scanProgress,
                                    onStopScan = onStopSpaceAudit,
                                )
                                if (scanProgress.filesScanned == 0) {
                                    SkeletonShimmerCard()
                                }
                            }
                        } else {
                            Button(
                                onClick = { onStartSpaceAudit(null) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                                    .testTag("home_start_audit_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Radar,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.size(8.dp))
                                Text(
                                    text = if (auditResult == null) {
                                        stringResource(R.string.home_audit_cta)
                                    } else {
                                        stringResource(R.string.home_audit_rescan_cta)
                                    },
                                )
                            }
                        }
                    }
                    val oemCard: (@Composable () -> Unit)? = oemBatteryAdvice?.let { advice ->
                        {
                            OemBatteryAdviceCard(
                                advice = advice,
                                onOpenBatterySettings = {
                                    val _ = runCatching {
                                        context.startActivity(
                                            OemBatteryDetector.buildBatterySettingsIntent(context),
                                        )
                                    }
                                },
                                onDismiss = onDismissOemAdvice,
                            )
                        }
                    }
                    val volumesCard: (@Composable () -> Unit)? = if (showVolumesCard) {
                        {
                            StorageVolumesCard(
                                volumes = detectedVolumes,
                                selectedVolumeId = selectedVolumeId,
                                onSelectVolume = { volume -> onSelectVolume(volume.id) },
                                onRequestSafAccess = {
                                    try {
                                        safVolumeLauncher.launch(null)
                                    } catch (_: ActivityNotFoundException) {
                                        showSafFallbackFolderPicker = true
                                    }
                                },
                            )
                        }
                    } else {
                        null
                    }
                    val historyCard: @Composable () -> Unit = {
                        CleanupHistorySummaryCard(
                            reclaimedFormatted = LocaleFormatters.formatFileSizeDisplay(
                                context,
                                summary.totalReclaimedBytes,
                            ),
                            sessionCount = summary.sessionCount,
                        )
                    }
                    val appStorageCard: @Composable () -> Unit = {
                        AppStorageUsageCard(
                            allocatedFormatted = LocaleFormatters.formatFileSizeDisplay(
                                context,
                                snapshot.appPrivateBlockBytes,
                            ),
                            logicalFormatted = LocaleFormatters.formatFileSizeDisplay(
                                context,
                                snapshot.appPrivateLogicalBytes,
                            ),
                            fileCount = snapshot.appPrivateFileCount,
                            startExpanded = snapshot.hasStoragePermission,
                        )
                    }

                    if (isWideLayout) {
                        item(key = "home_wide_overview_grid") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1.1f),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    capacityCard()
                                    auditBlock()
                                    oemCard?.invoke()
                                }
                                Column(
                                    modifier = Modifier.weight(0.9f),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    historyCard()
                                    appStorageCard()
                                    volumesCard?.invoke()
                                }
                            }
                        }
                    } else {
                        item(key = "capacity_dashboard") { capacityCard() }
                        item(key = "audit_action_or_progress") { auditBlock() }
                        if (oemCard != null) {
                            item(key = "oem_battery_advice") { oemCard() }
                        }
                        if (volumesCard != null) {
                            item(key = "detected_volumes") { volumesCard() }
                        }
                    }

                    if (auditResult != null && !isScanning) {
                        item(key = "space_treemap") {
                            StorageTreemapCard(
                                auditResult = auditResult,
                                onSelectCategory = { selectedCategoryForSheet = it },
                            )
                        }
                    }

                    if (!isWideLayout) {
                        item(key = "cleanup_history_summary") { historyCard() }
                        item(key = "app_storage_stat") { appStorageCard() }
                    }
                }
            }
        }
    }

    selectedCategoryForSheet?.let { category ->
        TreemapCategoryDetailSheet(
            category = category,
            onDismiss = { selectedCategoryForSheet = null },
        )
    }

    if (showSafFallbackFolderPicker) {
        InAppFolderPickerSheet(
            onSelectFolder = { selectedDir ->
                showSafFallbackFolderPicker = false
                onStartSpaceAudit(selectedDir)
            },
            onDismiss = { showSafFallbackFolderPicker = false },
        )
    }
}

@Composable
private fun PermissionInvitationBanner(
    onRequestPermission: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_permission_banner"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
        ),
        shape = MaterialTheme.shapes.large,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primary,
                shape = CircleShape,
                modifier = Modifier.size(34.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.FolderOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.home_perm_banner_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text(
                    text = stringResource(R.string.home_perm_banner_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Button(
                onClick = onRequestPermission,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("home_permission_banner_button"),
            ) {
                Text(text = stringResource(R.string.home_perm_banner_action))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StorageCapacityDashboardCard(
    usedFormatted: String,
    freeFormatted: String,
    totalFormatted: String,
    usedPercentage: String,
    usedFraction: Float,
    hasPermission: Boolean,
    sourceLabel: String,
    sourceTechDetail: String,
) {
    val reduceMotion = LocalReduceMotion.current
    var showTechDetail by remember { mutableStateOf(false) }
    val animatedFractionState = animateFloatAsState(
        targetValue = usedFraction,
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "storage_bar_progress",
    )
    val barFillColor = MaterialTheme.colorScheme.primary

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = if (hasPermission) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    shape = MaterialTheme.shapes.small,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (hasPermission) {
                                Icons.Outlined.CheckCircle
                            } else {
                                Icons.Outlined.Storage
                            },
                            contentDescription = null,
                            tint = if (hasPermission) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = if (hasPermission) {
                                stringResource(R.string.home_perm_granted_badge)
                            } else {
                                stringResource(R.string.home_perm_limited_badge)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (hasPermission) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }

                Text(
                    text = usedPercentage,
                    style = MassVoidTextStyles.CapacityMetric,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Column(
                modifier = Modifier.semantics(mergeDescendants = true) {},
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.home_storage_used_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = usedFormatted,
                    style = MassVoidTextStyles.CapacityHero,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .drawBehind {
                        val fraction = animatedFractionState.value.coerceIn(0.02f, 1f)
                        val radius = size.height / 2f
                        drawRoundRect(
                            color = barFillColor,
                            size = Size(width = size.width * fraction, height = size.height),
                            cornerRadius = CornerRadius(radius, radius),
                        )
                    },
            )

            FlexBox(
                modifier = Modifier.fillMaxWidth(),
                config = {
                    wrap(FlexWrap.Wrap)
                    gap(10.dp)
                },
            ) {
                MetricMiniBlock(
                    label = stringResource(R.string.home_storage_free_label),
                    value = freeFormatted,
                    accentColor = MaterialTheme.colorScheme.secondary,
                )
                MetricMiniBlock(
                    label = stringResource(R.string.home_storage_total_label),
                    value = totalFormatted,
                    accentColor = MaterialTheme.colorScheme.primary,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = sourceLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = { showTechDetail = !showTechDetail },
                    modifier = Modifier.testTag("home_storage_info_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = stringResource(R.string.home_storage_info_desc),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            AnimatedVisibility(
                visible = showTechDetail,
                enter = if (reduceMotion) EnterTransition.None else fadeIn() + expandVertically(),
                exit = if (reduceMotion) ExitTransition.None else fadeOut() + shrinkVertically(),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(
                        text = sourceTechDetail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricMiniBlock(
    label: String,
    value: String,
    accentColor: Color,
) {
    Surface(
        modifier = Modifier.semantics(mergeDescendants = true) {},
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(accentColor),
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = value,
                    style = MassVoidTextStyles.CapacityMetric,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun AppStorageUsageCard(
    allocatedFormatted: String,
    logicalFormatted: String,
    fileCount: Int,
    startExpanded: Boolean,
) {
    val reduceMotion = LocalReduceMotion.current
    var showDetails by remember(startExpanded) { mutableStateOf(startExpanded) }
    var showTechInfo by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.size(34.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.SdStorage,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.home_disk_block_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (showDetails) {
                            stringResource(R.string.home_disk_block_desc)
                        } else {
                            allocatedFormatted
                        },
                        style = if (showDetails) {
                            MaterialTheme.typography.bodySmall
                        } else {
                            MassVoidTextStyles.CapacityCaption
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = {
                        if (showDetails && showTechInfo) {
                            showTechInfo = false
                            if (!startExpanded) showDetails = false
                        } else if (!showDetails) {
                            showDetails = true
                        } else {
                            showTechInfo = true
                        }
                    },
                    modifier = Modifier.testTag("home_app_storage_info_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = stringResource(R.string.home_disk_block_info_desc),
                        tint = if (showTechInfo) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            AnimatedVisibility(
                visible = showDetails,
                enter = if (reduceMotion) EnterTransition.None else fadeIn() + expandVertically(),
                exit = if (reduceMotion) ExitTransition.None else fadeOut() + shrinkVertically(),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlexBox(
                        modifier = Modifier.fillMaxWidth(),
                        config = {
                            wrap(FlexWrap.Wrap)
                            gap(10.dp)
                        },
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            shape = MaterialTheme.shapes.medium,
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.home_disk_block_allocated),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = allocatedFormatted,
                                    style = MassVoidTextStyles.CapacityMetric,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            shape = MaterialTheme.shapes.medium,
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = stringResource(
                                        R.string.home_disk_block_logical_count,
                                        fileCount,
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = logicalFormatted,
                                    style = MassVoidTextStyles.CapacityMetric,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = showTechInfo,
                        enter = if (reduceMotion) EnterTransition.None else fadeIn() + expandVertically(),
                        exit = if (reduceMotion) ExitTransition.None else fadeOut() + shrinkVertically(),
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            shape = MaterialTheme.shapes.small,
                        ) {
                            Text(
                                text = stringResource(R.string.home_disk_block_tech_detail),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CleanupHistorySummaryCard(
    reclaimedFormatted: String,
    sessionCount: Int,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        shape = MaterialTheme.shapes.large,
    ) {
        if (sessionCount == 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.size(34.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.home_reclaimed_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.home_reclaimed_empty_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.size(34.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.home_reclaimed_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Text(
                    text = reclaimedFormatted,
                    style = MassVoidTextStyles.CapacityHero,
                    color = MaterialTheme.colorScheme.secondary,
                )
                Text(
                    text = stringResource(R.string.home_reclaimed_sessions, sessionCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
