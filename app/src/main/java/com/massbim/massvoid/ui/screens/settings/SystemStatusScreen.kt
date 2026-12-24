package com.massbim.massvoid.ui.screens.settings

import android.Manifest
import android.content.ActivityNotFoundException
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.BatterySaver
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.QueryStats
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.massbim.massvoid.MassVoidApp
import com.massbim.massvoid.R
import com.massbim.massvoid.domain.status.SystemCapabilityCheck
import com.massbim.massvoid.domain.status.SystemCheckAction
import com.massbim.massvoid.domain.status.SystemCheckId
import com.massbim.massvoid.domain.status.SystemCheckStatus
import com.massbim.massvoid.domain.status.SystemStatusInspector
import com.massbim.massvoid.domain.status.SystemStatusSnapshot
import com.massbim.massvoid.ui.components.PermissionPermanentDenialDialog
import com.massbim.massvoid.ui.components.findActivity

@Composable
fun SystemStatusScreen(
    snapshot: SystemStatusSnapshot?,
    onNavigateBack: () -> Unit,
    onRefresh: () -> Unit,
    onConnectShizuku: () -> Unit,
    onSettingsIntentFailed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var notifPromptAttempted by rememberSaveable { mutableStateOf(false) }
    var showNotifPermanentDialog by rememberSaveable { mutableStateOf(false) }

    BackHandler(onBack = onNavigateBack)

    LifecycleResumeEffect(Unit) {
        onRefresh()
        onPauseOrDispose { }
    }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!granted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val activity = context.findActivity()
            val permanentlyDenied = activity != null && notifPromptAttempted &&
                !ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    Manifest.permission.POST_NOTIFICATIONS,
                )
            if (permanentlyDenied) {
                showNotifPermanentDialog = true
            }
        }
        onRefresh()
    }

    if (showNotifPermanentDialog) {
        PermissionPermanentDenialDialog(
            title = stringResource(R.string.notif_permission_permanent_title),
            body = stringResource(R.string.notif_permission_permanent_body),
            openSettingsTestTag = "sys_status_notif_open_settings_button",
            dismissTestTag = "sys_status_notif_later_button",
            onOpenSettings = {
                showNotifPermanentDialog = false
                if (!SystemStatusInspector.openNotificationSettings(context)) {
                    onSettingsIntentFailed()
                }
            },
            onDismiss = { showNotifPermanentDialog = false },
        )
    }

    val dispatchAction: (SystemCheckAction) -> Unit = { action ->
        val handled = when (action) {
            SystemCheckAction.OPEN_STORAGE_ACCESS ->
                SystemStatusInspector.openStoragePermissionSettings(context)
            SystemCheckAction.OPEN_USAGE_ACCESS ->
                SystemStatusInspector.openUsageAccessSettings(context)
            SystemCheckAction.OPEN_ACCESSIBILITY ->
                SystemStatusInspector.openAccessibilitySettings(context)
            SystemCheckAction.DISABLE_ACCESSIBILITY -> {
                val coordinator = (context.applicationContext as? MassVoidApp)?.batchCacheCleanCoordinator
                val disabled = coordinator?.requestAutoDisableAccessibility() == true
                if (disabled) {
                    android.widget.Toast.makeText(
                        context,
                        context.getString(R.string.sys_check_a11y_disabled_snackbar),
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                    onRefresh()
                    true
                } else {
                    SystemStatusInspector.openAccessibilitySettings(context)
                }
            }
            SystemCheckAction.OPEN_APP_INFO ->
                SystemStatusInspector.openAppDetailsSettings(context)
            SystemCheckAction.REQUEST_NOTIFICATIONS -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notifPromptAttempted = true
                    try {
                        notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        true
                    } catch (_: ActivityNotFoundException) {
                        SystemStatusInspector.openNotificationSettings(context)
                    } catch (_: SecurityException) {
                        SystemStatusInspector.openNotificationSettings(context)
                    }
                } else {
                    SystemStatusInspector.openNotificationSettings(context)
                }
            }
            SystemCheckAction.OPEN_NOTIFICATION_SETTINGS ->
                SystemStatusInspector.openNotificationSettings(context)
            SystemCheckAction.OPEN_INSTALL_UNKNOWN_APPS ->
                SystemStatusInspector.openInstallUnknownAppsSettings(context)
            SystemCheckAction.OPEN_BATTERY_SETTINGS ->
                SystemStatusInspector.openBatterySettings(context)
            SystemCheckAction.CONNECT_OR_OPEN_SHIZUKU -> {
                onConnectShizuku()
                true
            }
            SystemCheckAction.NONE -> true
        }
        if (!handled) {
            onSettingsIntentFailed()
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
            item(key = "sys_status_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("sys_status_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.sys_status_back_desc),
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.sys_status_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.sys_status_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier.testTag("sys_status_refresh_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = stringResource(R.string.sys_status_refresh_desc),
                        )
                    }
                }
            }

            if (snapshot != null) {
                item(key = "sys_status_device_card") {
                    DeviceOverviewCard(snapshot = snapshot)
                }

                items(
                    items = snapshot.checks,
                    key = { it.id.name },
                ) { check ->
                    SystemCheckCard(
                        check = check,
                        snapshot = snapshot,
                        onInvokeAction = dispatchAction,
                    )
                }

                item(key = "sys_status_workmanager_card") {
                    BackgroundWorkCard(snapshot = snapshot)
                }
            }
        }
    }
}

@Composable
private fun DeviceOverviewCard(snapshot: SystemStatusSnapshot) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .testTag("sys_status_device_card"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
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
                        imageVector = Icons.Outlined.PhoneAndroid,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier
                            .padding(10.dp)
                            .size(22.dp),
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = snapshot.deviceModel,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(
                            R.string.sys_status_android_sdk,
                            snapshot.androidVersionRelease,
                            snapshot.androidSdkInt,
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            FlexBox(
                modifier = Modifier.fillMaxWidth(),
                config = {
                    wrap(FlexWrap.Wrap)
                    gap(8.dp)
                },
            ) {
                StatusTagPill(
                    text = snapshot.oemFamily.displayBrand,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                if (snapshot.isAdvancedProtectionEnabled) {
                    StatusTagPill(
                        text = stringResource(R.string.sys_status_badge_adv_protection),
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
                if (snapshot.isPowerSaveActive) {
                    StatusTagPill(
                        text = stringResource(R.string.sys_status_badge_power_save),
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        }
    }
}

@Composable
private fun SystemCheckCard(
    check: SystemCapabilityCheck,
    snapshot: SystemStatusSnapshot,
    onInvokeAction: (SystemCheckAction) -> Unit,
) {
    val icon: ImageVector
    val title: String
    val desc: String
    when (check.id) {
        SystemCheckId.STORAGE_ALL_FILES -> {
            icon = Icons.Outlined.FolderOpen
            title = stringResource(R.string.sys_check_storage_title)
            desc = if (check.status == SystemCheckStatus.GRANTED) {
                stringResource(R.string.sys_check_storage_ok)
            } else {
                stringResource(R.string.sys_check_storage_missing)
            }
        }
        SystemCheckId.USAGE_ACCESS -> {
            icon = Icons.Outlined.QueryStats
            title = stringResource(R.string.sys_check_usage_title)
            desc = if (check.status == SystemCheckStatus.GRANTED) {
                stringResource(R.string.sys_check_usage_ok)
            } else {
                stringResource(R.string.sys_check_usage_missing)
            }
        }
        SystemCheckId.ACCESSIBILITY_SERVICE -> {
            icon = Icons.Outlined.AccessibilityNew
            title = stringResource(R.string.sys_check_a11y_title)
            desc = when {
                snapshot.isAdvancedProtectionEnabled -> stringResource(R.string.sys_check_a11y_adv_prot)
                check.status == SystemCheckStatus.GRANTED -> stringResource(R.string.sys_check_a11y_ok)
                snapshot.isRestrictedSettingsRelevant -> stringResource(R.string.sys_check_a11y_restricted)
                else -> stringResource(R.string.sys_check_a11y_inactive)
            }
        }
        SystemCheckId.NOTIFICATIONS -> {
            icon = Icons.Outlined.NotificationsActive
            title = stringResource(R.string.sys_check_notif_title)
            desc = if (check.status == SystemCheckStatus.GRANTED) {
                stringResource(R.string.sys_check_notif_ok)
            } else {
                stringResource(R.string.sys_check_notif_inactive)
            }
        }
        SystemCheckId.INSTALL_UNKNOWN_APPS -> {
            icon = Icons.Outlined.SystemUpdate
            title = stringResource(R.string.sys_check_install_title)
            desc = if (check.status == SystemCheckStatus.GRANTED) {
                stringResource(R.string.sys_check_install_ok)
            } else {
                stringResource(R.string.sys_check_install_inactive)
            }
        }
        SystemCheckId.SHIZUKU_BRIDGE -> {
            icon = Icons.Outlined.Terminal
            title = stringResource(R.string.sys_check_shizuku_title)
            desc = when (check.detailArg) {
                "READY" -> stringResource(R.string.sys_check_shizuku_ready)
                "NEEDS_PERMISSION" -> stringResource(R.string.sys_check_shizuku_needs_perm)
                "NOT_RUNNING" -> stringResource(R.string.sys_check_shizuku_not_running)
                else -> stringResource(R.string.sys_check_shizuku_not_installed)
            }
        }
        SystemCheckId.BATTERY_OPTIMIZATION -> {
            icon = Icons.Outlined.BatterySaver
            title = stringResource(R.string.sys_check_battery_title)
            desc = when {
                snapshot.isPowerSaveActive -> stringResource(R.string.sys_check_battery_powersave)
                check.status == SystemCheckStatus.GRANTED -> stringResource(R.string.sys_check_battery_unrestricted)
                else -> stringResource(R.string.sys_check_battery_optimized, snapshot.oemFamily.displayBrand)
            }
        }
    }

    val (badgeLabel, badgeContainer, badgeContent) = when (check.status) {
        SystemCheckStatus.GRANTED -> Triple(
            stringResource(R.string.sys_status_pill_granted),
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
        )
        SystemCheckStatus.OPTIONAL_INACTIVE -> Triple(
            stringResource(R.string.sys_status_pill_optional),
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SystemCheckStatus.MISSING -> Triple(
            stringResource(R.string.sys_status_pill_missing),
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
        )
        SystemCheckStatus.RESTRICTED_OS -> Triple(
            stringResource(R.string.sys_status_pill_restricted),
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
        )
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sys_check_card_${check.id.name}"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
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
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = badgeContainer,
                    shape = MaterialTheme.shapes.small,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = badgeContent,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(20.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    StatusTagPill(
                        text = badgeLabel,
                        containerColor = badgeContainer,
                        contentColor = badgeContent,
                    )
                }
            }

            Text(
                text = desc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (check.id == SystemCheckId.ACCESSIBILITY_SERVICE && !snapshot.isAdvancedProtectionEnabled) {
                Text(
                    text = stringResource(R.string.sys_check_a11y_bank_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
            if (check.id == SystemCheckId.NOTIFICATIONS &&
                check.status != SystemCheckStatus.GRANTED &&
                snapshot.androidSdkInt >= Build.VERSION_CODES.TIRAMISU
            ) {
                Text(
                    text = stringResource(R.string.sys_check_notif_blocked_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (check.id == SystemCheckId.SHIZUKU_BRIDGE) {
                val stateLabelRes = when (check.detailArg) {
                    "READY" -> R.string.sys_check_shizuku_state_ready
                    "NEEDS_PERMISSION" -> R.string.sys_check_shizuku_state_needs_perm
                    "NOT_RUNNING" -> R.string.sys_check_shizuku_state_not_running
                    else -> R.string.sys_check_shizuku_state_not_installed
                }
                Text(
                    text = stringResource(stateLabelRes),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            if (check.primaryAction != SystemCheckAction.NONE || check.secondaryAction != null) {
                FlexBox(
                    modifier = Modifier.fillMaxWidth(),
                    config = {
                        wrap(FlexWrap.Wrap)
                        gap(8.dp)
                    },
                ) {
                    if (check.primaryAction != SystemCheckAction.NONE) {
                        Button(
                            onClick = { onInvokeAction(check.primaryAction) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("sys_check_action_${check.id.name}"),
                        ) {
                            Text(text = actionLabelFor(check.primaryAction, check.status))
                        }
                    }
                    check.secondaryAction?.let { sec ->
                        OutlinedButton(
                            onClick = { onInvokeAction(sec) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("sys_check_secondary_${check.id.name}"),
                        ) {
                            Text(text = actionLabelFor(sec, check.status))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BackgroundWorkCard(snapshot: SystemStatusSnapshot) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .testTag("sys_status_workmanager_card"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = stringResource(R.string.sys_status_work_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = stringResource(
                    R.string.sys_status_work_trash_row,
                    snapshot.trashPurgeIntervalHours,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val reminderSummary = if (snapshot.auditReminderIntervalDays > 0) {
                if (snapshot.isAuditReminderScheduled) {
                    stringResource(
                        R.string.sys_status_work_reminder_active,
                        snapshot.auditReminderIntervalDays,
                    )
                } else {
                    stringResource(
                        R.string.sys_status_work_reminder_pending,
                        snapshot.auditReminderIntervalDays,
                    )
                }
            } else {
                stringResource(R.string.sys_status_work_reminder_off)
            }
            Text(
                text = reminderSummary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Security,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(R.string.sys_status_work_privacy_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }
    }
}

@Composable
private fun StatusTagPill(
    text: String,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
) {
    Surface(
        color = containerColor,
        shape = MaterialTheme.shapes.extraSmall,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun actionLabelFor(
    action: SystemCheckAction,
    status: SystemCheckStatus,
): String = when (action) {
    SystemCheckAction.OPEN_STORAGE_ACCESS -> stringResource(R.string.sys_action_grant_storage)
    SystemCheckAction.OPEN_USAGE_ACCESS -> if (status == SystemCheckStatus.GRANTED) {
        stringResource(R.string.sys_action_open_settings)
    } else {
        stringResource(R.string.sys_action_grant_usage)
    }
    SystemCheckAction.OPEN_ACCESSIBILITY -> if (status == SystemCheckStatus.GRANTED) {
        stringResource(R.string.sys_action_open_settings)
    } else {
        stringResource(R.string.sys_action_enable_a11y)
    }
    SystemCheckAction.DISABLE_ACCESSIBILITY -> stringResource(R.string.sys_action_disable_a11y)
    SystemCheckAction.OPEN_APP_INFO -> stringResource(R.string.sys_action_open_app_info)
    SystemCheckAction.REQUEST_NOTIFICATIONS -> stringResource(R.string.sys_action_enable_notif)
    SystemCheckAction.OPEN_NOTIFICATION_SETTINGS -> stringResource(R.string.sys_action_open_notif_settings)
    SystemCheckAction.OPEN_INSTALL_UNKNOWN_APPS -> stringResource(R.string.sys_action_open_install_perm)
    SystemCheckAction.OPEN_BATTERY_SETTINGS -> stringResource(R.string.sys_action_open_battery)
    SystemCheckAction.CONNECT_OR_OPEN_SHIZUKU -> if (status == SystemCheckStatus.GRANTED) {
        stringResource(R.string.sys_action_shizuku_connected)
    } else {
        stringResource(R.string.sys_action_connect_shizuku)
    }
    SystemCheckAction.NONE -> ""
}
