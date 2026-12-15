package com.massvoid.massbim.ui.screens.explore

import com.massvoid.massbim.domain.scanner.ExploreScanResult
import com.massvoid.massbim.domain.scanner.ExploreToolCategory
import com.massvoid.massbim.domain.scanner.LargeOldFilterConfig
import com.massvoid.massbim.domain.scanner.ScanFilterSortState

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
