package com.massbim.massvoid.ui.screens.settings

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import com.massbim.massvoid.BuildConfig
import com.massbim.massvoid.R
import com.massbim.massvoid.data.preferences.UserPreferencesState
import com.massbim.massvoid.domain.status.SystemStatusInspector
import com.massbim.massvoid.domain.update.ManualUpdateCheckStatus
import com.massbim.massvoid.ui.components.PermissionPermanentDenialDialog
import com.massbim.massvoid.ui.components.findActivity
import com.massbim.massvoid.ui.theme.ThemeMode

private const val REPOSITORY_URL = "https://github.com/bimofakot/mass-void"
private const val SUPPORT_EMAIL = "bimo@massbim.my.id"

@Composable
fun SettingsScreen(
    preferences: UserPreferencesState,
    whitelistCount: Int,
    manualUpdateCheckStatus: ManualUpdateCheckStatus,
    onCheckForUpdates: () -> Unit,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onSelectTrashRetentionDays: (Int) -> Unit,
    onSelectAuditReminderDays: (Int) -> Unit,
    onAuditReminderNeedsNotificationPermission: () -> Unit,
    onOpenWhitelist: () -> Unit,
    onOpenSystemStatus: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val isDynamicColorSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    var showBugReportSheet by rememberSaveable { mutableStateOf(false) }
    var notifPromptAttempted by rememberSaveable { mutableStateOf(false) }
    var showNotifPermanentDialog by rememberSaveable { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!granted) {
            onAuditReminderNeedsNotificationPermission()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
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
        }
    }

    if (showNotifPermanentDialog) {
        PermissionPermanentDenialDialog(
            title = stringResource(R.string.notif_permission_permanent_title),
            body = stringResource(R.string.notif_permission_permanent_body),
            openSettingsTestTag = "settings_notif_open_settings_button",
            dismissTestTag = "settings_notif_later_button",
            onOpenSettings = {
                showNotifPermanentDialog = false
                if (!SystemStatusInspector.openNotificationSettings(context)) {
                    onAuditReminderNeedsNotificationPermission()
                }
            },
            onDismiss = { showNotifPermanentDialog = false },
        )
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val isWideLayout = maxWidth >= 600.dp
        val contentMaxWidth = if (isWideLayout) 1040.dp else 680.dp
        val horizontalPadding = if (isWideLayout) 24.dp else 20.dp

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = contentMaxWidth),
            contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val whitelistCard: @Composable () -> Unit = {
                SettingsNavCard(
                    title = stringResource(R.string.settings_whitelist_title),
                    description = if (whitelistCount == 0) {
                        stringResource(R.string.settings_whitelist_desc_empty)
                    } else {
                        stringResource(R.string.settings_whitelist_desc_count, whitelistCount)
                    },
                    openDescription = stringResource(R.string.settings_whitelist_open_desc),
                    icon = Icons.Outlined.Shield,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                    testTag = "settings_whitelist_card",
                    onClick = onOpenWhitelist,
                )
            }
            val systemStatusCard: @Composable () -> Unit = {
                SettingsNavCard(
                    title = stringResource(R.string.settings_system_status_title),
                    description = stringResource(R.string.settings_system_status_desc),
                    openDescription = stringResource(R.string.settings_system_status_open_desc),
                    icon = Icons.Outlined.VerifiedUser,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                    testTag = "settings_system_status_card",
                    onClick = onOpenSystemStatus,
                )
            }

            item(key = "settings_header") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.settings_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (isWideLayout) {
                item(key = "settings_nav_grid") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(modifier = Modifier.weight(1f)) { whitelistCard() }
                        Box(modifier = Modifier.weight(1f)) { systemStatusCard() }
                    }
                }
            } else {
                item(key = "settings_whitelist") { whitelistCard() }
                item(key = "settings_system_status") { systemStatusCard() }
            }

            val trashRetentionCard: @Composable () -> Unit = {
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
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_section_trash_retention),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.settings_trash_retention_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlexBox(
                            modifier = Modifier.fillMaxWidth(),
                            config = {
                                wrap(FlexWrap.Wrap)
                                gap(8.dp)
                            },
                        ) {
                            for (days in listOf(7, 14, 30)) {
                                val label = if (days == 14) {
                                    stringResource(R.string.settings_trash_retention_days_default, days)
                                } else {
                                    stringResource(R.string.settings_trash_retention_days, days)
                                }
                                ThemeModeChip(
                                    label = label,
                                    selected = preferences.trashRetentionDays == days,
                                    onClick = { onSelectTrashRetentionDays(days) },
                                    modifier = Modifier.testTag("settings_trash_retention_$days"),
                                )
                            }
                        }
                    }
                }
            }

            val auditReminderCard: @Composable () -> Unit = {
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
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.NotificationsActive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = stringResource(R.string.settings_section_audit_reminder),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Text(
                            text = stringResource(R.string.settings_audit_reminder_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlexBox(
                            modifier = Modifier.fillMaxWidth(),
                            config = {
                                wrap(FlexWrap.Wrap)
                                gap(8.dp)
                            },
                        ) {
                            val reminderOptions = listOf(
                                0 to stringResource(R.string.settings_audit_reminder_off),
                                7 to stringResource(R.string.settings_audit_reminder_weekly),
                                14 to stringResource(R.string.settings_audit_reminder_biweekly),
                            )
                            for ((days, label) in reminderOptions) {
                                ThemeModeChip(
                                    label = label,
                                    selected = preferences.auditReminderIntervalDays == days,
                                    onClick = {
                                        onSelectAuditReminderDays(days)
                                        if (days > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            val granted = ContextCompat.checkSelfPermission(
                                                context,
                                                Manifest.permission.POST_NOTIFICATIONS,
                                            ) == PackageManager.PERMISSION_GRANTED
                                            if (!granted) {
                                                notifPromptAttempted = true
                                                try {
                                                    notificationPermissionLauncher.launch(
                                                        Manifest.permission.POST_NOTIFICATIONS,
                                                    )
                                                } catch (_: ActivityNotFoundException) {
                                                    showNotifPermanentDialog = true
                                                    onAuditReminderNeedsNotificationPermission()
                                                } catch (_: SecurityException) {
                                                    showNotifPermanentDialog = true
                                                    onAuditReminderNeedsNotificationPermission()
                                                }
                                            }
                                        }
                                    },
                                    modifier = Modifier.testTag("settings_audit_reminder_$days"),
                                )
                            }
                        }
                    }
                }
            }

            val appearanceCard: @Composable () -> Unit = {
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
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_section_appearance),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.settings_theme_mode_label),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            FlexBox(
                                modifier = Modifier.fillMaxWidth(),
                                config = {
                                    wrap(FlexWrap.Wrap)
                                    gap(8.dp)
                                },
                            ) {
                                ThemeModeChip(
                                    label = stringResource(R.string.settings_theme_system),
                                    selected = preferences.themeMode == ThemeMode.SYSTEM,
                                    onClick = { onSelectThemeMode(ThemeMode.SYSTEM) },
                                    modifier = Modifier.testTag("theme_mode_system"),
                                )
                                ThemeModeChip(
                                    label = stringResource(R.string.settings_theme_light),
                                    selected = preferences.themeMode == ThemeMode.LIGHT,
                                    onClick = { onSelectThemeMode(ThemeMode.LIGHT) },
                                    modifier = Modifier.testTag("theme_mode_light"),
                                )
                                ThemeModeChip(
                                    label = stringResource(R.string.settings_theme_dark),
                                    selected = preferences.themeMode == ThemeMode.DARK,
                                    onClick = { onSelectThemeMode(ThemeMode.DARK) },
                                    modifier = Modifier.testTag("theme_mode_dark"),
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_dynamic_color_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = if (isDynamicColorSupported) {
                                        stringResource(R.string.settings_dynamic_color_desc)
                                    } else {
                                        stringResource(R.string.settings_dynamic_color_unsupported)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = isDynamicColorSupported && preferences.dynamicColorEnabled,
                                onCheckedChange = onToggleDynamicColor,
                                enabled = isDynamicColorSupported,
                                modifier = Modifier.testTag("dynamic_color_switch"),
                            )
                        }
                    }
                }
            }

            val aboutCard: @Composable () -> Unit = {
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
                                    imageVector = Icons.Outlined.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier
                                        .padding(10.dp)
                                        .size(22.dp),
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(R.string.settings_section_about),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(
                                        R.string.settings_version_badge,
                                        BuildConfig.VERSION_NAME,
                                        BuildConfig.VERSION_CODE,
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }

                        Text(
                            text = stringResource(R.string.settings_dev_info),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        AboutMetaRow(
                            label = stringResource(R.string.settings_about_package_label),
                            value = BuildConfig.APPLICATION_ID,
                        )
                        AboutMetaRow(
                            label = stringResource(R.string.settings_about_license_label),
                            value = stringResource(R.string.settings_about_license_value),
                        )
                        AboutMetaRow(
                            label = stringResource(R.string.settings_about_privacy_label),
                            value = stringResource(R.string.settings_about_privacy_value),
                        )

                        Surface(
                            onClick = onCheckForUpdates,
                            enabled = manualUpdateCheckStatus !is ManualUpdateCheckStatus.Checking,
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics(mergeDescendants = true) {}
                                .testTag("settings_check_update_button"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (manualUpdateCheckStatus is ManualUpdateCheckStatus.Checking) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(22.dp),
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Outlined.SystemUpdate,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.settings_check_update_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    val statusText = when (manualUpdateCheckStatus) {
                                        is ManualUpdateCheckStatus.Idle -> stringResource(
                                            R.string.settings_check_update_idle,
                                            BuildConfig.VERSION_NAME,
                                        )
                                        is ManualUpdateCheckStatus.Checking -> stringResource(
                                            R.string.settings_check_update_checking,
                                        )
                                        is ManualUpdateCheckStatus.UpToDate -> stringResource(
                                            R.string.settings_check_update_uptodate,
                                            BuildConfig.VERSION_NAME,
                                        )
                                        is ManualUpdateCheckStatus.UpdateAvailable -> stringResource(
                                            R.string.settings_check_update_available,
                                            manualUpdateCheckStatus.versionTag,
                                        )
                                        is ManualUpdateCheckStatus.Error -> stringResource(
                                            R.string.settings_check_update_offline,
                                            manualUpdateCheckStatus.message,
                                        )
                                    }
                                    Text(
                                        text = statusText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (manualUpdateCheckStatus is ManualUpdateCheckStatus.Error) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Outlined.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        Surface(
                            onClick = { showBugReportSheet = true },
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics(mergeDescendants = true) {}
                                .testTag("settings_bug_report_button"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.BugReport,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.settings_bug_report_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = stringResource(R.string.settings_bug_report_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Outlined.ChevronRight,
                                    contentDescription = stringResource(R.string.settings_bug_report_open_desc),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        Button(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(
                                    ClipData.newPlainText(
                                        context.getString(R.string.settings_email_clipboard_label),
                                        SUPPORT_EMAIL,
                                    ),
                                )
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.settings_email_copied),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_copy_email_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(text = stringResource(R.string.settings_email_action))
                        }

                        OutlinedButton(
                            onClick = {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(REPOSITORY_URL))
                                try {
                                    context.startActivity(intent)
                                } catch (_: ActivityNotFoundException) {
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.settings_github_unavailable),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("settings_open_github_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(text = stringResource(R.string.settings_github_action))
                        }
                    }
                }
            }
            val bankSafetyCard: @Composable () -> Unit = {
                BankSafetyInfoCard(onOpenSystemStatus = onOpenSystemStatus)
            }
            if (isWideLayout) {
                item(key = "settings_preferences_grid") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            trashRetentionCard()
                            appearanceCard()
                            bankSafetyCard()
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            auditReminderCard()
                            aboutCard()
                        }
                    }
                }
            } else {
                item(key = "settings_trash_retention") { trashRetentionCard() }
                item(key = "settings_audit_reminder") { auditReminderCard() }
                item(key = "settings_bank_safety") { bankSafetyCard() }
                item(key = "settings_appearance") { appearanceCard() }
                item(key = "settings_about") { aboutCard() }
            }
        }
    }

    if (showBugReportSheet) {
        BugReportSheet(
            onDismiss = { showBugReportSheet = false },
        )
    }
}

@Composable
private fun ThemeModeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text = label) },
        leadingIcon = if (selected) {
            {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
        } else {
            null
        },
        modifier = modifier,
    )
}

@Composable
private fun SettingsNavCard(
    title: String,
    description: String,
    openDescription: String,
    icon: ImageVector,
    containerColor: Color,
    iconTint: Color,
    testTag: String,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .testTag(testTag),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        shape = MaterialTheme.shapes.large,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                color = containerColor,
                shape = MaterialTheme.shapes.small,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier
                        .padding(10.dp)
                        .size(22.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = openDescription,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun BankSafetyInfoCard(
    onOpenSystemStatus: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_bank_safety_card"),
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
                    imageVector = Icons.Outlined.Shield,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(R.string.settings_bank_safety_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = stringResource(R.string.settings_bank_safety_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.settings_bank_safety_shizuku_note),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary,
            )
            OutlinedButton(
                onClick = onOpenSystemStatus,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("settings_bank_safety_status_button"),
            ) {
                Text(text = stringResource(R.string.settings_system_status_title))
            }
        }
    }
}

@Composable
private fun AboutMetaRow(
    label: String,
    value: String,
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
            modifier = Modifier.padding(end = 12.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
