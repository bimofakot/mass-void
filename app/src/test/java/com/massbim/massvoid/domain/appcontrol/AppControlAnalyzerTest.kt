package com.massbim.massvoid.domain.appcontrol

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.massbim.massvoid.domain.PathSecurityGuards
import com.massbim.massvoid.domain.WhitelistMatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppControlAnalyzerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    private fun fakeProvider(
        hasUsageAccess: Boolean,
        isRestricted: Boolean = false,
        packages: List<RawInstalledPackageInfo>,
        usageMap: Map<String, Long> = emptyMap(),
        storageMap: Map<String, PackageStorageSizeStats> = emptyMap(),
    ): AppControlDataProvider {
        return object : AppControlDataProvider {
            override fun hasUsageAccess(): Boolean = hasUsageAccess
            override fun readInstalledPackages(): Pair<List<RawInstalledPackageInfo>, Boolean> = packages to isRestricted
            override fun readLastTimeUsedMap(nowMs: Long): Map<String, Long> = usageMap
            override fun readStorageStats(packageName: String): PackageStorageSizeStats? = storageMap[packageName]
        }
    }

    @Test
    fun `Unused Apps detector honors Usage Access, 30-60-90 day thresholds, system toggle, and OEM notice`() = runTest {
        val nowMs = 1_766_000_000_000L
        val dayMs = InstalledAppRecord.DAY_MS

        val packages = listOf(
            RawInstalledPackageInfo(
                packageName = "com.massbim.massvoid",
                appLabel = "Mass Void",
                versionName = "0.7.0",
                versionCode = 700L,
                isSystemApp = false,
                sourceApkPath = "/data/app/self.apk",
                splitApkPaths = emptyList(),
                totalApkBytes = 5_000_000L,
                firstInstallTimeMs = nowMs - 100 * dayMs,
                lastUpdateTimeMs = nowMs - 1 * dayMs,
            ),
            RawInstalledPackageInfo(
                packageName = "com.example.recent",
                appLabel = "Chat Daily",
                versionName = "2.1.0",
                versionCode = 21L,
                isSystemApp = false,
                sourceApkPath = "/data/app/recent/base.apk",
                splitApkPaths = emptyList(),
                totalApkBytes = 20_000_000L,
                firstInstallTimeMs = nowMs - 150 * dayMs,
                lastUpdateTimeMs = nowMs - 2 * dayMs,
            ),
            RawInstalledPackageInfo(
                packageName = "com.example.unused45",
                appLabel = "Travel Note",
                versionName = "1.4.0",
                versionCode = 14L,
                isSystemApp = false,
                sourceApkPath = "/data/app/unused45/base.apk",
                splitApkPaths = listOf("/data/app/unused45/split_config.arm64_v8a.apk"),
                totalApkBytes = 30_000_000L,
                firstInstallTimeMs = nowMs - 120 * dayMs,
                lastUpdateTimeMs = nowMs - 45 * dayMs,
            ),
            RawInstalledPackageInfo(
                packageName = "com.example.unused95",
                appLabel = "Legacy Game",
                versionName = "3.0.0",
                versionCode = 30L,
                isSystemApp = false,
                sourceApkPath = "/data/app/unused95/base.apk",
                splitApkPaths = emptyList(),
                totalApkBytes = 100_000_000L,
                firstInstallTimeMs = nowMs - 200 * dayMs,
                lastUpdateTimeMs = nowMs - 100 * dayMs,
            ),
            RawInstalledPackageInfo(
                packageName = "com.android.system.tool",
                appLabel = "System Updater",
                versionName = "1.0",
                versionCode = 1L,
                isSystemApp = true,
                sourceApkPath = "/system/app/sys.apk",
                splitApkPaths = emptyList(),
                totalApkBytes = 10_000_000L,
                firstInstallTimeMs = nowMs - 300 * dayMs,
                lastUpdateTimeMs = nowMs - 300 * dayMs,
            ),
        )

        // Tanpa Usage Access -> tab UNUSED_APPS harus kosong secara jujur
        val noPermAnalyzer = AppControlAnalyzer(
            dataProvider = fakeProvider(
                hasUsageAccess = false,
                isRestricted = true,
                packages = packages,
            ),
            selfPackageName = "com.massbim.massvoid",
            nowMsProvider = { nowMs },
        )
        val noPermSnapshot = noPermAnalyzer.inspectInstalledApps()
        assertFalse(noPermSnapshot.hasUsageAccess)
        assertTrue(noPermSnapshot.isRestrictedByOem)
        // Paket diri sendiri disaring dari daftar
        assertFalse(noPermSnapshot.apps.any { it.packageName == "com.massbim.massvoid" })
        val noPermUnused = AppControlAnalyzer.filterAndSort(
            AppControlUiSession(snapshot = noPermSnapshot, activeTab = AppControlFilterTab.UNUSED_APPS),
        )
        assertTrue(noPermUnused.isEmpty())

        // Dengan Usage Access -> baca StorageStatsManager & lastTimeUsed
        val withPermAnalyzer = AppControlAnalyzer(
            dataProvider = fakeProvider(
                hasUsageAccess = true,
                packages = packages,
                usageMap = mapOf(
                    "com.example.recent" to nowMs - 3 * dayMs,
                    "com.example.unused45" to nowMs - 45 * dayMs,
                    "com.example.unused95" to nowMs - 95 * dayMs,
                ),
                storageMap = mapOf(
                    "com.example.unused45" to PackageStorageSizeStats(30_000_000L, 12_000_000L, 3_000_000L),
                ),
            ),
            selfPackageName = "com.massbim.massvoid",
            nowMsProvider = { nowMs },
        )

        val permSnapshot = withPermAnalyzer.inspectInstalledApps()
        assertTrue(permSnapshot.hasUsageAccess)

        // Ambang 30 hari: unused95 & unused45
        val unused30 = AppControlAnalyzer.filterAndSort(
            AppControlUiSession(
                snapshot = permSnapshot,
                activeTab = AppControlFilterTab.UNUSED_APPS,
                unusedThresholdDays = 30,
                sortOrder = AppControlSortOrder.LEAST_RECENTLY_USED,
            ),
        )
        assertEquals(listOf("com.example.unused95", "com.example.unused45"), unused30.map { it.packageName })
        assertEquals(45_000_000L, unused30[1].effectiveTotalBytes)

        // Ambang 90 hari: hanya unused95
        val unused90 = AppControlAnalyzer.filterAndSort(
            AppControlUiSession(
                snapshot = permSnapshot,
                activeTab = AppControlFilterTab.UNUSED_APPS,
                unusedThresholdDays = 90,
            ),
        )
        assertEquals(listOf("com.example.unused95"), unused90.map { it.packageName })

        // Tab Split APK
        val splitOnly = AppControlAnalyzer.filterAndSort(
            AppControlUiSession(snapshot = permSnapshot, activeTab = AppControlFilterTab.SPLIT_APKS),
        )
        assertEquals(listOf("com.example.unused45"), splitOnly.map { it.packageName })

        // Toggle aplikasi sistem
        val withSystem = AppControlAnalyzer.filterAndSort(
            AppControlUiSession(snapshot = permSnapshot, includeSystemApps = true, searchQuery = "system"),
        )
        assertEquals(listOf("com.android.system.tool"), withSystem.map { it.packageName })
    }

    @Test
    fun `ApkExtractor exports single APK and Split APK apks bundle cleanly with FileProvider sharing`() = runTest {
        val srcDir = tempFolder.newFolder("apk_sources")
        val exportDir = tempFolder.newFolder("Download_MassVoid_APKs")

        val baseApk = File(srcDir, "base.apk").apply { writeBytes("SINGLE_APK_BYTES_1234".toByteArray()) }
        val splitArm = File(srcDir, "split_config.arm64_v8a.apk").apply { writeBytes("SPLIT_ARM_BYTES".toByteArray()) }
        val splitId = File(srcDir, "split_config.id.apk").apply { writeBytes("SPLIT_ID_BYTES".toByteArray()) }

        // 1. Single APK export
        val singleApp = InstalledAppRecord(
            packageName = "com.example.single",
            appLabel = "Catat Cepat!",
            versionName = "1.2.3",
            versionCode = 12L,
            isSystemApp = false,
            sourceApkPath = baseApk.absolutePath,
            splitApkPaths = emptyList(),
            totalApkBytes = baseApk.length(),
            storageAppBytes = baseApk.length(),
            storageDataBytes = 0L,
            storageCacheBytes = 0L,
            firstInstallTimeMs = 1_000L,
            lastUpdateTimeMs = 2_000L,
            lastTimeUsedEpochMs = null,
            daysSinceLastUsed = null,
        )
        val singleOutcome = ApkExtractor.extractToDownloads(
            context = context,
            app = singleApp,
            overrideExportDir = exportDir,
        )
        assertTrue(singleOutcome is ApkExtractionOutcome.Success)
        singleOutcome as ApkExtractionOutcome.Success
        assertFalse(singleOutcome.isSplitBundle)
        assertEquals("Catat_Cepat_v1.2.3.apk", singleOutcome.displayFileName)
        assertEquals("SINGLE_APK_BYTES_1234", File(exportDir, singleOutcome.displayFileName).readText())

        // 2. Split APK Bundle (.apks ZIP) export
        val splitApp = singleApp.copy(
            packageName = "com.example.bundle",
            appLabel = "App Bundle Pro",
            versionName = "2.0.0",
            splitApkPaths = listOf(splitArm.absolutePath, splitId.absolutePath),
        )
        val bundleOutcome = ApkExtractor.extractToDownloads(
            context = context,
            app = splitApp,
            overrideExportDir = exportDir,
        )
        assertTrue(bundleOutcome is ApkExtractionOutcome.Success)
        bundleOutcome as ApkExtractionOutcome.Success
        assertTrue(bundleOutcome.isSplitBundle)
        assertTrue(bundleOutcome.displayFileName.endsWith(".apks"))

        val bundleZipFile = File(exportDir, bundleOutcome.displayFileName)
        ZipFile(bundleZipFile).use { zip ->
            val entryNames = zip.entries().toList().map { it.name }.toSet()
            assertEquals(
                setOf("base.apk", "split_config.arm64_v8a.apk", "split_config.id.apk"),
                entryNames,
            )
            val baseContent = zip.getInputStream(zip.getEntry("base.apk")).readBytes().decodeToString()
            assertEquals("SINGLE_APK_BYTES_1234", baseContent)
        }

        // 3. FileProvider URI sharing
        // androidx.core:core:1.20.0 FileProvider.SimplePathStrategy.belongsToRoot hardcodes '/'
        // against File.getCanonicalPath() ('\\' on Windows). Run real FileProvider on POSIX/CI,
        // and verify the exact same extracted_apks root boundary + authority on Windows JVM tests.
        val sharePair = if (File.separatorChar == '\\') {
            ApkExtractor.prepareShareUri(context, splitApp) { ctx, authority, file ->
                val expectedDir = File(ctx.cacheDir, "extracted_apks")
                val fileCanonical = WhitelistMatcher.toCanonicalPath(file)
                val rootCanonical = WhitelistMatcher.toCanonicalPath(expectedDir)
                assertTrue(file.isFile && file.length() > 0L)
                assertTrue(PathSecurityGuards.isWithinRoot(fileCanonical, rootCanonical))
                assertEquals("${ctx.packageName}.fileprovider", authority)
                Uri.parse("content://$authority/extracted_apks/${Uri.encode(file.name)}")
            }
        } else {
            ApkExtractor.prepareShareUri(context, splitApp)
        }
        assertTrue(sharePair != null)
        assertEquals("application/zip", sharePair!!.second)
        assertTrue(sharePair.first.toString().contains("com.massbim.massvoid.fileprovider"))
    }
}
