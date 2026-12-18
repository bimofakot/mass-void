package com.massbim.massvoid.ui.screens.explore

import com.massbim.massvoid.domain.scanner.ExploreScanResult
import com.massbim.massvoid.domain.scanner.ExploreToolCategory
import com.massbim.massvoid.domain.scanner.LargeOldFilterConfig
import com.massbim.massvoid.domain.scanner.ScanFilterSortState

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

    data class Error(
        val category: ExploreToolCategory,
        val message: String,
    ) : ExploreScanUiState
}
