package com.massbim.massvoid.domain.scanner

import com.massbim.massvoid.domain.WhitelistMatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NonRecursiveFileWalkerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `respects max depth 64 without StackOverflowError`() = runTest {
        val root = tempFolder.newFolder("depth_root")
        File(root, "at_root.txt").writeBytes(ByteArray(128))

        var current = root
        for (depth in 1..68) {
            current = File(current, "d$depth")
            assertTrue(current.mkdirs())
            if (depth == 64) {
                File(current, "at_64.txt").writeBytes(ByteArray(256))
            }
            if (depth == 68) {
                File(current, "at_68_too_deep.txt").writeBytes(ByteArray(512))
            }
        }

        val result = NonRecursiveFileWalker.walkVolume(
            rootDirectory = root,
            volumeId = "primary",
            volumeLabel = "Test",
            estimatedVolumeUsedBytes = 4096L,
            whitelistedPaths = emptySet(),
        )

        // Depth 0 (at_root.txt) and Depth 64 (at_64.txt) are within MAX_DEPTH = 64; Depth 68 is skipped.
        assertEquals(2, result.totalFiles)
        assertTrue(result.skippedProtectedCount >= 1)
    }

    @Test
    fun `skips symlink loops safely without double counting`() = runTest {
        val root = tempFolder.newFolder("symlink_root")
        val sub = File(root, "DCIM")
        assertTrue(sub.mkdirs())
        File(sub, "photo.jpg").writeBytes(ByteArray(1024))

        val loopLink = File(sub, "loop_back").toPath()
        val symlinkCreated = runCatching {
            Files.createSymbolicLink(loopLink, root.toPath())
            true
        }.getOrDefault(false)

        val result = NonRecursiveFileWalker.walkVolume(
            rootDirectory = root,
            volumeId = "primary",
            volumeLabel = "Test",
            estimatedVolumeUsedBytes = 4096L,
            whitelistedPaths = emptySet(),
        )

        assertEquals(1, result.totalFiles)
        if (symlinkCreated) {
            assertTrue(result.skippedProtectedCount >= 1)
        }
    }

    @Test
    fun `respects WhitelistMatcher while scanning sibling folders with similar names`() = runTest {
        val root = tempFolder.newFolder("whitelist_walk_root")
        val fotoDir = File(root, "Foto")
        val fotoLamaDir = File(root, "FotoLama")
        assertTrue(fotoDir.mkdirs())
        assertTrue(fotoLamaDir.mkdirs())

        File(fotoDir, "secret.jpg").writeBytes(ByteArray(2048))
        File(fotoLamaDir, "old.jpg").writeBytes(ByteArray(1024))

        val whitelisted = setOf(WhitelistMatcher.toCanonicalPath(fotoDir))

        val result = NonRecursiveFileWalker.walkVolume(
            rootDirectory = root,
            volumeId = "primary",
            volumeLabel = "Test",
            estimatedVolumeUsedBytes = 8192L,
            whitelistedPaths = whitelisted,
        )

        assertEquals(1, result.totalFiles)
        assertTrue(result.skippedProtectedCount >= 1)
    }

    @Test
    fun `ema eta calculator stays finite, stable, and respects min elapsed threshold`() {
        val calculator = EmaEtaCalculator(alpha = 0.30, minElapsedMsForEta = 800L)

        // Too early for ETA
        val early = calculator.update(
            deltaFiles = 50,
            deltaBytes = 500_000L,
            deltaMs = 300L,
            totalBytesProcessed = 500_000L,
            estimatedTotalBytes = 5_000_000L,
            totalElapsedMs = 300L,
        )
        assertTrue(early.filesPerSecond > 0.0 && early.filesPerSecond.isFinite())
        assertNull(early.estimatedRemainingSeconds)

        // After warmup threshold, ETA becomes finite and positive
        val steady = calculator.update(
            deltaFiles = 100,
            deltaBytes = 1_000_000L,
            deltaMs = 1_000L,
            totalBytesProcessed = 1_500_000L,
            estimatedTotalBytes = 5_000_000L,
            totalElapsedMs = 1_300L,
        )
        assertTrue(steady.filesPerSecond > 0.0 && steady.filesPerSecond.isFinite())
        assertNotNull(steady.estimatedRemainingSeconds)
        assertTrue((steady.estimatedRemainingSeconds ?: 0L) > 0L)

        // Zero delta / zero estimated bytes edge case never yields NaN or Infinity
        val zeroEdge = calculator.update(
            deltaFiles = 0,
            deltaBytes = 0L,
            deltaMs = 0L,
            totalBytesProcessed = 1_500_000L,
            estimatedTotalBytes = 0L,
            totalElapsedMs = 2_000L,
        )
        assertTrue(zeroEdge.filesPerSecond.isFinite())
        assertNull(zeroEdge.estimatedRemainingSeconds)
    }

    @Test
    fun `scanMutex prevents overlapping concurrent scans`() = runTest {
        val mutex = ScanMutex()
        assertFalse(mutex.isLocked.value)

        val firstJob = async {
            mutex.withScanLock {
                delay(150L)
                "first_done"
            }
        }
        delay(20L)
        val secondResult = mutex.withScanLock {
            "second_should_not_run"
        }

        assertNull(secondResult)
        assertEquals("first_done", awaitAll(firstJob).first())
        assertFalse(mutex.isLocked.value)
    }
}
