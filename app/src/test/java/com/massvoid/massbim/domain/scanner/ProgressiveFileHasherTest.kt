package com.massvoid.massbim.domain.scanner

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.massvoid.massbim.data.local.MassVoidDatabase
import com.massvoid.massbim.domain.WhitelistMatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
class ProgressiveFileHasherTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var database: MassVoidDatabase
    private lateinit var hasher: ProgressiveFileHasher

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = MassVoidDatabase.buildInMemoryForTest(context)
        hasher = ProgressiveFileHasher(
            fileHashCacheDao = database.fileHashCacheDao(),
            nowMsProvider = { 1_765_900_000_000L },
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `3-stage progressive hashing eliminates unique sizes, stops on sparse mismatch, and caches hits in Room3`() = runTest {
        val root = tempFolder.newFolder("hash_root")
        val fileSize = 100_000 // > 48 KB
        val baseBytes = ByteArray(fileSize) { (it % 251).toByte() }

        // 1. Ukuran unik -> gugur di Stage 1 tanpa masuk DB
        val uniqueFile = File(root, "unique_size.bin").apply {
            writeBytes(ByteArray(77_777) { 1 })
        }

        // 2. Ukuran sama (100_000 B), tapi isi 16 KB tengah berbeda -> gugur di Stage 2 (tidak hitung Stage 3)
        val sparseDiffBytes = baseBytes.clone().apply {
            this[50_000] = (this[50_000].toInt() xor 0x5A).toByte()
        }
        val sparseDifferentFile = File(root, "sparse_diff.bin").apply {
            writeBytes(sparseDiffBytes)
        }

        // 3. Ukuran sama, 16 KB awal + tengah + akhir SAMA persis (bentrok Stage 2), tapi byte di offset 20_000 beda -> gugur di Stage 3
        val nearDupDiffMiddleGap = baseBytes.clone().apply {
            this[20_000] = (this[20_000].toInt() xor 0x7F).toByte()
        }
        val stage3NonDuplicate = File(root, "stage3_false_positive.bin").apply {
            writeBytes(nearDupDiffMiddleGap)
        }

        // 4. Dua file duplikat eksak (100_000 B identik)
        val dupA = File(root, "dup_a.bin").apply { writeBytes(baseBytes) }
        val dupB = File(root, "dup_b.bin").apply { writeBytes(baseBytes) }

        val firstRun = hasher.hashFiles(
            files = listOf(uniqueFile, sparseDifferentFile, stage3NonDuplicate, dupA, dupB),
        )

        assertEquals(5, firstRun.totalInputCandidates)
        assertEquals(1, firstRun.stage1EliminatedCount)
        assertEquals(1, firstRun.stage2EliminatedCount)
        assertEquals(4, firstRun.stage2ComputedCount) // uniqueFile tidak di-hash
        assertEquals(3, firstRun.stage3ComputedCount) // sparseDifferentFile tidak masuk Stage 3!
        assertEquals(0, firstRun.sparseCacheHitCount)
        assertEquals(0, firstRun.fullCacheHitCount)

        // Hanya dupA dan dupB membentuk grup duplikat SHA-256
        assertEquals(1, firstRun.duplicateGroupsBySha256.size)
        val groupPaths = firstRun.duplicateGroupsBySha256.values.first()
            .map { it.candidate.canonicalPath }
            .toSet()
        assertEquals(
            setOf(WhitelistMatcher.toCanonicalPath(dupA), WhitelistMatcher.toCanonicalPath(dupB)),
            groupPaths,
        )

        // Verifikasi DB Room3:
        val dao = database.fileHashCacheDao()
        assertNull(dao.getByPath(WhitelistMatcher.toCanonicalPath(uniqueFile)))
        val sparseOnlyEntry = dao.getByPath(WhitelistMatcher.toCanonicalPath(sparseDifferentFile))
        assertNotNull(sparseOnlyEntry)
        assertNull(sparseOnlyEntry?.fullSha256)
        val dupAEntry = dao.getByPath(WhitelistMatcher.toCanonicalPath(dupA))
        assertNotNull(dupAEntry?.fullSha256)

        // Run kedua: semua hit cache Room3 tanpa recompute
        val secondRun = hasher.hashFiles(
            files = listOf(uniqueFile, sparseDifferentFile, stage3NonDuplicate, dupA, dupB),
        )
        assertEquals(0, secondRun.stage2ComputedCount)
        assertEquals(0, secondRun.stage3ComputedCount)
        assertEquals(4, secondRun.sparseCacheHitCount)
        assertEquals(3, secondRun.fullCacheHitCount)
        assertEquals(1, secondRun.duplicateGroupsBySha256.size)
    }

    @Test
    fun `small files at or under 48KB hash full contents in stage 2 and respect whitelist`() = runTest {
        val root = tempFolder.newFolder("small_hash_root")
        val smallPayload = ByteArray(12_000) { (it * 3).toByte() }
        val smallA = File(root, "small_a.dat").apply { writeBytes(smallPayload) }
        val smallB = File(root, "small_b.dat").apply { writeBytes(smallPayload) }

        val protectedDir = File(root, "Protected").apply { assertTrue(mkdirs()) }
        val protectedDup = File(protectedDir, "small_protected.dat").apply { writeBytes(smallPayload) }

        val result = hasher.hashFiles(
            files = listOf(smallA, smallB, protectedDup),
            whitelistedPaths = setOf(WhitelistMatcher.toCanonicalPath(protectedDir)),
        )

        assertEquals(1, result.skippedProtectedCount)
        assertEquals(1, result.duplicateGroupsBySha256.size)
        val group = result.duplicateGroupsBySha256.values.first()
        assertEquals(2, group.size)
    }
}
