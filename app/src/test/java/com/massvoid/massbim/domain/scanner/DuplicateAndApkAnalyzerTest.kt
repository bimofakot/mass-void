package com.massvoid.massbim.domain.scanner

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.massvoid.massbim.data.local.MassVoidDatabase
import com.massvoid.massbim.domain.WhitelistMatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DuplicateAndApkAnalyzerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var database: MassVoidDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = MassVoidDatabase.buildInMemoryForTest(context)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `ExactDuplicateFinder locks DCIM Camera copy as protected original and falls back to oldest timestamp`() = runTest {
        val root = tempFolder.newFolder("dup_root")
        val cameraDir = File(root, "DCIM/Camera").apply { assertTrue(mkdirs()) }
        val downloadDir = File(root, "Download").apply { assertTrue(mkdirs()) }
        val telegramDir = File(root, "Telegram").apply { assertTrue(mkdirs()) }

        // Grup 1: salinan di Download lebih tua, tapi salinan di DCIM/Camera wajib diprioritaskan sebagai Asli (Dilindungi)
        val payloadCamera = ByteArray(4096) { (it % 127).toByte() }
        val oldDownloadCopy = File(downloadDir, "IMG_old_dl.jpg").apply {
            writeBytes(payloadCamera)
            assertTrue(setLastModified(1_600_000_000_000L))
        }
        val newerCameraCopy = File(cameraDir, "IMG_cam.jpg").apply {
            writeBytes(payloadCamera)
            assertTrue(setLastModified(1_700_000_000_000L))
        }

        // Grup 2: tidak ada di DCIM/Camera -> pilih yang paling lama dimodifikasi
        val payloadDocs = ByteArray(2048) { (it % 61).toByte() }
        val oldestDoc = File(downloadDir, "manual_v1.pdf").apply {
            writeBytes(payloadDocs)
            assertTrue(setLastModified(1_500_000_000_000L))
        }
        val newerDoc = File(telegramDir, "manual_v1_copy.pdf").apply {
            writeBytes(payloadDocs)
            assertTrue(setLastModified(1_650_000_000_000L))
        }

        val finder = ExactDuplicateFinder(
            fileHashCacheDao = database.fileHashCacheDao(),
            nowMsProvider = { 1_765_900_000_000L },
        )

        val result = finder.analyze(
            rootDirectory = root,
            volumeLabel = "Internal",
            whitelistedPaths = emptySet(),
        )

        val byPath = result.items.associateBy { it.canonicalPath }
        val camItem = byPath[WhitelistMatcher.toCanonicalPath(newerCameraCopy)]!!
        val dlCopyItem = byPath[WhitelistMatcher.toCanonicalPath(oldDownloadCopy)]!!
        val oldestDocItem = byPath[WhitelistMatcher.toCanonicalPath(oldestDoc)]!!
        val newerDocItem = byPath[WhitelistMatcher.toCanonicalPath(newerDoc)]!!

        // Grup 1 checks
        assertTrue(camItem.isProtectedOriginal)
        assertFalse(camItem.isDefaultChecked)
        assertEquals(JunkFindingKind.DUPLICATE_ORIGINAL, camItem.kind)
        assertEquals("Asli (Dilindungi)", camItem.groupBadgeLabel)

        assertFalse(dlCopyItem.isProtectedOriginal)
        assertFalse(dlCopyItem.isDefaultChecked)
        assertEquals(ScanZone.REVIEW, dlCopyItem.zone)
        assertEquals(JunkFindingKind.DUPLICATE_COPY, dlCopyItem.kind)

        // Grup 2 checks
        assertTrue(oldestDocItem.isProtectedOriginal)
        assertFalse(oldestDocItem.isDefaultChecked)
        assertEquals(JunkFindingKind.DUPLICATE_ORIGINAL, oldestDocItem.kind)

        assertFalse(newerDocItem.isProtectedOriginal)
        assertFalse(newerDocItem.isDefaultChecked)
        assertEquals(ScanZone.REVIEW, newerDocItem.zone)
        assertEquals(JunkFindingKind.DUPLICATE_COPY, newerDocItem.kind)
    }

    @Test
    fun `SmartApkAnalyzer classifies installed obsolete APKs as SAFE, newer or uninstalled as REVIEW, and flags OEM restriction`() = runTest {
        val root = tempFolder.newFolder("apk_root")
        val downloadDir = File(root, "Download").apply { assertTrue(mkdirs()) }

        val sameVerApk = File(downloadDir, "app_same_v10.apk").apply { writeBytes(ByteArray(1024)) }
        val olderVerApk = File(downloadDir, "app_older_v5.apk").apply { writeBytes(ByteArray(1024)) }
        val newerVerApk = File(downloadDir, "app_newer_v12.apk").apply { writeBytes(ByteArray(1024)) }
        val notInstalledApk = File(downloadDir, "app_new.apk").apply { writeBytes(ByteArray(1024)) }

        val fakeInspector = object : ApkPackageInspector {
            override fun readArchiveInfo(apkCanonicalPath: String): ApkArchiveMetadata? {
                return when {
                    apkCanonicalPath.endsWith("app_same_v10.apk") ->
                        ApkArchiveMetadata("com.example.installed", "1.0", 10L, "App Installed")
                    apkCanonicalPath.endsWith("app_older_v5.apk") ->
                        ApkArchiveMetadata("com.example.installed", "0.5", 5L, "App Installed")
                    apkCanonicalPath.endsWith("app_newer_v12.apk") ->
                        ApkArchiveMetadata("com.example.installed", "1.2", 12L, "App Installed")
                    apkCanonicalPath.endsWith("app_new.apk") ->
                        ApkArchiveMetadata("com.example.uninstalled", "2.0", 20L, "App New")
                    else -> null
                }
            }

            override fun readInstalledPackages(): InstalledPackagesSnapshot {
                return InstalledPackagesSnapshot(
                    packagesByName = mapOf(
                        "com.example.installed" to InstalledPackageVersion(
                            packageName = "com.example.installed",
                            versionName = "1.0",
                            versionCode = 10L,
                        ),
                    ),
                    isRestrictedByOem = true,
                )
            }
        }

        val analyzer = SmartApkAnalyzer(
            packageInspector = fakeInspector,
            nowMsProvider = { 1_765_900_000_000L },
        )

        val result = analyzer.analyze(
            rootDirectory = root,
            volumeLabel = "Internal",
            whitelistedPaths = emptySet(),
        )

        assertNotNull(result.oemNotice)

        val byPath = result.items.associateBy { it.canonicalPath }
        val sameItem = byPath[WhitelistMatcher.toCanonicalPath(sameVerApk)]!!
        val olderItem = byPath[WhitelistMatcher.toCanonicalPath(olderVerApk)]!!
        val newerItem = byPath[WhitelistMatcher.toCanonicalPath(newerVerApk)]!!
        val uninstalledItem = byPath[WhitelistMatcher.toCanonicalPath(notInstalledApk)]!!

        assertEquals(ScanZone.SAFE, sameItem.zone)
        assertTrue(sameItem.isDefaultChecked)
        assertEquals(JunkFindingKind.APK_INSTALLED_OBSOLETE, sameItem.kind)

        assertEquals(ScanZone.SAFE, olderItem.zone)
        assertTrue(olderItem.isDefaultChecked)
        assertEquals(JunkFindingKind.APK_INSTALLED_OBSOLETE, olderItem.kind)

        assertEquals(ScanZone.REVIEW, newerItem.zone)
        assertFalse(newerItem.isDefaultChecked)
        assertEquals(JunkFindingKind.APK_REVIEW, newerItem.kind)

        assertEquals(ScanZone.REVIEW, uninstalledItem.zone)
        assertFalse(uninstalledItem.isDefaultChecked)
        assertEquals(JunkFindingKind.APK_REVIEW, uninstalledItem.kind)
    }

    @Test
    fun `ScreenshotManagerAnalyzer detects cross-brand folders in REVIEW and filters by age`() = runTest {
        val root = tempFolder.newFolder("screenshot_root")
        val nowMs = 1_765_900_000_000L
        val dayMs = 86_400_000L

        val oneUiDir = File(root, "DCIM/Screenshots").apply { assertTrue(mkdirs()) }
        val miuiDir = File(root, "Pictures/Screenshots").apply { assertTrue(mkdirs()) }
        val colorOsDir = File(root, "ScreenShots").apply { assertTrue(mkdirs()) }
        val regularCam = File(root, "DCIM/Camera").apply { assertTrue(mkdirs()) }

        val recentShot = File(oneUiDir, "shot_recent.png").apply {
            writeBytes(ByteArray(512))
            assertTrue(setLastModified(nowMs - 5 * dayMs))
        }
        val over30Shot = File(miuiDir, "shot_45d.png").apply {
            writeBytes(ByteArray(512))
            assertTrue(setLastModified(nowMs - 45 * dayMs))
        }
        val over90Shot = File(colorOsDir, "shot_120d.jpg").apply {
            writeBytes(ByteArray(512))
            assertTrue(setLastModified(nowMs - 120 * dayMs))
        }
        val cameraPhoto = File(regularCam, "photo.jpg").apply {
            writeBytes(ByteArray(512))
            assertTrue(setLastModified(nowMs - 120 * dayMs))
        }

        val result = ScreenshotManagerAnalyzer.analyze(
            rootDirectory = root,
            volumeLabel = "Internal",
            whitelistedPaths = emptySet(),
            nowMsProvider = { nowMs },
        )

        val paths = result.items.map { it.canonicalPath }.toSet()
        assertEquals(3, result.items.size)
        assertTrue(WhitelistMatcher.toCanonicalPath(recentShot) in paths)
        assertTrue(WhitelistMatcher.toCanonicalPath(over30Shot) in paths)
        assertTrue(WhitelistMatcher.toCanonicalPath(over90Shot) in paths)
        assertFalse(WhitelistMatcher.toCanonicalPath(cameraPhoto) in paths)
        assertTrue(result.items.all { it.zone == ScanZone.REVIEW && !it.isDefaultChecked })

        val older30 = ScanResultFilterSort.apply(
            items = result.items,
            state = ScanFilterSortState(screenshotAgeFilter = ScreenshotAgeFilter.OLDER_THAN_30_DAYS),
            nowMs = nowMs,
        )
        assertEquals(2, older30.size)

        val older90 = ScanResultFilterSort.apply(
            items = result.items,
            state = ScanFilterSortState(screenshotAgeFilter = ScreenshotAgeFilter.OLDER_THAN_90_DAYS),
            nowMs = nowMs,
        )
        assertEquals(listOf("shot_120d.jpg"), older90.map { it.name })
    }
}
