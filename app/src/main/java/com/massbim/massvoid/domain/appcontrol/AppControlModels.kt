package com.massbim.massvoid.domain.appcontrol

enum class AppControlFilterTab(val id: String) {
    ALL_APPS("all_apps"),
    UNUSED_APPS("unused_apps"),
    LARGEST_APPS("largest_apps"),
    SPLIT_APKS("split_apks"),
}

enum class AppControlSortOrder(val id: String) {
    LARGEST_SIZE("largest_size"),
    LEAST_RECENTLY_USED("least_used"),
    NAME_ASC("name_asc"),
    NEWEST_INSTALLED("newest_installed"),
}

data class InstalledAppRecord(
    val packageName: String,
    val appLabel: String,
    val versionName: String,
    val versionCode: Long,
    val isSystemApp: Boolean,
    val sourceApkPath: String,
    val splitApkPaths: List<String>,
    val totalApkBytes: Long,
    val storageAppBytes: Long,
    val storageDataBytes: Long,
    val storageCacheBytes: Long,
    val firstInstallTimeMs: Long,
    val lastUpdateTimeMs: Long,
    val lastTimeUsedEpochMs: Long?,
    val daysSinceLastUsed: Int?,
) {
    val isSplitApk: Boolean
        get() = splitApkPaths.isNotEmpty()

    val effectiveTotalBytes: Long
        get() {
            val statsTotal = storageAppBytes + storageDataBytes + storageCacheBytes
            return if (statsTotal > 0L) statsTotal else totalApkBytes
        }

    fun isUnused(
        thresholdDays: Int,
        hasUsageAccess: Boolean,
        nowMs: Long,
    ): Boolean {
        if (!hasUsageAccess) return false
        val days = daysSinceLastUsed
        if (days != null) {
            return days >= thresholdDays
        }
        val ageSinceInstallDays = ((nowMs - firstInstallTimeMs).coerceAtLeast(0L) / DAY_MS).toInt()
        return lastTimeUsedEpochMs == 0L && ageSinceInstallDays >= thresholdDays
    }

    companion object {
        const val DAY_MS: Long = 24L * 60L * 60L * 1000L
    }
}

data class AppControlSnapshot(
    val apps: List<InstalledAppRecord>,
    val hasUsageAccess: Boolean,
    val isRestrictedByOem: Boolean,
    val capturedAtEpochMs: Long,
)

data class AppControlUiSession(
    val snapshot: AppControlSnapshot,
    val activeTab: AppControlFilterTab = AppControlFilterTab.ALL_APPS,
    val sortOrder: AppControlSortOrder = AppControlSortOrder.LARGEST_SIZE,
    val unusedThresholdDays: Int = DEFAULT_UNUSED_THRESHOLD_DAYS,
    val includeSystemApps: Boolean = false,
    val searchQuery: String = "",
    val extractingPackageName: String? = null,
) {
    companion object {
        const val DEFAULT_UNUSED_THRESHOLD_DAYS: Int = 30
        val ALLOWED_UNUSED_THRESHOLDS: List<Int> = listOf(30, 60, 90)
    }
}

sealed interface ApkExtractionOutcome {
    data class Success(
        val packageName: String,
        val displayFileName: String,
        val outputLocationLabel: String,
        val isSplitBundle: Boolean,
        val totalBytes: Long,
    ) : ApkExtractionOutcome

    data class Failure(
        val message: String,
    ) : ApkExtractionOutcome
}
