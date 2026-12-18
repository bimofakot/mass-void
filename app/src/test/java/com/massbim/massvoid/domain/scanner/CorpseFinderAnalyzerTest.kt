package com.massbim.massvoid.domain.scanner

import com.massbim.massvoid.domain.WhitelistMatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CorpseFinderAnalyzerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `detects uninstalled public and Android media leftovers while excluding installed apps, standard folders, and whitelist`() = runTest {
        val root = tempFolder.newFolder("corpse_root")

        // Folder sistem standar wajib dikecualikan
        val standardFolders = listOf(
            "DCIM", "Download", "Documents", "Pictures", "Music", "Movies",
            "Notifications", "Ringtones", "Alarms", "Podcasts", "Audiobooks", ".massvoid_trash",
        )
        for (name in standardFolders) {
            File(root, name).apply {
                assertTrue(mkdirs())
                File(this, "keep.txt").writeBytes(ByteArray(64))
            }
        }

        // Aplikasi masih terpasang (WhatsApp -> com.whatsapp)
        val installedPublicFolder = File(root, "WhatsApp").apply {
            assertTrue(mkdirs())
            File(this, "media.dat").writeBytes(ByteArray(128))
        }
        val installedMediaPkg = File(root, "Android/media/com.whatsapp").apply {
            assertTrue(mkdirs())
            File(this, "wa.dat").writeBytes(ByteArray(128))
        }

        // Sisa aplikasi terhapus di penyimpanan publik & Android/media
        val deletedAppPublic = File(root, "OldDeletedGame").apply {
            assertTrue(mkdirs())
            File(this, "save.bin").writeBytes(ByteArray(512))
        }
        val deletedMediaPkg = File(root, "Android/media/com.deleted.messenger").apply {
            assertTrue(mkdirs())
            File(this, "cache.dat").writeBytes(ByteArray(256))
        }

        // Folder sisa yang dilindungi Whitelist wajib dikecualikan
        val whitelistedLeftover = File(root, "ProtectedCustomApp").apply {
            assertTrue(mkdirs())
            File(this, "important.txt").writeBytes(ByteArray(256))
        }

        // Android/data dan Android/obb tidak dipindai saat Shizuku tidak aktif
        val restrictedDataDeleted = File(root, "Android/data/com.deleted.data").apply {
            assertTrue(mkdirs())
            File(this, "cache.bin").writeBytes(ByteArray(1024))
        }

        val fakeCatalog = object : CorpsePackageCatalog {
            override fun loadInstalledIdentities(): List<InstalledAppIdentity> {
                return listOf(
                    InstalledAppIdentity(packageName = "com.whatsapp", normalizedLabel = "whatsapp"),
                )
            }
        }

        val inactiveShizuku = object : CorpseRestrictedStorageProvider {
            override fun isShizukuActive(): Boolean = false
            override fun listRestrictedSubdirs(directory: File): List<RestrictedSubdirMeasurement> = emptyList()
        }

        val analyzer = CorpseFinderAnalyzer(
            packageCatalog = fakeCatalog,
            restrictedStorageProvider = inactiveShizuku,
            nowMsProvider = { 1_765_900_000_000L },
        )

        val result = analyzer.analyze(
            rootDirectory = root,
            volumeLabel = "Internal",
            whitelistedPaths = setOf(WhitelistMatcher.toCanonicalPath(whitelistedLeftover)),
        )

        assertTrue(result.shizukuBannerVisible)
        assertFalse(result.shizukuActive)

        val foundPaths = result.items.map { it.canonicalPath }.toSet()
        assertTrue(WhitelistMatcher.toCanonicalPath(deletedAppPublic) in foundPaths)
        assertTrue(WhitelistMatcher.toCanonicalPath(deletedMediaPkg) in foundPaths)

        assertFalse(WhitelistMatcher.toCanonicalPath(installedPublicFolder) in foundPaths)
        assertFalse(WhitelistMatcher.toCanonicalPath(installedMediaPkg) in foundPaths)
        assertFalse(WhitelistMatcher.toCanonicalPath(whitelistedLeftover) in foundPaths)
        assertFalse(WhitelistMatcher.toCanonicalPath(restrictedDataDeleted) in foundPaths)
        for (std in standardFolders) {
            assertFalse(WhitelistMatcher.toCanonicalPath(File(root, std)) in foundPaths)
        }

        assertTrue(result.items.all { it.zone == ScanZone.REVIEW && !it.isDefaultChecked })
    }

    @Test
    fun `expands scan to Android data and obb when optional Shizuku is active and permitted`() = runTest {
        val root = tempFolder.newFolder("corpse_shizuku_root")
        val dataDeleted = File(root, "Android/data/com.uninstalled.editor").apply {
            assertTrue(mkdirs())
            File(this, "temp.raw").writeBytes(ByteArray(2048))
        }
        val dataInstalled = File(root, "Android/data/com.active.browser").apply {
            assertTrue(mkdirs())
            File(this, "history.db").writeBytes(ByteArray(1024))
        }
        val obbDeleted = File(root, "Android/obb/com.uninstalled.game").apply {
            assertTrue(mkdirs())
            File(this, "main.1.obb").writeBytes(ByteArray(4096))
        }

        val fakeCatalog = object : CorpsePackageCatalog {
            override fun loadInstalledIdentities(): List<InstalledAppIdentity> {
                return listOf(
                    InstalledAppIdentity(packageName = "com.active.browser", normalizedLabel = "browser"),
                )
            }
        }

        val activeShizuku = object : CorpseRestrictedStorageProvider {
            override fun isShizukuActive(): Boolean = true
            override fun listRestrictedSubdirs(directory: File): List<RestrictedSubdirMeasurement> {
                return directory.listFiles()
                    ?.filter { it.isDirectory }
                    ?.map { dir ->
                        val (disk, logical) = CorpseFinderAnalyzer.measureDirectorySizeNonRecursive(dir)
                        RestrictedSubdirMeasurement(
                            name = dir.name,
                            canonicalPath = WhitelistMatcher.toCanonicalPath(dir),
                            diskBytes = disk,
                            logicalBytes = logical,
                            lastModifiedEpochMs = dir.lastModified(),
                        )
                    }
                    .orEmpty()
            }
        }

        val analyzer = CorpseFinderAnalyzer(
            packageCatalog = fakeCatalog,
            restrictedStorageProvider = activeShizuku,
            nowMsProvider = { 1_765_900_000_000L },
        )

        val result = analyzer.analyze(
            rootDirectory = root,
            volumeLabel = "Internal",
            whitelistedPaths = emptySet(),
        )

        assertFalse(result.shizukuBannerVisible)
        assertTrue(result.shizukuActive)

        val foundPaths = result.items.map { it.canonicalPath }.toSet()
        assertTrue(WhitelistMatcher.toCanonicalPath(dataDeleted) in foundPaths)
        assertTrue(WhitelistMatcher.toCanonicalPath(obbDeleted) in foundPaths)
        assertFalse(WhitelistMatcher.toCanonicalPath(dataInstalled) in foundPaths)
    }
}
