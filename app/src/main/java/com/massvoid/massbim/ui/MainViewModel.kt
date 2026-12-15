package com.massvoid.massbim.ui

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.massvoid.massbim.core.util.AppIconManager
import com.massvoid.massbim.core.util.LauncherIconStyle
import com.massvoid.massbim.core.util.StorageOverviewSnapshot
import com.massvoid.massbim.data.local.dao.CleanupSummaryTuple
import com.massvoid.massbim.data.preferences.MassVoidPreferencesRepository
import com.massvoid.massbim.data.preferences.UserPreferencesState
import com.massvoid.massbim.data.repository.StorageAuditRepository
import com.massvoid.massbim.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface StorageDashboardUiState {
    data object Loading : StorageDashboardUiState
    data class Ready(
        val snapshot: StorageOverviewSnapshot,
        val cleanupSummary: CleanupSummaryTuple,
    ) : StorageDashboardUiState
    data class Error(val message: String) : StorageDashboardUiState
}

class MainViewModel(
    private val preferencesRepository: MassVoidPreferencesRepository,
    private val storageAuditRepository: StorageAuditRepository,
    private val appContext: android.content.Context,
    private val minimumSupportedSdk: Int = Build.VERSION_CODES.O,
) : ViewModel() {

    val isDeviceSdkSupported: Boolean = Build.VERSION.SDK_INT >= minimumSupportedSdk

    val preferencesState: StateFlow<UserPreferencesState> = preferencesRepository.preferencesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = UserPreferencesState(isLoaded = false),
        )

    private val _rawOverview = MutableStateFlow<StorageOverviewSnapshot?>(null)
    private val _overviewError = MutableStateFlow<String?>(null)
    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    val storageDashboardState: StateFlow<StorageDashboardUiState> = combine(
        _rawOverview,
        _overviewError,
        storageAuditRepository.observeCleanupSummary(),
    ) { snapshot, error, summary ->
        when {
            error != null -> StorageDashboardUiState.Error(error)
            snapshot != null -> StorageDashboardUiState.Ready(snapshot, summary)
            else -> StorageDashboardUiState.Loading
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = StorageDashboardUiState.Loading,
    )

    init {
        if (isDeviceSdkSupported) {
            refreshStorageStats()
        }
    }

    fun refreshStorageStats() {
        viewModelScope.launch {
            _isRefreshing.value = true
            _overviewError.value = null
            runCatching {
                storageAuditRepository.fetchStorageOverview()
            }.onSuccess { snapshot ->
                _rawOverview.value = snapshot
            }.onFailure { throwable ->
                _overviewError.value = throwable.message ?: "Gagal membaca statistik penyimpanan."
            }
            _isRefreshing.value = false
        }
    }

    fun acceptConsent() {
        viewModelScope.launch {
            preferencesRepository.acceptConsent()
        }
    }

    fun completePermissionPrompt() {
        viewModelScope.launch {
            preferencesRepository.markPermissionPromptHandled()
            refreshStorageStats()
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            preferencesRepository.setThemeMode(mode)
        }
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setDynamicColorEnabled(enabled)
        }
    }

    fun setLauncherIconStyle(style: LauncherIconStyle) {
        viewModelScope.launch {
            AppIconManager.switchIcon(appContext, style)
            preferencesRepository.setLauncherIconStyle(style)
        }
    }

    class Factory(
        private val app: com.massvoid.massbim.MassVoidApp,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(
                preferencesRepository = app.preferencesRepository,
                storageAuditRepository = app.storageAuditRepository,
                appContext = app.applicationContext,
            ) as T
        }
    }
}
