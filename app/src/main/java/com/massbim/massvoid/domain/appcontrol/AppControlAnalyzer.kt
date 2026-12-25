package com.massbim.massvoid.domain.appcontrol

import android.app.usage.StorageStatsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.os.storage.StorageManager
import androidx.core.content.pm.PackageInfoCompat
import com.massbim.massvoid.domain.scanner.AndroidApkPackageInspector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

data class RawInstalledPackageInfo(
    val packageName: String,
    val appLabel: String,
    val versionName: String,
    val versionCode: Long,
    val isSystemApp: Boolean,
    val sourceApkPath: String,
    val splitApkPaths: List<String>,
    val totalApkBytes: Long,
    val firstInstallTimeMs: Long,
    val lastUpdateTimeMs: Long,
    val storageUuid: UUID = StorageManager.UUID_DEFAULT,
)

data class PackageStorageSizeStats(
    val appBytes: Long,
    val dataBytes: Long,
    val cacheBytes: Long,
)

interface AppControlDataProvider {
    fun hasUsageAccess(): Boolean
    fun readInstalledPackages(): Pair<List<RawInstalledPackageInfo>, Boolean>
    fun readLastTimeUsedMap(nowMs: Long): Map<String, Long>
    fun readStorageStats(packageName: String): PackageStorageSizeStats?
    fun readStorageStats(packageName: String, storageUuid: UUID): PackageStorageSizeStats? =
        readStorageStats(packageName)
}

class AndroidAppControlDataProvider(
    private val context: Context,
) : AppControlDataProvider {

    private val packageManager: PackageManager = context.packageManager

    override fun hasUsageAccess(): Boolean = UsageAccessHelper.hasUsageAccessPermission(context)

    override fun readInstalledPackages(): Pair<List<RawInstalledPackageInfo>, Boolean> {
        var threwSecurity = false
        val packages: List<PackageInfo> = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getInstalledPackages(0)
            }
        } catch (_: SecurityException) {
            threwSecurity = true
            emptyList()
        } catch (_: Throwable) {
            emptyList()
        }

        val hasSystemCore = packages.any { it.packageName == "android" }
        val isRestricted = AndroidApkPackageInspector.isOemQueryRestricted(
            installedCount = packages.size,
            hasSystemCorePackage = hasSystemCore,
            threwSecurityException = threwSecurity,
            isRobolectricRuntime = Build.FINGERPRINT.equals("robolectric", ignoreCase = true),
        )

        val records = packages.mapNotNull { pkgInfo ->
            val appInfo = pkgInfo.applicationInfo ?: return@mapNotNull null
            val pkgName = pkgInfo.packageName.trim()
            if (pkgName.isEmpty()) return@mapNotNull null

            val vCode = PackageInfoCompat.getLongVersionCode(pkgInfo)
            val vName = pkgInfo.versionName?.trim().orEmpty().ifEmpty { vCode.toString() }
            val label = runCatching {
                packageManager.getApplicationLabel(appInfo).toString().trim()
            }.getOrNull().orEmpty().ifEmpty { pkgName }

            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
                (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0

            val sourcePath = appInfo.publicSourceDir ?: appInfo.sourceDir.orEmpty()
            val splitPaths = appInfo.splitPublicSourceDirs?.toList()
                ?: appInfo.splitSourceDirs?.toList()
                ?: emptyList()

            val apkBytes = computeApkFilesBytes(sourcePath, splitPaths)
            RawInstalledPackageInfo(
                packageName = pkgName,
                appLabel = label,
                versionName = vName,
                versionCode = vCode,
                isSystemApp = isSystem,
                sourceApkPath = sourcePath,
                splitApkPaths = splitPaths,
                totalApkBytes = apkBytes,
                firstInstallTimeMs = pkgInfo.firstInstallTime,
                lastUpdateTimeMs = pkgInfo.lastUpdateTime,
                storageUuid = appInfo.storageUuid ?: StorageManager.UUID_DEFAULT,
            )
        }
        return records to isRestricted
    }

    override fun readLastTimeUsedMap(nowMs: Long): Map<String, Long> {
        if (!hasUsageAccess()) return emptyMap()
        val usageStatsManager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return emptyMap()
        val lookbackStart = (nowMs - 365L * InstalledAppRecord.DAY_MS).coerceAtLeast(0L)
        val stats = runCatching {
            usageStatsManager.queryUsageStats(UsageStatsManager.INTERVAL_BEST, lookbackStart, nowMs)
        }.getOrNull().orEmpty()

        val map = HashMap<String, Long>(stats.size)
        for (entry in stats) {
            val pkg = entry.packageName ?: continue
            val existing = map[pkg] ?: 0L
            if (entry.lastTimeUsed > existing) {
                map[pkg] = entry.lastTimeUsed
            }
        }
        return map
    }

    override fun readStorageStats(packageName: String): PackageStorageSizeStats? {
        return readStorageStats(packageName, StorageManager.UUID_DEFAULT)
    }

    override fun readStorageStats(packageName: String, storageUuid: UUID): PackageStorageSizeStats? {
        if (!hasUsageAccess()) return null
        val statsManager = context.getSystemService(Context.STORAGE_STATS_SERVICE) as? StorageStatsManager
            ?: return null
        return runCatching {
            val storageStats = statsManager.queryStatsForPackage(
                storageUuid,
                packageName,
                Process.myUserHandle(),
            )
            PackageStorageSizeStats(
                appBytes = storageStats.appBytes,
                dataBytes = storageStats.dataBytes,
                cacheBytes = storageStats.cacheBytes,
            )
        }.getOrNull()
    }

    private fun computeApkFilesBytes(sourcePath: String, splitPaths: List<String>): Long {
        var total = 0L
        if (sourcePath.isNotEmpty()) {
            total += File(sourcePath).takeIf { it.isFile }?.length() ?: 0L
        }
        for (split in splitPaths) {
            total += File(split).takeIf { it.isFile }?.length() ?: 0L
        }
        return total
    }
}

/**
 * Mesin AppControl & Unused Apps Detector (v0.7.0):
 * - Membaca aplikasi terpasang + deteksi Split APK.
 * - Jika Usage Access aktif (Just-in-Time), membaca lastTimeUsed & StorageStatsManager.
 * - Menyaring aplikasi jarang dipakai berdasarkan ambang 30 / 60 / 90 hari.
 */
class AppControlAnalyzer(
    private val dataProvider: AppControlDataProvider,
    private val selfPackageName: String,
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() },
) {
    constructor(
        context: Context,
        nowMsProvider: () -> Long = { System.currentTimeMillis() },
    ) : this(
        dataProvider = AndroidAppControlDataProvider(context),
        selfPackageName = context.packageName,
        nowMsProvider = nowMsProvider,
    )

    suspend fun inspectInstalledApps(): AppControlSnapshot = withContext(Dispatchers.IO) {
        val nowMs = nowMsProvider()
        val hasUsageAccess = dataProvider.hasUsageAccess()
        val (rawPackages, isRestricted) = dataProvider.readInstalledPackages()
        val usageMap = if (hasUsageAccess) dataProvider.readLastTimeUsedMap(nowMs) else emptyMap()

        val targetPackages = rawPackages.filter { it.packageName != selfPackageName }
        val ipcSemaphore = Semaphore(permits = MAX_CONCURRENT_IPC)

        val records = coroutineScope {
            targetPackages.map { raw ->
                async(Dispatchers.IO) {
                    ensureActive()
                    val storageStats = if (hasUsageAccess) {
                        ipcSemaphore.withPermit {
                            ensureActive()
                            dataProvider.readStorageStats(raw.packageName, raw.storageUuid)
                        }
                    } else {
                        null
                    }
                    val lastUsed = if (hasUsageAccess) {
                        usageMap[raw.packageName] ?: 0L
                    } else {
                        null
                    }
                    val daysUnused = if (hasUsageAccess && lastUsed != null && lastUsed > 0L) {
                        ((nowMs - lastUsed).coerceAtLeast(0L) / InstalledAppRecord.DAY_MS).toInt()
                    } else {
                        null
                    }

                    InstalledAppRecord(
                        packageName = raw.packageName,
                        appLabel = raw.appLabel,
                        versionName = raw.versionName,
                        versionCode = raw.versionCode,
                        isSystemApp = raw.isSystemApp,
                        sourceApkPath = raw.sourceApkPath,
                        splitApkPaths = raw.splitApkPaths,
                        totalApkBytes = raw.totalApkBytes,
                        storageAppBytes = storageStats?.appBytes ?: 0L,
                        storageDataBytes = storageStats?.dataBytes ?: 0L,
                        storageCacheBytes = storageStats?.cacheBytes ?: 0L,
                        firstInstallTimeMs = raw.firstInstallTimeMs,
                        lastUpdateTimeMs = raw.lastUpdateTimeMs,
                        lastTimeUsedEpochMs = lastUsed,
                        daysSinceLastUsed = daysUnused,
                    )
                }
            }.awaitAll()
        }

        AppControlSnapshot(
            apps = records,
            hasUsageAccess = hasUsageAccess,
            isRestrictedByOem = isRestricted,
            capturedAtEpochMs = nowMs,
        )
    }

    companion object {
        private const val MAX_CONCURRENT_IPC = 3
        fun filterAndSort(
            session: AppControlUiSession,
            nowMs: Long = session.snapshot.capturedAtEpochMs,
        ): List<InstalledAppRecord> {
            val query = session.searchQuery.trim().lowercase(Locale.ROOT)
            val base = session.snapshot.apps.filter { app ->
                if (!session.includeSystemApps && app.isSystemApp) return@filter false
                if (query.isNotEmpty()) {
                    val matchesLabel = app.appLabel.lowercase(Locale.ROOT).contains(query)
                    val matchesPkg = app.packageName.lowercase(Locale.ROOT).contains(query)
                    if (!matchesLabel && !matchesPkg) return@filter false
                }
                when (session.activeTab) {
                    AppControlFilterTab.ALL_APPS -> true
                    AppControlFilterTab.UNUSED_APPS -> app.isUnused(
                        thresholdDays = session.unusedThresholdDays,
                        hasUsageAccess = session.snapshot.hasUsageAccess,
                        nowMs = nowMs,
                    )
                    AppControlFilterTab.LARGEST_APPS -> true
                    AppControlFilterTab.SPLIT_APKS -> app.isSplitApk
                }
            }

            val effectiveSort = if (session.activeTab == AppControlFilterTab.LARGEST_APPS) {
                AppControlSortOrder.LARGEST_SIZE
            } else {
                session.sortOrder
            }

            return when (effectiveSort) {
                AppControlSortOrder.LARGEST_SIZE -> base.sortedWith(
                    compareByDescending<InstalledAppRecord> { it.effectiveTotalBytes }
                        .thenBy { it.appLabel.lowercase(Locale.ROOT) },
                )
                AppControlSortOrder.LEAST_RECENTLY_USED -> base.sortedWith(
                    compareByDescending<InstalledAppRecord> { it.daysSinceLastUsed ?: Int.MAX_VALUE }
                        .thenBy { it.lastTimeUsedEpochMs ?: Long.MAX_VALUE }
                        .thenBy { it.appLabel.lowercase(Locale.ROOT) },
                )
                AppControlSortOrder.NAME_ASC -> base.sortedBy { it.appLabel.lowercase(Locale.ROOT) }
                AppControlSortOrder.NEWEST_INSTALLED -> base.sortedWith(
                    compareByDescending<InstalledAppRecord> { it.lastUpdateTimeMs }
                        .thenBy { it.appLabel.lowercase(Locale.ROOT) },
                )
            }
        }
    }
}
