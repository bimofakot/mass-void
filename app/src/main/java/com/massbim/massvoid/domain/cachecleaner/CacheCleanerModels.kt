package com.massbim.massvoid.domain.cachecleaner

import com.massbim.massvoid.core.util.OemRomFamily
import com.massbim.massvoid.domain.scanner.ShizukuStatusSnapshot

enum class CacheCleanerMode {
    UNIVERSAL_GUIDED,
    ACCESSIBILITY_BATCH,
    SHIZUKU_BATCH,
}

enum class CacheCleanerSortOrder {
    LARGEST_CACHE,
    NAME_ASC,
}

enum class BatchCleanItemStatus {
    PENDING,
    IN_PROGRESS,
    CLEARED,
    ALREADY_CLEAR,
    TIMED_OUT,
    NOT_FOUND,
    SKIPPED,
    CANCELLED,
}

data class AppCacheStat(
    val cacheBytes: Long,
    val externalCacheBytes: Long,
    val appBytes: Long,
    val dataBytes: Long,
)

data class AppCacheRecord(
    val packageName: String,
    val appLabel: String,
    val versionName: String,
    val isSystemApp: Boolean,
    val cacheBytes: Long,
    val externalCacheBytes: Long,
    val appBytes: Long,
    val dataBytes: Long,
) {
    val hasClearableCache: Boolean
        get() = cacheBytes > 0L
}

data class OemCacheGuide(
    val oemFamily: OemRomFamily,
    val step1StorageLabel: String,
    val step2ClearCacheLabel: String,
    val extraTip: String,
)

data class DeviceProtectionState(
    val androidSdkInt: Int,
    val isRestrictedSettingsRelevant: Boolean,
    val isAdvancedProtectionEnabled: Boolean,
    val isAccessibilityEnabled: Boolean,
    val shizukuStatus: ShizukuStatusSnapshot,
) {
    val isBatchAccessibilityBlockedBySystem: Boolean
        get() = isAdvancedProtectionEnabled

    val canRunAccessibilityBatch: Boolean
        get() = isAccessibilityEnabled && !isAdvancedProtectionEnabled
}

data class CacheCleanerSnapshot(
    val hasUsageAccess: Boolean,
    val apps: List<AppCacheRecord>,
    val totalReclaimableCacheBytes: Long,
    val oemQueryRestricted: Boolean,
    val protectionState: DeviceProtectionState,
    val oemGuide: OemCacheGuide,
    val scannedAtMs: Long,
)

data class BatchQueueItemResult(
    val packageName: String,
    val appLabel: String,
    val initialCacheBytes: Long,
    val finalCacheBytes: Long,
    val reclaimedBytes: Long,
    val status: BatchCleanItemStatus,
)

data class BatchCleanSessionState(
    val isRunning: Boolean = false,
    val mode: CacheCleanerMode = CacheCleanerMode.UNIVERSAL_GUIDED,
    val totalCount: Int = 0,
    val completedCount: Int = 0,
    val currentPackageName: String? = null,
    val currentAppLabel: String? = null,
    val currentStepLabel: String = "",
    val remainingSecondsForCurrentApp: Int = PER_APP_TIMEOUT_SECONDS,
    val totalReclaimedBytes: Long = 0L,
    val results: List<BatchQueueItemResult> = emptyList(),
    val abortReason: String? = null,
) {
    companion object {
        const val PER_APP_TIMEOUT_SECONDS: Int = 15
        const val PER_APP_TIMEOUT_MS: Long = 15_000L
    }
}

data class GuidedQueueItemState(
    val packageName: String,
    val appLabel: String,
    val initialCacheBytes: Long,
    val currentCacheBytes: Long,
    val isOpenedOnce: Boolean = false,
    val isVerifiedCleared: Boolean = false,
) {
    val reclaimedBytes: Long
        get() = (initialCacheBytes - currentCacheBytes).coerceAtLeast(0L)
}

data class GuidedCacheSession(
    val items: List<GuidedQueueItemState>,
    val activeIndex: Int = 0,
) {
    val currentItem: GuidedQueueItemState?
        get() = items.getOrNull(activeIndex)

    val totalReclaimedBytes: Long
        get() = items.sumOf { it.reclaimedBytes }

    val clearedCount: Int
        get() = items.count { it.reclaimedBytes > 0L || it.isVerifiedCleared }
}

data class CacheCleanSessionSummary(
    val mode: CacheCleanerMode,
    val processedCount: Int,
    val clearedCount: Int,
    val timedOutCount: Int,
    val reclaimedBytes: Long,
    val executedAtMs: Long,
)

data class CacheCleanerUiSession(
    val snapshot: CacheCleanerSnapshot,
    val selectedMode: CacheCleanerMode = CacheCleanerMode.UNIVERSAL_GUIDED,
    val selectedPackages: Set<String> = emptySet(),
    val sortOrder: CacheCleanerSortOrder = CacheCleanerSortOrder.LARGEST_CACHE,
    val includeSystemApps: Boolean = false,
    val onlyClearableCache: Boolean = true,
    val searchQuery: String = "",
    val guidedSession: GuidedCacheSession? = null,
    val batchState: BatchCleanSessionState = BatchCleanSessionState(),
    val lastSummary: CacheCleanSessionSummary? = null,
)
