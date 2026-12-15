package com.massvoid.massbim.ui.components

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

class StoragePermissionRequestHandler(
    private val launchAction: () -> Unit,
) {
    fun launch() {
        launchAction()
    }
}

@Composable
fun rememberStoragePermissionLauncher(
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

    return remember(context, settingsLauncher, legacyPermissionLauncher) {
        StoragePermissionRequestHandler {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val intent = buildManageAllFilesIntent(context)
                settingsLauncher.launch(intent)
            } else {
                val permissions = if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q) {
                    arrayOf(
                        Manifest.permission.READ_EXTERNAL_STORAGE,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    )
                } else {
                    arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
                }
                legacyPermissionLauncher.launch(permissions)
            }
        }
    }
}

private fun buildManageAllFilesIntent(context: Context): Intent {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val packageIntent = Intent(
            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            Uri.parse("package:${context.packageName}"),
        )
        if (packageIntent.resolveActivity(context.packageManager) != null) {
            return packageIntent
        }
        return Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
    }
    return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.parse("package:${context.packageName}")
    }
}
