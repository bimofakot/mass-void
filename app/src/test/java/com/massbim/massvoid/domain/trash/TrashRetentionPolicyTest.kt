package com.massbim.massvoid.domain.trash

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.massbim.massvoid.data.local.MassVoidDatabase
import com.massbim.massvoid.data.local.entity.VoidTrashEntity
import com.massbim.massvoid.data.preferences.MassVoidPreferencesRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TrashRetentionPolicyTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var database: MassVoidDatabase
    private lateinit var preferencesRepository: MassVoidPreferencesRepository
    private lateinit var volumeRoot: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = MassVoidDatabase.buildInMemoryForTest(context)
        preferencesRepository = MassVoidPreferencesRepository(context)
        volumeRoot = tempFolder.newFolder("retention_vol")
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `calculates 7 14 30 day expiration and sanitizes unsupported retention values`() {
        val trashedAt = 1_700_000_000_000L
        assertEquals(
            trashedAt + 7L * TrashRetentionPolicy.DAY_MILLIS,
            TrashRetentionPolicy.computeExpiresAtEpochMs(trashedAt, 7),
        )
        assertEquals(
            trashedAt + 14L * TrashRetentionPolicy.DAY_MILLIS,
            TrashRetentionPolicy.computeExpiresAtEpochMs(trashedAt, 14),
        )
        assertEquals(
            trashedAt + 30L * TrashRetentionPolicy.DAY_MILLIS,
            TrashRetentionPolicy.computeExpiresAtEpochMs(trashedAt, 30),
        )
        // Nilai di luar 7/14/30 harus jatuh ke default 14 hari
        assertEquals(
            trashedAt + 14L * TrashRetentionPolicy.DAY_MILLIS,
            TrashRetentionPolicy.computeExpiresAtEpochMs(trashedAt, 99),
        )

        val sevenDaysLater = TrashRetentionPolicy.computeExpiresAtEpochMs(trashedAt, 7)
        assertEquals(7, TrashRetentionPolicy.remainingDays(sevenDaysLater, trashedAt))
        assertEquals(1, TrashRetentionPolicy.remainingDays(sevenDaysLater, sevenDaysLater - 1_000L))
        assertEquals(0, TrashRetentionPolicy.remainingDays(sevenDaysLater, sevenDaysLater + 1_000L))
    }

    @Test
    fun `batches MediaStore URIs in chunks of max 100 to prevent TransactionTooLargeException`() {
        val uris = (1..255).map { idx ->
            Uri.parse("content://media/external/images/media/$idx")
        }
        val batches = MediaStoreUriBatcher.chunkUris(uris)
        assertEquals(3, batches.size)
        assertEquals(100, batches[0].size)
        assertEquals(100, batches[1].size)
        assertEquals(55, batches[2].size)
        assertTrue(MediaStoreUriBatcher.chunkUris(emptyList()).isEmpty())
    }

    @Test
    fun `purgeExpiredItems permanently deletes only expired trash items and records AUTO_PURGE history`() = runTest {
        val nowMs = 1_765_850_000_000L
        val trashDir = TrashManifestJournalManager.ensureTrashDirectoryReady(volumeRoot)!!
        val expiredFile = File(trashDir, "uuid-expired").apply { writeText("expired") }
        val activeFile = File(trashDir, "uuid-active").apply { writeText("active") }

        val expiredEntity = VoidTrashEntity(
            uuidName = "uuid-expired",
            originalPath = File(volumeRoot, "Download/old.tmp").absolutePath,
            trashPath = expiredFile.absolutePath,
            fileSize = 7L,
            diskBlocksBytes = 4096L,
            mimeType = "application/octet-stream",
            tierType = TrashTierType.PRIVATE_TRASH,
            state = TrashItemState.TRASHED,
            trashedAtEpochMs = nowMs - 15L * TrashRetentionPolicy.DAY_MILLIS,
            expiresAtEpochMs = nowMs - 1_000L,
        )
        val activeEntity = VoidTrashEntity(
            uuidName = "uuid-active",
            originalPath = File(volumeRoot, "Download/recent.tmp").absolutePath,
            trashPath = activeFile.absolutePath,
            fileSize = 6L,
            diskBlocksBytes = 4096L,
            mimeType = "application/octet-stream",
            tierType = TrashTierType.PRIVATE_TRASH,
            state = TrashItemState.TRASHED,
            trashedAtEpochMs = nowMs - 2L * TrashRetentionPolicy.DAY_MILLIS,
            expiresAtEpochMs = nowMs + 12L * TrashRetentionPolicy.DAY_MILLIS,
        )

        val _ = database.voidTrashDao().upsert(expiredEntity)
        val _ = database.voidTrashDao().upsert(activeEntity)

        val scanned = mutableListOf<String>()
        val engine = HybridTrashEngine(
            appContext = context,
            voidTrashDao = database.voidTrashDao(),
            cleanupHistoryDao = database.cleanupHistoryDao(),
            preferencesRepository = preferencesRepository,
            volumeRootsProvider = { listOf(volumeRoot) },
            mediaScannerNotifier = { scanned.addAll(it) },
            nowMsProvider = { nowMs },
        )

        val purged = engine.purgeExpiredItems()
        assertEquals(1, purged)
        assertFalse(expiredFile.exists())
        assertTrue(activeFile.exists())
        assertEquals(1, database.voidTrashDao().getTrashedSnapshot().size)
        assertEquals("uuid-active", database.voidTrashDao().getTrashedSnapshot().first().uuidName)
        assertTrue(expiredEntity.originalPath in scanned)

        val history = database.cleanupHistoryDao().observeAll().first()
        assertEquals(1, history.size)
        assertEquals("AUTO_PURGE", history.first().trashMode)
    }

    @Test
    fun `preferences repository stores and validates 7 14 30 day retention options`() = runTest {
        assertEquals(14, preferencesRepository.readTrashRetentionDays())
        preferencesRepository.setTrashRetentionDays(7)
        assertEquals(7, preferencesRepository.readTrashRetentionDays())
        preferencesRepository.setTrashRetentionDays(30)
        assertEquals(30, preferencesRepository.readTrashRetentionDays())
        preferencesRepository.setTrashRetentionDays(123)
        assertEquals(14, preferencesRepository.readTrashRetentionDays())
    }
}
