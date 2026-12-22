package com.massbim.massvoid

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.massbim.massvoid.ui.MainViewModel
import com.massbim.massvoid.ui.components.AppUpdateDialogHost
import com.massbim.massvoid.ui.navigation.MassVoidMainShell
import com.massbim.massvoid.ui.screens.onboarding.ConsentScreen
import com.massbim.massvoid.ui.screens.onboarding.MinSdkUnsupportedScreen
import com.massbim.massvoid.ui.screens.onboarding.StoragePermissionScreen
import com.massbim.massvoid.ui.theme.MassVoidTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels {
        MainViewModel.Factory(application as MassVoidApp)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        viewModel.dispatchShortcutFromIntent(intent)

        splashScreen.setKeepOnScreenCondition {
            viewModel.isDeviceSdkSupported && !viewModel.preferencesState.value.isLoaded
        }

        setContent {
            val preferences by viewModel.preferencesState.collectAsStateWithLifecycle()
            val updateUiState by viewModel.updateUiState.collectAsStateWithLifecycle()
            val pendingInstallConfirmIntent by viewModel.pendingInstallConfirmIntent.collectAsStateWithLifecycle()

            LaunchedEffect(preferences.isLoaded) {
                if (preferences.isLoaded && viewModel.isDeviceSdkSupported) {
                    viewModel.cleanupStaleUpdatesAfterStartup()
                }
            }

            LaunchedEffect(
                preferences.isLoaded,
                preferences.consentAccepted,
                preferences.permissionPromptHandled,
            ) {
                if (preferences.isLoaded &&
                    viewModel.isDeviceSdkSupported &&
                    preferences.consentAccepted &&
                    preferences.permissionPromptHandled
                ) {
                    viewModel.checkUpdatesOnColdStart()
                }
            }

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
                            preferencesState = viewModel.preferencesState,
                            storageDashboardState = viewModel.storageDashboardState,
                            detectedVolumesState = viewModel.detectedVolumes,
                            selectedVolumeIdState = viewModel.selectedVolumeId,
                            scanProgressState = viewModel.scanProgressState,
                            auditResultState = viewModel.spaceAuditResult,
                            oemBatteryAdviceState = viewModel.oemBatteryAdvice,
                            whitelistEntriesState = viewModel.whitelistEntries,
                            pendingRestorePayloadState = viewModel.pendingRestorePayload,
                            snackbarEvents = viewModel.snackbarEvents,
                            isRefreshingState = viewModel.isRefreshing,
                            onRefreshStorage = viewModel::refreshStorageStats,
                            onSelectVolume = viewModel::selectStorageVolume,
                            onStartSpaceAudit = viewModel::startSpaceAudit,
                            onStartSpaceAuditSafUri = viewModel::startSpaceAuditFromSafUri,
                            onStopSpaceAudit = viewModel::stopSpaceAudit,
                            onDismissOemAdvice = viewModel::dismissOemBatteryAdvice,
                            exploreStateFlow = viewModel.exploreUiState,
                            onStartExploreToolScan = { category -> viewModel.startExploreScan(category) },
                            onRefreshExploreScan = viewModel::refreshActiveExploreScan,
                            onCloseExploreResults = viewModel::closeExploreResults,
                            onToggleExploreItem = viewModel::toggleExploreItemSelection,
                            onLongPressExploreItem = viewModel::enterExploreMultiSelect,
                            onExitExploreMultiSelect = viewModel::exitExploreMultiSelect,
                            onSelectExploreSafeOnly = viewModel::selectExploreSafeZoneOnly,
                            onClearExploreSelection = viewModel::clearExploreSelection,
                            onSelectAllInFolder = viewModel::selectAllInFolder,
                            onProtectFolderFromExplore = viewModel::protectFolderFromExplore,
                            onExploreSearchQueryChange = viewModel::updateExploreSearchQuery,
                            onExploreZoneFilterChange = viewModel::updateExploreZoneFilter,
                            onExploreTypeFilterChange = viewModel::updateExploreTypeFilter,
                            onExploreSortOrderChange = viewModel::updateExploreSortOrder,
                            onExploreScreenshotAgeFilterChange = viewModel::updateScreenshotAgeFilter,
                            onConnectShizukuForCorpseFinder = viewModel::connectShizukuForCorpseFinder,
                            onResetExploreFilters = viewModel::resetExploreFilters,
                            onUpdateLargeOldConfig = viewModel::updateLargeOldConfig,
                            v07ToolsActions = viewModel.v07ToolsActions,
                            v08CacheCleanerActions = viewModel.v08CacheCleanerActions,
                            pendingCleanupSummaryState = viewModel.pendingCleanupConfirmation,
                            isCleanupExecutingState = viewModel.isCleanupExecuting,
                            pendingMediaStoreConsentState = viewModel.pendingMediaStoreConsent,
                            onRequestCleanupConfirmation = viewModel::requestExploreCleanupConfirmation,
                            onConfirmCleanup = viewModel::confirmExecuteCleanup,
                            onDismissCleanupConfirmation = viewModel::dismissExploreCleanupConfirmation,
                            onMediaStoreConsentCompleted = viewModel::onMediaStoreConsentResult,
                            trashedItemsState = viewModel.trashedItems,
                            disasterRecoveryCandidateState = viewModel.disasterRecoveryCandidate,
                            isTrashBusyState = viewModel.isTrashBusy,
                            onRefreshTrashState = viewModel::refreshTrashState,
                            onRestoreTrashItems = viewModel::restoreTrashItems,
                            onPermanentlyDeleteTrashItems = viewModel::permanentlyDeleteTrashItems,
                            onRecoverTrashFromManifest = viewModel::recoverTrashFromManifest,
                            manualUpdateCheckStatusState = viewModel.manualUpdateCheckStatus,
                            onCheckForUpdates = viewModel::checkForUpdatesManually,
                            onSelectThemeMode = viewModel::setThemeMode,
                            onToggleDynamicColor = viewModel::setDynamicColorEnabled,
                            onSelectLauncherIcon = viewModel::setLauncherIconStyle,
                            onSelectTrashRetentionDays = viewModel::setTrashRetentionDays,
                            onSelectAuditReminderDays = viewModel::setAuditReminderIntervalDays,
                            onAuditReminderNeedsNotificationPermission = viewModel::notifyAuditReminderNeedsNotificationPermission,
                            systemStatusSnapshotState = viewModel.systemStatusSnapshot,
                            onRefreshSystemStatus = viewModel::refreshSystemStatus,
                            onConnectShizukuFromStatus = viewModel::connectShizukuFromSystemStatus,
                            pendingShortcutActionState = viewModel.pendingShortcutAction,
                            onConsumeShortcutAction = viewModel::consumePendingShortcutAction,
                            onAddWhitelistSafUri = viewModel::addWhitelistFromSafUri,
                            onAddWhitelistInternalDir = viewModel::addWhitelistFromInternalPicker,
                            onRemoveWhitelistEntry = viewModel::removeWhitelistEntry,
                            onExportBackupUri = viewModel::exportSettingsBackup,
                            onImportBackupUri = viewModel::inspectImportBackupUri,
                            onConfirmRestoreBackup = viewModel::confirmApplyPendingRestore,
                            onDismissRestoreBackup = viewModel::dismissPendingRestore,
                            onDocumentPickerUnavailable = {
                                viewModel.showSnackbarMessage(R.string.settings_backup_picker_unavailable)
                            },
                            onSystemSettingsUnavailable = {
                                viewModel.showSnackbarMessage(R.string.appcontrol_settings_unavailable)
                            },
                        )
                    }
                }

                AppUpdateDialogHost(
                    updateState = updateUiState,
                    pendingInstallConfirmIntent = pendingInstallConfirmIntent,
                    onStartDownload = viewModel::startUpdateDownload,
                    onPostponeInSession = viewModel::postponeUpdateForSession,
                    onCancelDownload = viewModel::cancelUpdateDownload,
                    onDismiss = viewModel::dismissUpdateDialog,
                    onInstallPermissionReturned = viewModel::onInstallPermissionSettingsReturned,
                    onLaunchInstall = viewModel::startUpdateInstall,
                    onInstallConfirmIntentLaunched = viewModel::onInstallConfirmIntentLaunched,
                    onLaunchInstallFailed = viewModel::onUpdateInstallLaunchFailed,
                )
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.dispatchShortcutFromIntent(intent)
    }
}
