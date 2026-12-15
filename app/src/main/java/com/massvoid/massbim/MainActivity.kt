package com.massvoid.massbim

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.massvoid.massbim.ui.MainViewModel
import com.massvoid.massbim.ui.navigation.MassVoidMainShell
import com.massvoid.massbim.ui.screens.onboarding.ConsentScreen
import com.massvoid.massbim.ui.screens.onboarding.MinSdkUnsupportedScreen
import com.massvoid.massbim.ui.screens.onboarding.StoragePermissionScreen
import com.massvoid.massbim.ui.theme.MassVoidTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels {
        MainViewModel.Factory(application as MassVoidApp)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        splashScreen.setKeepOnScreenCondition {
            viewModel.isDeviceSdkSupported && !viewModel.preferencesState.value.isLoaded
        }

        setContent {
            val preferences by viewModel.preferencesState.collectAsStateWithLifecycle()
            val storageDashboardState by viewModel.storageDashboardState.collectAsStateWithLifecycle()
            val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()

            MassVoidTheme(
                themeMode = preferences.themeMode,
                dynamicColor = preferences.dynamicColorEnabled,
            ) {
                when {
                    !viewModel.isDeviceSdkSupported -> {
                        MinSdkUnsupportedScreen()
                    }
                    !preferences.isLoaded -> {
                        // Ditahan oleh SplashScreen sampai preferensi DataStore terbaca.
                    }
                    !preferences.consentAccepted -> {
                        ConsentScreen(
                            onAcceptConsent = viewModel::acceptConsent,
                        )
                    }
                    !preferences.permissionPromptHandled -> {
                        StoragePermissionScreen(
                            onPermissionCompleted = viewModel::completePermissionPrompt,
                        )
                    }
                    else -> {
                        MassVoidMainShell(
                            preferences = preferences,
                            storageDashboardState = storageDashboardState,
                            isRefreshing = isRefreshing,
                            onRefreshStorage = viewModel::refreshStorageStats,
                            onSelectThemeMode = viewModel::setThemeMode,
                            onToggleDynamicColor = viewModel::setDynamicColorEnabled,
                            onSelectLauncherIcon = viewModel::setLauncherIconStyle,
                        )
                    }
                }
            }
        }
    }
}
