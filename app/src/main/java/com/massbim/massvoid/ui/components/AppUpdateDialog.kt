package com.massbim.massvoid.ui.components

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.massbim.core.network.update.ReleaseUpdateInfo
import com.massbim.core.ui.update.UpdateAvailableSheet
import com.massbim.core.ui.update.UpdatePromptState
import com.massbim.core.update.ApkInstaller
import com.massbim.massvoid.BuildConfig
import com.massbim.massvoid.R
import com.massbim.massvoid.core.util.LocaleFormatters
import com.massbim.massvoid.domain.update.UpdateUiState
import com.massbim.massvoid.ui.theme.MassVoidTextStyles
import kotlinx.coroutines.delay
import java.io.File

private const val VERIFY_ESCAPE_HATCH_DELAY_MS = 10_000L

@Composable
fun AppUpdateDialogHost(
    updateState: UpdateUiState,
    pendingInstallConfirmIntent: Intent?,
    onStartDownload: (ReleaseUpdateInfo) -> Unit,
    onPostponeInSession: () -> Unit,
    onCancelDownload: () -> Unit,
    onDismiss: () -> Unit,
    onInstallPermissionReturned: () -> Unit,
    onLaunchInstall: (ReleaseUpdateInfo, File) -> Unit,
    onInstallConfirmIntentLaunched: () -> Unit,
    onLaunchInstallFailed: (String) -> Unit,
) {
    val context = LocalContext.current

    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        onInstallPermissionReturned()
    }

    LaunchedEffect(pendingInstallConfirmIntent) {
        val confirmIntent = pendingInstallConfirmIntent ?: return@LaunchedEffect
        val launchResult = runCatching {
            val safeIntent = Intent(confirmIntent).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(safeIntent)
        }
        onInstallConfirmIntentLaunched()
        if (launchResult.isFailure) {
            onLaunchInstallFailed(
                launchResult.exceptionOrNull()?.localizedMessage
                    ?: context.getString(R.string.update_error_open_install_confirm_failed),
            )
        }
    }

    when (updateState) {
        is UpdateUiState.Hidden -> Unit

        is UpdateUiState.Available -> {
            val release = updateState.release
            val sizeText = if (release.apkSizeBytes > 0L) {
                LocaleFormatters.formatFileSizeDisplay(context, release.apkSizeBytes)
            } else {
                ""
            }
            val changelogText = release.changelog.ifBlank {
                stringResource(R.string.update_dialog_changelog_fallback)
            }

            UpdateAvailableSheet(
                state = UpdatePromptState.Available(
                    versionTag = release.versionTag,
                    changelog = changelogText,
                    formattedSize = sizeText,
                ),
                appName = stringResource(R.string.app_name),
                currentVersionName = BuildConfig.VERSION_NAME,
                onDismiss = onPostponeInSession,
                onDownloadClick = { onStartDownload(release) },
                onCancelDownloadClick = onCancelDownload,
                onOpenPermissionSettingsClick = {},
                onInstallClick = {},
                onRetryClick = { onStartDownload(release) },
            )
        }

        is UpdateUiState.Downloading -> {
            AlertDialog(
                onDismissRequest = { /* Ditunggu sampai selesai atau tekan Batal */ },
                title = {
                    Text(
                        text = stringResource(
                            R.string.update_dialog_downloading_title,
                            updateState.release.versionTag,
                        ),
                    )
                },
                text = {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        LinearProgressIndicator(
                            progress = { updateState.progressPercent.coerceIn(0, 100) / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(CircleShape),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = updateState.release.apkName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = String.format(
                                    LocaleFormatters.DISPLAY_LOCALE,
                                    "%d%%",
                                    updateState.progressPercent,
                                ),
                                style = MassVoidTextStyles.CapacityMetric,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = onCancelDownload,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("update_dialog_cancel_download"),
                    ) {
                        Text(text = stringResource(R.string.update_dialog_cancel))
                    }
                },
            )
        }

        is UpdateUiState.Verifying -> {
            var showCancelEscape by remember(updateState.release.versionTag) { mutableStateOf(false) }
            LaunchedEffect(updateState.release.versionTag) {
                delay(VERIFY_ESCAPE_HATCH_DELAY_MS)
                showCancelEscape = true
            }

            AlertDialog(
                onDismissRequest = {
                    if (showCancelEscape) onCancelDownload()
                },
                title = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Security,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(text = stringResource(R.string.update_dialog_verifying_title))
                    }
                },
                text = {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                        )
                        Text(
                            text = stringResource(R.string.update_dialog_verifying_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                confirmButton = {
                    if (showCancelEscape) {
                        TextButton(
                            onClick = onCancelDownload,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("update_dialog_cancel_verify"),
                        ) {
                            Text(text = stringResource(R.string.update_dialog_cancel))
                        }
                    }
                },
            )
        }

        is UpdateUiState.PermissionRequired -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = {
                    Text(text = stringResource(R.string.update_perm_title))
                },
                text = {
                    Text(
                        text = stringResource(R.string.update_perm_body),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val intent = ApkInstaller.createUnknownSourcesSettingsIntent(context)
                            try {
                                unknownSourcesLauncher.launch(intent)
                            } catch (_: ActivityNotFoundException) {
                                val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.parse("package:${context.packageName}")
                                }
                                val _ = runCatching { unknownSourcesLauncher.launch(fallback) }
                            }
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("update_perm_grant_button"),
                    ) {
                        Text(text = stringResource(R.string.update_perm_action))
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(text = stringResource(R.string.update_dialog_later))
                    }
                },
            )
        }

        is UpdateUiState.ReadyToInstall -> {
            LaunchedEffect(updateState.verifiedApkFile) {
                if (!updateState.autoInstallLaunched) {
                    onLaunchInstall(updateState.release, updateState.verifiedApkFile)
                }
            }

            AlertDialog(
                onDismissRequest = onDismiss,
                title = {
                    Text(text = stringResource(R.string.update_ready_install_title))
                },
                text = {
                    Text(
                        text = stringResource(
                            R.string.update_ready_install_body,
                            updateState.release.versionTag,
                        ),
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            onLaunchInstall(updateState.release, updateState.verifiedApkFile)
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(text = stringResource(R.string.update_ready_install_action))
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(text = stringResource(R.string.module_sheet_close))
                    }
                },
            )
        }

        is UpdateUiState.Error -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                        )
                        Text(text = stringResource(R.string.update_error_title))
                    }
                },
                text = {
                    Text(
                        text = updateState.message,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                confirmButton = {
                    if (updateState.release != null) {
                        Button(
                            onClick = { onStartDownload(updateState.release) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(text = stringResource(R.string.explore_error_retry))
                        }
                    } else {
                        Button(
                            onClick = onDismiss,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(text = stringResource(R.string.module_sheet_close))
                        }
                    }
                },
                dismissButton = {
                    if (updateState.release != null) {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(text = stringResource(R.string.module_sheet_close))
                        }
                    }
                },
            )
        }
    }
}
