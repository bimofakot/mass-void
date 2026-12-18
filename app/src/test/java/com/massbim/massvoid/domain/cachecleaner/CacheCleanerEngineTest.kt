package com.massbim.massvoid.domain.cachecleaner

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.massbim.massvoid.core.util.OemRomFamily
import com.massbim.massvoid.data.local.MassVoidDatabase
import com.massbim.massvoid.domain.appcontrol.RawInstalledPackageInfo
import com.massbim.massvoid.domain.scanner.ShizukuStatusSnapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CacheCleanerEngineTest {

    private lateinit var context: Context
    private lateinit var database: MassVoidDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = MassVoidDatabase.buildInMemoryForTest(context)
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun fakeProvider(
        hasUsageAccess: Boolean,
        sdkInt: Int = 34,
        accessibilityEnabled: Boolean = false,
        advancedProtectionEnabled: Boolean = false,
        shizukuReady: Boolean = false,
        oem: OemRomFamily = OemRomFamily.SAMSUNG_ONEUI,
        statsByPackage: MutableMap<String, AppCacheStat>,
    ): CacheStatsDataProvider {
        val pkgs = listOf(
            RawInstalledPackageInfo(
                packageName = "com.massbim.massvoid",
                appLabel = "Mass Void",
                versionName = "0.8.0",
                versionCode = 800L,
                isSystemApp = false,
                sourceApkPath = "/data/app/self.apk",
                splitApkPaths = emptyList(),
                totalApkBytes = 5_000_000L,
                firstInstallTimeMs = 1_000L,
                lastUpdateTimeMs = 2_000L,
            ),
            RawInstalledPackageInfo(
                packageName = "com.example.video",
                appLabel = "StreamBox",
                versionName = "4.0",
                versionCode = 40L,
                isSystemApp = false,
                sourceApkPath = "/data/app/video.apk",
                splitApkPaths = emptyList(),
                totalApkBytes = 40_000_000L,
                firstInstallTimeMs = 1_000L,
                lastUpdateTimeMs = 2_000L,
            ),
            RawInstalledPackageInfo(
                packageName = "com.example.notes",
                appLabel = "Alpha Notes",
                versionName = "1.2",
                versionCode = 12L,
                isSystemApp = false,
                sourceApkPath = "/data/app/notes.apk",
                splitApkPaths = emptyList(),
                totalApkBytes = 10_000_000L,
                firstInstallTimeMs = 1_000L,
                lastUpdateTimeMs = 2_000L,
            ),
            RawInstalledPackageInfo(
                packageName = "com.android.systemui",
                appLabel = "System UI",
                versionName = "14",
                versionCode = 34L,
                isSystemApp = true,
                sourceApkPath = "/system/priv-app/SystemUI.apk",
                splitApkPaths = emptyList(),
                totalApkBytes = 30_000_000L,
                firstInstallTimeMs = 1_000L,
                lastUpdateTimeMs = 2_000L,
            ),
        )

        return object : CacheStatsDataProvider {
            override fun hasUsageAccess(): Boolean = hasUsageAccess
            override fun readInstalledPackages(): Pair<List<RawInstalledPackageInfo>, Boolean> = pkgs to false
            override fun readAppCacheStat(packageName: String): AppCacheStat? =
                if (hasUsageAccess) statsByPackage[packageName] else null
            override fun isAccessibilityServiceEnabled(): Boolean = accessibilityEnabled
            override fun isAdvancedProtectionEnabled(): Boolean = advancedProtectionEnabled
            override fun inspectShizukuStatus(): ShizukuStatusSnapshot = ShizukuStatusSnapshot(
                isAppInstalled = shizukuReady,
                isBinderAlive = shizukuReady,
                isPermissionGranted = shizukuReady,
            )
            override fun detectOemFamily(): OemRomFamily = oem
            override fun sdkInt(): Int = sdkInt
        }
    }

    @Test
    fun `CacheStatsReader exposes exact StorageStatsManager cacheBytes and Android 13-17 protection flags`() = runTest {
        val statsMap = mutableMapOf(
            "com.example.video" to AppCacheStat(cacheBytes = 180_000_000L, externalCacheBytes = 50_000_000L, appBytes = 40_000_000L, dataBytes = 10_000_000L),
            "com.example.notes" to AppCacheStat(cacheBytes = 0L, externalCacheBytes = 0L, appBytes = 10_000_000L, dataBytes = 2_000_000L),
            "com.android.systemui" to AppCacheStat(cacheBytes = 25_000_000L, externalCacheBytes = 0L, appBytes = 30_000_000L, dataBytes = 1_000_000L),
        )

        val readerRestricted = CacheStatsReader(
            dataProvider = fakeProvider(
                hasUsageAccess = true,
                sdkInt = 34,
                accessibilityEnabled = false,
                advancedProtectionEnabled = false,
                statsByPackage = statsMap,
            ),
            selfPackageName = "com.massbim.massvoid",
        )
        val snap = readerRestricted.readSnapshot()
        assertTrue(snap.hasUsageAccess)
        assertEquals(180_000_000L, snap.totalReclaimableCacheBytes)
        assertTrue(snap.protectionState.isRestrictedSettingsRelevant)
        assertFalse(snap.protectionState.isBatchAccessibilityBlockedBySystem)
        assertEquals(OemRomFamily.SAMSUNG_ONEUI, snap.oemGuide.oemFamily)

        val sessionDefault = CacheCleanerUiSession(snapshot = snap)
        val filtered = CacheStatsReader.filterAndSort(sessionDefault)
        assertEquals(listOf("com.example.video"), filtered.map { it.packageName })

        // Android 17 Advanced Protection Active blocks batch accessibility fallback honestly
        val readerAdvProt = CacheStatsReader(
            dataProvider = fakeProvider(
                hasUsageAccess = true,
                sdkInt = 37,
                accessibilityEnabled = true,
                advancedProtectionEnabled = true,
                statsByPackage = statsMap,
            ),
            selfPackageName = "com.massbim.massvoid",
        )
        val advSnap = readerAdvProt.readSnapshot()
        assertTrue(advSnap.protectionState.isAdvancedProtectionEnabled)
        assertTrue(advSnap.protectionState.isBatchAccessibilityBlockedBySystem)
        assertFalse(advSnap.protectionState.canRunAccessibilityBatch)
    }

    @Test
    fun `BatchCacheCleanCoordinator enforces 15s auto-stop watchdog and records verified savings`() = runTest {
        val statsMap = mutableMapOf(
            "com.example.video" to AppCacheStat(150_000_000L, 0L, 40_000_000L, 1_000L),
            "com.example.notes" to AppCacheStat(20_000_000L, 0L, 10_000_000L, 1_000L),
        )
        val reader = CacheStatsReader(
            dataProvider = fakeProvider(
                hasUsageAccess = true,
                accessibilityEnabled = true,
                statsByPackage = statsMap,
            ),
            selfPackageName = "com.massbim.massvoid",
            ioDispatcher = StandardTestDispatcher(testScheduler),
        )

        val targets = listOf(
            AppCacheRecord("com.example.video", "StreamBox", "4.0", false, 150_000_000L, 0L, 40_000_000L, 1_000L),
            AppCacheRecord("com.example.notes", "Alpha Notes", "1.2", false, 20_000_000L, 0L, 10_000_000L, 1_000L),
        )

        val coordinator = BatchCacheCleanCoordinator(
            cacheStatsReader = reader,
            cleanupHistoryDao = database.cleanupHistoryDao(),
            launchAppDetails = { true },
            shizukuTrimRunner = { false },
            perAppTimeoutMs = 15_000L,
            settleDelayAfterClickMs = 0L,
            nowMsProvider = { 500_000L },
        )

        lateinit var summary: CacheCleanSessionSummary
        val job = launch {
            summary = coordinator.runAccessibilityBatch(targets)
        }

        // Jalankan event awal -> masuk StreamBox
        runCurrent()
        assertTrue(coordinator.isBatchSessionActive())
        assertEquals("com.example.video", coordinator.currentTargetPackage())

        // Simulasikan AccessibilityService mengetuk Hapus cache & cache turun menjadi 0
        statsMap["com.example.video"] = AppCacheStat(0L, 0L, 40_000_000L, 1_000L)
        coordinator.notifyClearCacheClicked("com.example.video")
        runCurrent()

        // Sekarang masuk app kedua (Alpha Notes), tapi biarkan macet hingga batas auto-stop 15 detik!
        assertEquals("com.example.notes", coordinator.currentTargetPackage())
        advanceTimeBy(15_100L)
        runCurrent()

        job.join()

        assertFalse(coordinator.isBatchSessionActive())
        assertEquals(2, summary.processedCount)
        assertEquals(1, summary.clearedCount)
        assertEquals(1, summary.timedOutCount)
        assertEquals(150_000_000L, summary.reclaimedBytes)

        val history = database.cleanupHistoryDao().observeAll().first()
        assertEquals(1, history.size)
        assertEquals("APP_CACHE_CLEANER", history.first().category)
        assertEquals(150_000_000L, history.first().reclaimedBytes)
    }

    @Test
    fun `Shizuku batch trims cache honestly via StorageStatsManager delta and persists history`() = runTest {
        val statsMap = mutableMapOf(
            "com.example.video" to AppCacheStat(100_000_000L, 60_000_000L, 40_000_000L, 1_000L),
        )
        val reader = CacheStatsReader(
            dataProvider = fakeProvider(
                hasUsageAccess = true,
                shizukuReady = true,
                statsByPackage = statsMap,
            ),
            selfPackageName = "com.massbim.massvoid",
            ioDispatcher = StandardTestDispatcher(testScheduler),
        )
        val coordinator = BatchCacheCleanCoordinator(
            cacheStatsReader = reader,
            cleanupHistoryDao = database.cleanupHistoryDao(),
            launchAppDetails = { true },
            shizukuTrimRunner = { pkgs ->
                if ("com.example.video" in pkgs) {
                    // Simulasi cache eksternal 60 MB terpangkas oleh Shizuku
                    statsMap["com.example.video"] = AppCacheStat(40_000_000L, 0L, 40_000_000L, 1_000L)
                    true
                } else {
                    false
                }
            },
            nowMsProvider = { 900_000L },
        )

        val summary = coordinator.runShizukuBatch(
            listOf(AppCacheRecord("com.example.video", "StreamBox", "4.0", false, 100_000_000L, 60_000_000L, 40_000_000L, 1_000L)),
        )
        assertEquals(1, summary.clearedCount)
        assertEquals(60_000_000L, summary.reclaimedBytes)

        val history = database.cleanupHistoryDao().observeAll().first()
        assertEquals(1, history.size)
        assertEquals(CacheCleanerMode.SHIZUKU_BATCH.name, history.first().trashMode)
    }
}
