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
            val storageDashboardState by viewModel.storageDashboardState.collectAsStateWithLifecycle()
            val detectedVolumes by viewModel.detectedVolumes.collectAsStateWithLifecycle()
            val selectedVolumeId by viewModel.selectedVolumeId.collectAsStateWithLifecycle()
            val scanProgress by viewModel.scanProgressState.collectAsStateWithLifecycle()
            val auditResult by viewModel.spaceAuditResult.collectAsStateWithLifecycle()
            val oemBatteryAdvice by viewModel.oemBatteryAdvice.collectAsStateWithLifecycle()
            val whitelistEntries by viewModel.whitelistEntries.collectAsStateWithLifecycle()
            val pendingRestorePayload by viewModel.pendingRestorePayload.collectAsStateWithLifecycle()
            val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
            val exploreState by viewModel.exploreUiState.collectAsStateWithLifecycle()
            val pendingCleanupSummary by viewModel.pendingCleanupConfirmation.collectAsStateWithLifecycle()
            val isCleanupExecuting by viewModel.isCleanupExecuting.collectAsStateWithLifecycle()
            val pendingMediaStoreConsent by viewModel.pendingMediaStoreConsent.collectAsStateWithLifecycle()
            val trashedItems by viewModel.trashedItems.collectAsStateWithLifecycle()
            val disasterRecoveryCandidate by viewModel.disasterRecoveryCandidate.collectAsStateWithLifecycle()
            val isTrashBusy by viewModel.isTrashBusy.collectAsStateWithLifecycle()
            val updateUiState by viewModel.updateUiState.collectAsStateWithLifecycle()
            val manualUpdateCheckStatus by viewModel.manualUpdateCheckStatus.collectAsStateWithLifecycle()
            val systemStatusSnapshot by viewModel.systemStatusSnapshot.collectAsStateWithLifecycle()
            val pendingShortcutAction by viewModel.pendingShortcutAction.collectAsStateWithLifecycle()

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
                            preferences = preferences,
                            storageDashboardState = storageDashboardState,
                            detectedVolumes = detectedVolumes,
                            selectedVolumeId = selectedVolumeId,
                            scanProgress = scanProgress,
                            auditResult = auditResult,
                            oemBatteryAdvice = oemBatteryAdvice,
                            whitelistEntries = whitelistEntries,
                            pendingRestorePayload = pendingRestorePayload,
                            snackbarEvents = viewModel.snackbarEvents,
                            isRefreshing = isRefreshing,
                            onRefreshStorage = viewModel::refreshStorageStats,
                            onSelectVolume = viewModel::selectStorageVolume,
                            onStartSpaceAudit = viewModel::startSpaceAudit,
                            onStartSpaceAuditSafUri = viewModel::startSpaceAuditFromSafUri,
                            onStopSpaceAudit = viewModel::stopSpaceAudit,
                            onDismissOemAdvice = viewModel::dismissOemBatteryAdvice,
                            exploreState = exploreState,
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
                            pendingCleanupSummary = pendingCleanupSummary,
                            isCleanupExecuting = isCleanupExecuting,
                            pendingMediaStoreConsent = pendingMediaStoreConsent,
                            onRequestCleanupConfirmation = viewModel::requestExploreCleanupConfirmation,
                            onConfirmCleanup = viewModel::confirmExecuteCleanup,
                            onDismissCleanupConfirmation = viewModel::dismissExploreCleanupConfirmation,
                            onMediaStoreConsentCompleted = viewModel::onMediaStoreConsentResult,
                            trashedItems = trashedItems,
                            disasterRecoveryCandidate = disasterRecoveryCandidate,
                            isTrashBusy = isTrashBusy,
                            onRefreshTrashState = viewModel::refreshTrashState,
                            onRestoreTrashItems = viewModel::restoreTrashItems,
                            onPermanentlyDeleteTrashItems = viewModel::permanentlyDeleteTrashItems,
                            onRecoverTrashFromManifest = viewModel::recoverTrashFromManifest,
                            manualUpdateCheckStatus = manualUpdateCheckStatus,
                            onCheckForUpdates = viewModel::checkForUpdatesManually,
                            onSelectThemeMode = viewModel::setThemeMode,
                            onToggleDynamicColor = viewModel::setDynamicColorEnabled,
                            onSelectLauncherIcon = viewModel::setLauncherIconStyle,
                            onSelectTrashRetentionDays = viewModel::setTrashRetentionDays,
                            onSelectAuditReminderDays = viewModel::setAuditReminderIntervalDays,
                            onAuditReminderNeedsNotificationPermission = viewModel::notifyAuditReminderNeedsNotificationPermission,
                            systemStatusSnapshot = systemStatusSnapshot,
                            onRefreshSystemStatus = viewModel::refreshSystemStatus,
                            onConnectShizukuFromStatus = viewModel::connectShizukuFromSystemStatus,
                            pendingShortcutAction = pendingShortcutAction,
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
                    onStartDownload = viewModel::startUpdateDownload,
                    onPostponeInSession = viewModel::postponeUpdateForSession,
                    onCancelDownload = viewModel::cancelUpdateDownload,
                    onDismiss = viewModel::dismissUpdateDialog,
                    onInstallPermissionReturned = viewModel::onInstallPermissionSettingsReturned,
                    onInstallerLaunched = viewModel::onUpdateInstallerLaunched,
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
