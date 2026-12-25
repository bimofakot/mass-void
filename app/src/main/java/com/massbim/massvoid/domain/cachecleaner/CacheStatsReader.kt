package com.massbim.massvoid.domain.cachecleaner

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.usage.StorageStatsManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Process
import android.os.storage.StorageManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import com.massbim.massvoid.core.util.OemBatteryDetector
import com.massbim.massvoid.core.util.OemRomFamily
import com.massbim.massvoid.domain.appcontrol.AndroidAppControlDataProvider
import com.massbim.massvoid.domain.appcontrol.RawInstalledPackageInfo
import com.massbim.massvoid.domain.appcontrol.UsageAccessHelper
import com.massbim.massvoid.domain.scanner.ShizukuBridge
import com.massbim.massvoid.domain.scanner.ShizukuStatusSnapshot
import com.massbim.massvoid.service.CacheCleanerAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID

interface CacheStatsDataProvider {
    fun hasUsageAccess(): Boolean
    fun readInstalledPackages(): Pair<List<RawInstalledPackageInfo>, Boolean>
    fun readAppCacheStat(packageName: String): AppCacheStat?
    fun readAppCacheStat(packageName: String, storageUuid: UUID): AppCacheStat? =
        readAppCacheStat(packageName)
    fun resolveStorageUuid(packageName: String): UUID = StorageManager.UUID_DEFAULT
    fun isAccessibilityServiceEnabled(): Boolean
    fun isAdvancedProtectionEnabled(): Boolean
    fun inspectShizukuStatus(): ShizukuStatusSnapshot
    fun detectOemFamily(): OemRomFamily
    fun sdkInt(): Int
}

class AndroidCacheStatsDataProvider(
    private val context: Context,
) : CacheStatsDataProvider {

    private val appControlProvider = AndroidAppControlDataProvider(context)

    override fun hasUsageAccess(): Boolean = UsageAccessHelper.hasUsageAccessPermission(context)

    override fun readInstalledPackages(): Pair<List<RawInstalledPackageInfo>, Boolean> =
        appControlProvider.readInstalledPackages()

    override fun resolveStorageUuid(packageName: String): UUID {
        return runCatching {
            val pm = context.packageManager
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, android.content.pm.PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
            appInfo.storageUuid ?: StorageManager.UUID_DEFAULT
        }.getOrDefault(StorageManager.UUID_DEFAULT)
    }

    override fun readAppCacheStat(packageName: String): AppCacheStat? {
        return readAppCacheStat(packageName, resolveStorageUuid(packageName))
    }

    override fun readAppCacheStat(packageName: String, storageUuid: UUID): AppCacheStat? {
        if (!hasUsageAccess()) return null
        val statsManager = context.getSystemService(Context.STORAGE_STATS_SERVICE) as? StorageStatsManager
            ?: return null
        return runCatching {
            val stats = statsManager.queryStatsForPackage(
                storageUuid,
                packageName,
                Process.myUserHandle(),
            )
            val extCache = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                stats.externalCacheBytes.coerceAtLeast(0L)
            } else {
                0L
            }
            AppCacheStat(
                cacheBytes = stats.cacheBytes.coerceAtLeast(0L),
                externalCacheBytes = extCache,
                appBytes = stats.appBytes.coerceAtLeast(0L),
                dataBytes = stats.dataBytes.coerceAtLeast(0L),
            )
        }.getOrNull()
    }

    override fun isAccessibilityServiceEnabled(): Boolean {
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        val targetComponent = ComponentName(context, CacheCleanerAccessibilityService::class.java)
        val flattened = targetComponent.flattenToString()
        val shortFlattened = targetComponent.flattenToShortString()

        val activeViaAm = runCatching {
            am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                ?.any { info ->
                    val serviceId = info.id.orEmpty()
                    serviceId.equals(flattened, ignoreCase = true) ||
                        serviceId.equals(shortFlattened, ignoreCase = true)
                } ?: false
        }.getOrDefault(false)
        if (activeViaAm) return true

        val enabledServices = runCatching {
            Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ).orEmpty()
        }.getOrDefault("")
        if (enabledServices.isBlank()) return false
        return enabledServices.split(':').any { entry ->
            entry.equals(flattened, ignoreCase = true) ||
                entry.equals(shortFlattened, ignoreCase = true)
        }
    }

    override fun isAdvancedProtectionEnabled(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) {
            return false
        }
        return runCatching {
            val serviceObj = context.getSystemService(Context.ADVANCED_PROTECTION_SERVICE)
            val mgr = serviceObj as? android.security.advancedprotection.AdvancedProtectionManager
            mgr?.isAdvancedProtectionEnabled == true
        }.getOrDefault(false)
    }

    override fun inspectShizukuStatus(): ShizukuStatusSnapshot = ShizukuBridge.inspectStatus(context)

    override fun detectOemFamily(): OemRomFamily = OemBatteryDetector.detectOemFamily()

    override fun sdkInt(): Int = Build.VERSION.SDK_INT
}

/**
 * Pembaca ukuran cache aplikasi asli via StorageStatsManager (PACKAGE_USAGE_STATS)
 * beserta pemeriksaan status Restricted Settings Android 13+, Advanced Protection Mode Android 17,
 * dan panduan langkah spesifik merk ROM.
 */
class CacheStatsReader(
    private val dataProvider: CacheStatsDataProvider,
    private val selfPackageName: String,
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() },
    private val ioDispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.IO,
) {
    constructor(
        context: Context,
        nowMsProvider: () -> Long = { System.currentTimeMillis() },
    ) : this(
        dataProvider = AndroidCacheStatsDataProvider(context),
        selfPackageName = context.packageName,
        nowMsProvider = nowMsProvider,
        ioDispatcher = Dispatchers.IO,
    )

    suspend fun readSnapshot(): CacheCleanerSnapshot = withContext(ioDispatcher) {
        val hasUsageAccess = dataProvider.hasUsageAccess()
        val (packages, isOemRestricted) = dataProvider.readInstalledPackages()
        val oem = dataProvider.detectOemFamily()
        val sdk = dataProvider.sdkInt()
        val accessibilityEnabled = dataProvider.isAccessibilityServiceEnabled()
        val advancedProtection = dataProvider.isAdvancedProtectionEnabled()
        val shizukuStatus = dataProvider.inspectShizukuStatus()

        val targetPackages = packages.filter { it.packageName != selfPackageName }
        val ipcSemaphore = Semaphore(permits = MAX_CONCURRENT_IPC)

        val apps = coroutineScope {
            targetPackages.map { raw ->
                async(ioDispatcher) {
                    ensureActive()
                    val stats = if (hasUsageAccess) {
                        ipcSemaphore.withPermit {
                            ensureActive()
                            dataProvider.readAppCacheStat(raw.packageName, raw.storageUuid)
                        }
                    } else {
                        null
                    }
                    AppCacheRecord(
                        packageName = raw.packageName,
                        appLabel = raw.appLabel,
                        versionName = raw.versionName,
                        isSystemApp = raw.isSystemApp,
                        cacheBytes = stats?.cacheBytes ?: 0L,
                        externalCacheBytes = stats?.externalCacheBytes ?: 0L,
                        appBytes = stats?.appBytes ?: raw.totalApkBytes,
                        dataBytes = stats?.dataBytes ?: 0L,
                    )
                }
            }.awaitAll()
        }.sortedWith(
            compareByDescending<AppCacheRecord> { it.cacheBytes }
                .thenBy { it.appLabel.lowercase(Locale.ROOT) },
        )

        val totalUserCache = apps
            .filter { !it.isSystemApp }
            .sumOf { it.cacheBytes }

        val protectionState = DeviceProtectionState(
            androidSdkInt = sdk,
            isRestrictedSettingsRelevant = sdk >= Build.VERSION_CODES.TIRAMISU && !accessibilityEnabled,
            isAdvancedProtectionEnabled = advancedProtection,
            isAccessibilityEnabled = accessibilityEnabled,
            shizukuStatus = shizukuStatus,
        )

        CacheCleanerSnapshot(
            hasUsageAccess = hasUsageAccess,
            apps = apps,
            totalReclaimableCacheBytes = totalUserCache,
            oemQueryRestricted = isOemRestricted,
            protectionState = protectionState,
            oemGuide = buildOemGuide(oem),
            scannedAtMs = nowMsProvider(),
        )
    }

    suspend fun measureAppCacheBytes(packageName: String): Long? = withContext(ioDispatcher) {
        val storageUuid = dataProvider.resolveStorageUuid(packageName)
        dataProvider.readAppCacheStat(packageName, storageUuid)?.cacheBytes
    }

    companion object {
        private const val MAX_CONCURRENT_IPC = 3
        fun filterAndSort(session: CacheCleanerUiSession): List<AppCacheRecord> {
            val query = session.searchQuery.trim().lowercase(Locale.ROOT)
            val filtered = session.snapshot.apps.filter { app ->
                val systemOk = session.includeSystemApps || !app.isSystemApp
                val cacheOk = !session.onlyClearableCache || !session.snapshot.hasUsageAccess || app.cacheBytes > 0L
                val searchOk = query.isEmpty() ||
                    app.appLabel.lowercase(Locale.ROOT).contains(query) ||
                    app.packageName.lowercase(Locale.ROOT).contains(query)
                systemOk && cacheOk && searchOk
            }

            return when (session.sortOrder) {
                CacheCleanerSortOrder.LARGEST_CACHE -> filtered.sortedWith(
                    compareByDescending<AppCacheRecord> { it.cacheBytes }
                        .thenBy { it.appLabel.lowercase(Locale.ROOT) },
                )
                CacheCleanerSortOrder.NAME_ASC -> filtered.sortedBy {
                    it.appLabel.lowercase(Locale.ROOT)
                }
            }
        }

        fun buildOemGuide(oem: OemRomFamily): OemCacheGuide = when (oem) {
            OemRomFamily.XIAOMI_HYPEROS -> OemCacheGuide(
                oemFamily = oem,
                step1StorageLabel = "Penyimpanan (Storage)",
                step2ClearCacheLabel = "Bersihkan data → Bersihkan cache (JANGAN pilih Hapus semua data)",
                extraTip = "Di HyperOS/MIUI, tombol Bersihkan cache muncul setelah mengetuk ikon sapu atau baris Penyimpanan.",
            )
            OemRomFamily.SAMSUNG_ONEUI -> OemCacheGuide(
                oemFamily = oem,
                step1StorageLabel = "Penyimpanan (Storage)",
                step2ClearCacheLabel = "Hapus memori / Clear cache (pojok kanan bawah)",
                extraTip = "One UI sering menyebut 'Hapus cache' atau 'Hapus memori' di kanan bawah layar Penyimpanan.",
            )
            OemRomFamily.OPPO_COLOROS -> OemCacheGuide(
                oemFamily = oem,
                step1StorageLabel = "Penggunaan penyimpanan (Storage usage)",
                step2ClearCacheLabel = "Hapus cache (Clear cache)",
                extraTip = "ColorOS / Realme UI menempatkan tombol Hapus cache langsung di bawah grafik Penggunaan penyimpanan.",
            )
            OemRomFamily.VIVO_FUNTOUCH -> OemCacheGuide(
                oemFamily = oem,
                step1StorageLabel = "Penyimpanan & cache (Storage & cache)",
                step2ClearCacheLabel = "Hapus cache (Clear cache)",
                extraTip = "FuntouchOS / OriginOS menyediakan tombol Hapus cache terpisah dari Hapus penyimpanan.",
            )
            OemRomFamily.AOSP_OTHER -> OemCacheGuide(
                oemFamily = oem,
                step1StorageLabel = "Penyimpanan & cache (Storage & cache)",
                step2ClearCacheLabel = "Hapus cache (Clear cache)",
                extraTip = "Pada Android standar, ketuk Penyimpanan & cache lalu pilih ikon tempat sampah bertuliskan Hapus cache.",
            )
        }
    }
}
