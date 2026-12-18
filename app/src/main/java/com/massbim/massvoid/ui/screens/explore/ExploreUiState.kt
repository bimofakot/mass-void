package com.massbim.massvoid.ui.screens.explore

import com.massbim.massvoid.domain.appcontrol.AppControlUiSession
import com.massbim.massvoid.domain.cachecleaner.CacheCleanerUiSession
import com.massbim.massvoid.domain.scanner.ExploreScanResult
import com.massbim.massvoid.domain.scanner.ExploreToolCategory
import com.massbim.massvoid.domain.scanner.LargeOldFilterConfig
import com.massbim.massvoid.domain.scanner.ScanFilterSortState
import com.massbim.massvoid.domain.squeezer.MediaSqueezerUiSession
import com.massbim.massvoid.domain.swiper.SwipeDeclutterSessionState

sealed interface ExploreScanUiState {
    data object Idle : ExploreScanUiState

    data class Scanning(
        val category: ExploreToolCategory,
        val volumeLabel: String,
    ) : ExploreScanUiState

    data class Ready(
        val result: ExploreScanResult,
        val selectedIds: Set<String>,
        val isMultiSelectMode: Boolean = false,
        val filterSort: ScanFilterSortState = ScanFilterSortState(),
        val largeOldConfig: LargeOldFilterConfig = LargeOldFilterConfig(),
        val isRefreshing: Boolean = false,
    ) : ExploreScanUiState

    data class SwipeDeclutter(
        val session: SwipeDeclutterSessionState,
    ) : ExploreScanUiState

    data class MediaSqueezer(
        val session: MediaSqueezerUiSession,
    ) : ExploreScanUiState

    data class AppControl(
        val session: AppControlUiSession,
    ) : ExploreScanUiState

    data class AppCacheCleaner(
        val session: CacheCleanerUiSession,
    ) : ExploreScanUiState

    data class Error(
        val category: ExploreToolCategory,
        val message: String,
    ) : ExploreScanUiState
}
