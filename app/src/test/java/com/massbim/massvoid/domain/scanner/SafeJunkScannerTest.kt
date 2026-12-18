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
class SafeJunkScannerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `enforces 10 minute grace period on temporary files including zero byte active downloads`() = runTest {
        val root = tempFolder.newFolder("grace_root")
        val nowMs = 1_765_800_000_000L

        val recentTmp = File(root, "recent.tmp").apply {
            writeBytes(ByteArray(256))
            assertTrue(setLastModified(nowMs - 5 * 60_000L))
        }
        val recentZeroCrdownload = File(root, "active.crdownload").apply {
            writeBytes(ByteArray(0))
            assertTrue(setLastModified(nowMs - 60_000L))
        }
        val oldTmp = File(root, "stale.tmp").apply {
            writeBytes(ByteArray(512))
            assertTrue(setLastModified(nowMs - 11 * 60_000L))
        }
        val exactBoundaryLog = File(root, "exact.log").apply {
            writeBytes(ByteArray(128))
            assertTrue(setLastModified(nowMs - SafeJunkScanner.TEMP_FILE_GRACE_PERIOD_MS))
        }

        val result = SafeJunkScanner.scanSafeJunk(
            rootDirectory = root,
            volumeLabel = "Internal",
            whitelistedPaths = emptySet(),
            nowMsProvider = { nowMs },
        )

        val paths = result.items.map { it.canonicalPath }.toSet()
        assertFalse(WhitelistMatcher.toCanonicalPath(recentTmp) in paths)
        assertFalse(WhitelistMatcher.toCanonicalPath(recentZeroCrdownload) in paths)
        assertTrue(WhitelistMatcher.toCanonicalPath(oldTmp) in paths)
        assertTrue(WhitelistMatcher.toCanonicalPath(exactBoundaryLog) in paths)
        assertTrue(result.items.all { it.zone == ScanZone.SAFE && it.isDefaultChecked })
    }

    @Test
    fun `detects 0 byte files while excluding nomedia and flags nomedia in media folders as review`() = runTest {
        val root = tempFolder.newFolder("nomedia_root")
        val nowMs = 1_765_800_000_000L

        val zeroByteJunk = File(root, "empty_note.txt").apply {
            writeBytes(ByteArray(0))
            assertTrue(setLastModified(nowMs - 3_600_000L))
        }
        val dcimAlbum = File(root, "DCIM/HiddenAlbum").apply { assertTrue(mkdirs()) }
        val nomediaInDcim = File(dcimAlbum, ".nomedia").apply {
            writeBytes(ByteArray(0))
            assertTrue(setLastModified(nowMs - 3_600_000L))
        }
        val rootNomedia = File(root, ".nomedia").apply {
            writeBytes(ByteArray(0))
            assertTrue(setLastModified(nowMs - 3_600_000L))
        }

        val safeResult = SafeJunkScanner.scanSafeJunk(
            rootDirectory = root,
            volumeLabel = "Internal",
            whitelistedPaths = emptySet(),
            nowMsProvider = { nowMs },
        )

        val safePaths = safeResult.items.map { it.canonicalPath }.toSet()
        assertTrue(WhitelistMatcher.toCanonicalPath(zeroByteJunk) in safePaths)
        assertFalse(WhitelistMatcher.toCanonicalPath(nomediaInDcim) in safePaths)
        assertFalse(WhitelistMatcher.toCanonicalPath(rootNomedia) in safePaths)

        val nomediaAudit = SafeJunkScanner.scanNomediaAuditor(
            rootDirectory = root,
            volumeLabel = "Internal",
            whitelistedPaths = emptySet(),
            nowMsProvider = { nowMs },
        )

        assertEquals(1, nomediaAudit.items.size)
        val audited = nomediaAudit.items.first()
        assertEquals(WhitelistMatcher.toCanonicalPath(nomediaInDcim), audited.canonicalPath)
        assertEquals(ScanZone.REVIEW, audited.zone)
        assertEquals(JunkFindingKind.NOMEDIA_MARKER, audited.kind)
        assertFalse(audited.isDefaultChecked)
    }

    @Test
    fun `detects nested empty folders bottom up while protecting root, system folders, and whitelist`() = runTest {
        val root = tempFolder.newFolder("empty_dirs_root")
        val nowMs = 1_765_800_000_000L

        val outerEmpty = File(root, "KosongInduk")
        val innerEmpty = File(outerEmpty, "KosongAnak")
        assertTrue(innerEmpty.mkdirs())

        // System folder kosong tidak boleh ditandai, namun subfolder kosong di dalamnya boleh
        val dcimEmpty = File(root, "DCIM").apply { assertTrue(mkdirs()) }
        val downloadDir = File(root, "Download").apply { assertTrue(mkdirs()) }
        val downloadSubEmpty = File(downloadDir, "SisaDownload").apply { assertTrue(mkdirs()) }

        // Whitelisted empty folder wajib dilindungi
        val protectedEmpty = File(root, "ArsipKerja").apply { assertTrue(mkdirs()) }
        val whitelist = setOf(WhitelistMatcher.toCanonicalPath(protectedEmpty))

        val result = SafeJunkScanner.scanSafeJunk(
            rootDirectory = root,
            volumeLabel = "Internal",
            whitelistedPaths = whitelist,
            nowMsProvider = { nowMs },
        )

        val emptyPaths = result.items
            .filter { it.kind == JunkFindingKind.EMPTY_FOLDER }
            .map { it.canonicalPath }
            .toSet()

        assertTrue(WhitelistMatcher.toCanonicalPath(outerEmpty) in emptyPaths)
        assertTrue(WhitelistMatcher.toCanonicalPath(downloadSubEmpty) in emptyPaths)
        assertFalse(WhitelistMatcher.toCanonicalPath(root) in emptyPaths)
        assertFalse(WhitelistMatcher.toCanonicalPath(dcimEmpty) in emptyPaths)
        assertFalse(WhitelistMatcher.toCanonicalPath(downloadDir) in emptyPaths)
        assertFalse(WhitelistMatcher.toCanonicalPath(protectedEmpty) in emptyPaths)
    }

    @Test
    fun `detects thumbnails and orphan trashed files while respecting active unexpired trashed files`() = runTest {
        val root = tempFolder.newFolder("thumbs_trashed_root")
        val nowMs = 1_765_800_000_000L // ~ Dec 2025

        val thumbsDir = File(root, "DCIM/.thumbnails").apply { assertTrue(mkdirs()) }
        val thumbFile = File(thumbsDir, "12345.jpg").apply {
            writeBytes(ByteArray(1024))
            assertTrue(setLastModified(nowMs - 30_000L))
        }

        val picturesDir = File(root, "Pictures").apply { assertTrue(mkdirs()) }
        val orphanTrashed = File(picturesDir, ".trashed-1500000000-old.jpg").apply {
            writeBytes(ByteArray(512))
        }
        val activeFutureSec = (nowMs / 1000L) + 86_400L * 10L
        val activeTrashed = File(picturesDir, ".trashed-$activeFutureSec-active.jpg").apply {
            writeBytes(ByteArray(512))
        }

        val result = SafeJunkScanner.scanSafeJunk(
            rootDirectory = root,
            volumeLabel = "Internal",
            whitelistedPaths = emptySet(),
            nowMsProvider = { nowMs },
        )

        val byPath = result.items.associateBy { it.canonicalPath }
        assertEquals(JunkFindingKind.THUMBNAIL_CACHE, byPath[WhitelistMatcher.toCanonicalPath(thumbFile)]?.kind)
        assertEquals(JunkFindingKind.ORPHAN_TRASHED, byPath[WhitelistMatcher.toCanonicalPath(orphanTrashed)]?.kind)
        assertFalse(byPath.containsKey(WhitelistMatcher.toCanonicalPath(activeTrashed)))
    }

    @Test
    fun `isStillValidForCleanup validates existence, size, timestamp, and grace period`() {
        val root = tempFolder.newFolder("revalidate_root")
        val nowMs = 1_765_800_000_000L
        val originalModified = nowMs - 20 * 60_000L

        val file = File(root, "cache.tmp").apply {
            writeBytes(ByteArray(400))
            assertTrue(setLastModified(originalModified))
        }

        assertTrue(
            SafeJunkScanner.isStillValidForCleanup(
                file = file,
                expectedSize = 400L,
                expectedLastModified = originalModified,
                nowMs = nowMs,
            ),
        )

        // Gagal jika ukuran berubah
        assertFalse(
            SafeJunkScanner.isStillValidForCleanup(
                file = file,
                expectedSize = 999L,
                expectedLastModified = originalModified,
                nowMs = nowMs,
            ),
        )

        // Gagal jika file temp baru saja dimodifikasi (< 10 menit)
        val tooRecent = nowMs - 2 * 60_000L
        assertTrue(file.setLastModified(tooRecent))
        assertFalse(
            SafeJunkScanner.isStillValidForCleanup(
                file = file,
                expectedSize = 400L,
                expectedLastModified = tooRecent,
                nowMs = nowMs,
            ),
        )

        // Gagal jika file sudah dihapus
        assertTrue(file.delete())
        assertFalse(
            SafeJunkScanner.isStillValidForCleanup(
                file = file,
                expectedSize = 400L,
                expectedLastModified = tooRecent,
                nowMs = nowMs,
            ),
        )
    }
}
