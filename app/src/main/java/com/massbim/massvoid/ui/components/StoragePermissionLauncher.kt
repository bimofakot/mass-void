package com.massbim.massvoid.ui.components

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.core.app.ActivityCompat
import com.massbim.massvoid.R

class StoragePermissionRequestHandler(
    private val launchAction: () -> Unit,
) {
    fun launch() {
        launchAction()
    }
}

@Composable
fun rememberStoragePermissionLauncher(
    onLaunchFailed: () -> Unit = {},
    onPermanentlyDenied: (() -> Unit)? = null,
    onResult: () -> Unit,
): StoragePermissionRequestHandler {
    val context = LocalContext.current
    var showPermanentDenialDialog by rememberSaveable { mutableStateOf(false) }

    val settingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        onResult()
    }

    val legacyPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val allGranted = results.isNotEmpty() && results.values.all { it }
        if (allGranted) {
            onResult()
            return@rememberLauncherForActivityResult
        }

        val activity = context.findActivity()
        val permanentlyDenied = activity != null && results.entries.any { (permission, granted) ->
            !granted && !ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)
        }
        if (permanentlyDenied) {
            if (onPermanentlyDenied != null) {
                onPermanentlyDenied()
            } else {
                showPermanentDenialDialog = true
            }
        } else {
            Toast.makeText(
                context,
                context.getString(R.string.storage_permission_denied_notice),
                Toast.LENGTH_SHORT,
            ).show()
            onResult()
        }
    }

    if (showPermanentDenialDialog) {
        PermissionPermanentDenialDialog(
            title = stringResource(R.string.storage_permission_permanent_title),
            body = stringResource(R.string.storage_permission_permanent_body),
            openSettingsTestTag = "storage_perm_open_settings_button",
            dismissTestTag = "storage_perm_later_button",
            onOpenSettings = {
                showPermanentDenialDialog = false
                val launched = launchWithFallback(
                    launcher = settingsLauncher,
                    intents = listOf(buildAppDetailsIntent(context)),
                )
                if (!launched) {
                    notifyStoragePermissionUnavailable(context, onLaunchFailed)
                    onResult()
                }
            },
            onDismiss = {
                showPermanentDenialDialog = false
                onResult()
            },
        )
    }

    return remember(context, settingsLauncher, legacyPermissionLauncher, onLaunchFailed) {
        StoragePermissionRequestHandler {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val launched = launchWithFallback(
                    launcher = settingsLauncher,
                    intents = buildManageAllFilesIntents(context),
                )
                if (!launched) {
                    notifyStoragePermissionUnavailable(context, onLaunchFailed)
                }
            } else {
                val permissions = if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q) {
                    arrayOf(
                        Manifest.permission.READ_EXTERNAL_STORAGE,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    )
                } else {
                    arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
                }
                val launched = try {
                    legacyPermissionLauncher.launch(permissions)
                    true
                } catch (_: ActivityNotFoundException) {
                    launchWithFallback(
                        launcher = settingsLauncher,
                        intents = listOf(buildAppDetailsIntent(context)),
                    )
                } catch (_: SecurityException) {
                    launchWithFallback(
                        launcher = settingsLauncher,
                        intents = listOf(buildAppDetailsIntent(context)),
                    )
                }
                if (!launched) {
                    notifyStoragePermissionUnavailable(context, onLaunchFailed)
                }
            }
        }
    }
}

@Composable
internal fun PermissionPermanentDenialDialog(
    title: String,
    body: String,
    openSettingsTestTag: String,
    dismissTestTag: String,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title) },
        text = { Text(text = body) },
        confirmButton = {
            TextButton(
                onClick = onOpenSettings,
                modifier = Modifier.testTag(openSettingsTestTag),
            ) {
                Text(text = stringResource(R.string.permission_rationale_open_settings))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag(dismissTestTag),
            ) {
                Text(text = stringResource(R.string.permission_rationale_later))
            }
        },
    )
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun launchWithFallback(
    launcher: ActivityResultLauncher<Intent>,
    intents: List<Intent>,
): Boolean {
    for (intent in intents) {
        try {
            launcher.launch(intent)
            return true
        } catch (_: ActivityNotFoundException) {
            // Try the next safe settings intent in fallback order.
        } catch (_: SecurityException) {
            // Some OEM builds restrict specific settings activities.
        }
    }
    return false
}

private fun buildManageAllFilesIntents(context: Context): List<Intent> = buildList {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        add(
            Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}"),
            ),
        )
        add(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
    }
    add(buildAppDetailsIntent(context))
}

private fun buildAppDetailsIntent(context: Context): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.parse("package:${context.packageName}")
    }

private fun notifyStoragePermissionUnavailable(
    context: Context,
    onLaunchFailed: () -> Unit,
) {
    Toast.makeText(
        context,
        context.getString(R.string.storage_permission_unavailable),
        Toast.LENGTH_SHORT,
    ).show()
    onLaunchFailed()
}
