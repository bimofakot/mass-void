package com.massbim.massvoid.ui.screens.explore

import com.massbim.massvoid.domain.appcontrol.AppControlFilterTab
import com.massbim.massvoid.domain.appcontrol.AppControlSortOrder
import com.massbim.massvoid.domain.appcontrol.InstalledAppRecord
import com.massbim.massvoid.domain.squeezer.CompressionPreset
import com.massbim.massvoid.domain.squeezer.SqueezerFilterMode
import com.massbim.massvoid.domain.swiper.SwipeDeckItem
import com.massbim.massvoid.domain.swiper.SwipeDeckSortOrder
import com.massbim.massvoid.domain.swiper.SwipeDecision
import com.massbim.massvoid.domain.swiper.SwipeSourceFilter

data class V07ToolsActions(
    // Swipe Declutter ("Swiper")
    val onSwipeDecision: (SwipeDecision) -> Unit,
    val onSwipeUndo: () -> Unit,
    val onSwipeResetSession: () -> Unit,
    val onSwipeFilterChange: (SwipeSourceFilter) -> Unit,
    val onSwipeSortChange: (SwipeDeckSortOrder) -> Unit,
    val onSwipeProtectFolder: (SwipeDeckItem) -> Unit,
    val onSwipeProcessTrashQueue: () -> Unit,
    // Media Squeezer
    val onSqueezerToggleCandidate: (String) -> Unit,
    val onSqueezerSelectAllReady: () -> Unit,
    val onSqueezerClearSelection: () -> Unit,
    val onSqueezerSelectPreset: (CompressionPreset) -> Unit,
    val onSqueezerToggleProtectMotionHdr: (Boolean) -> Unit,
    val onSqueezerToggleBackupToTrash: (Boolean) -> Unit,
    val onSqueezerFilterChange: (SqueezerFilterMode) -> Unit,
    val onSqueezerExecuteCompress: () -> Unit,
    // AppControl & APK Extractor + Unused Apps Detector
    val onAppControlRefresh: () -> Unit,
    val onAppControlRequestUsageAccess: () -> Unit,
    val onAppControlTabChange: (AppControlFilterTab) -> Unit,
    val onAppControlSortChange: (AppControlSortOrder) -> Unit,
    val onAppControlUnusedThresholdChange: (Int) -> Unit,
    val onAppControlToggleSystemApps: (Boolean) -> Unit,
    val onAppControlSearchQueryChange: (String) -> Unit,
    val onAppControlExtractApk: (InstalledAppRecord) -> Unit,
    val onAppControlShareApk: (InstalledAppRecord) -> Unit,
    val onAppControlOpenAppInfo: (InstalledAppRecord) -> Unit,
    val onAppControlUninstallApp: (InstalledAppRecord) -> Unit,
)
