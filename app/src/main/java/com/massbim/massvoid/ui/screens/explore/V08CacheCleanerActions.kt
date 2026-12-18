package com.massbim.massvoid.ui.screens.explore

import com.massbim.massvoid.domain.cachecleaner.AppCacheRecord
import com.massbim.massvoid.domain.cachecleaner.CacheCleanerMode
import com.massbim.massvoid.domain.cachecleaner.CacheCleanerSortOrder

data class V08CacheCleanerActions(
    val onRefresh: () -> Unit,
    val onRequestUsageAccess: () -> Unit,
    val onSelectMode: (CacheCleanerMode) -> Unit,
    val onTogglePackage: (String) -> Unit,
    val onSelectAllVisible: (List<AppCacheRecord>) -> Unit,
    val onClearSelection: () -> Unit,
    val onSortChange: (CacheCleanerSortOrder) -> Unit,
    val onToggleSystemApps: (Boolean) -> Unit,
    val onToggleOnlyClearable: (Boolean) -> Unit,
    val onSearchQueryChange: (String) -> Unit,
    val onOpenSingleAppInfo: (AppCacheRecord) -> Unit,
    val onStartPrimaryAction: () -> Unit,
    val onOpenSelfAppDetails: () -> Unit,
    val onOpenAccessibilitySettings: () -> Unit,
    val onConnectShizuku: () -> Unit,
    val onGuidedOpenCurrentAppInfo: () -> Unit,
    val onGuidedNextApp: () -> Unit,
    val onGuidedFinish: () -> Unit,
    val onStopBatch: () -> Unit,
)
