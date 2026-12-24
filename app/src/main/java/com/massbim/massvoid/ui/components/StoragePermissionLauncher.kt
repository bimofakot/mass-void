package com.massbim.massvoid.ui.components

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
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
    onResult: () -> Unit,
): StoragePermissionRequestHandler {
    val context = LocalContext.current

    val settingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        onResult()
    }

    val legacyPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        onResult()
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
                }
                if (!launched) {
                    notifyStoragePermissionUnavailable(context, onLaunchFailed)
                }
            }
        }
    }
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
