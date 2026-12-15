package com.massvoid.massbim.data.local

import android.content.Context
import androidx.room3.Room
import androidx.room3.useReaderConnection
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.core.app.ApplicationProvider
import com.massvoid.massbim.data.local.entity.BugDraftEntity
import com.massvoid.massbim.data.local.entity.CleanupHistoryEntity
import com.massvoid.massbim.data.local.entity.FileHashCacheEntity
import com.massvoid.massbim.data.local.entity.VoidTrashEntity
import com.massvoid.massbim.data.local.entity.WhitelistEntity
import kotlinx.coroutines.flow.first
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
class MassVoidDatabaseTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var database: MassVoidDatabase
    private lateinit var dbFile: File

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        dbFile = File(tempFolder.root, MassVoidDatabase.DATABASE_NAME)
        database = Room.databaseBuilder<MassVoidDatabase>(
            context = context,
            name = dbFile.absolutePath,
        )
            .setDriver(AndroidSQLiteDriver())
            .addCallback(object : androidx.room3.RoomDatabase.Callback() {
                override suspend fun onOpen(connection: SQLiteConnection) {
                    connection.execSQL("PRAGMA journal_mode=WAL;")
                    connection.execSQL("PRAGMA foreign_keys=ON;")
                }
            })
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `database enables WAL journal mode on open`() = runTest {
        val journalMode = database.useReaderConnection { transactor ->
            transactor.usePrepared("PRAGMA journal_mode;") { statement ->
                assertTrue(statement.step())
                statement.getText(0)
            }
        }
        assertEquals("wal", journalMode.lowercase())
    }

    @Test
    fun `all five room3 entities support full CRUD operations`() = runTest {
        val trashDao = database.voidTrashDao()
        val trashId = trashDao.upsert(
            VoidTrashEntity(
                uuidName = "uuid-001",
                originalPath = "/storage/emulated/0/Download/old.log",
                trashPath = "/storage/emulated/0/.massvoid_trash/uuid-001",
                fileSize = 4096L,
                diskBlocksBytes = 4096L,
                mimeType = "text/plain",
                tierType = "SAFE_JUNK",
                state = "TRASHED",
                trashedAtEpochMs = 1_700_000_000_000L,
                expiresAtEpochMs = 1_700_604_800_000L,
            ),
        )
        assertTrue(trashId > 0L)
        assertNotNull(trashDao.getByUuid("uuid-001"))
        trashDao.updateState(trashId, "RESTORED")
        assertEquals("RESTORED", trashDao.getByUuid("uuid-001")?.state)
        trashDao.deleteById(trashId)
        assertNull(trashDao.getByUuid("uuid-001"))

        val hashDao = database.fileHashCacheDao()
        hashDao.upsert(
            FileHashCacheEntity(
                canonicalPath = "/storage/emulated/0/DCIM/a.jpg",
                fileSize = 2048L,
                lastModifiedMs = 1_700_000_000L,
                sparseHash48k = "abc48k",
                fullSha256 = "sha256-xyz",
                dHash64 = 123456789L,
                isMotionOrHdr = false,
                updatedAtEpochMs = 1_700_000_100L,
            ),
        )
        assertEquals(1, hashDao.findBySizeAndSparseHash(2048L, "abc48k").size)
        assertEquals(1, hashDao.findBySha256("sha256-xyz").size)
        hashDao.deleteByPath("/storage/emulated/0/DCIM/a.jpg")
        assertNull(hashDao.getByPath("/storage/emulated/0/DCIM/a.jpg"))

        val whitelistDao = database.whitelistDao()
        val wlId = whitelistDao.upsert(
            WhitelistEntity(
                canonicalPath = "/storage/emulated/0/Documents",
                displayName = "Dokumen Kerja",
                treeUriString = null,
                addedAtEpochMs = 1_700_000_000L,
                isUserProtected = true,
            ),
        )
        assertEquals(1, whitelistDao.observeAll().first().size)
        whitelistDao.deleteById(wlId)
        assertTrue(whitelistDao.observeAll().first().isEmpty())

        val historyDao = database.cleanupHistoryDao()
        val historyId = historyDao.insert(
            CleanupHistoryEntity(
                sessionTimestampMs = 1_700_000_000L,
                category = "CACHE",
                itemsDeletedCount = 5,
                reclaimedBytes = 10_000_000L,
                trashMode = "VOID_TRASH",
                durationMs = 250L,
            ),
        )
        val summary = historyDao.observeSummary().first()
        assertEquals(1, summary.sessionCount)
        assertEquals(10_000_000L, summary.totalReclaimedBytes)
        historyDao.deleteById(historyId)

        val bugDao = database.bugDraftDao()
        val bugId = bugDao.upsert(
            BugDraftEntity(
                category = "STORAGE",
                title = "Tes Draft",
                description = "Deskripsi uji",
                attachmentUrisJson = "[]",
                deviceTechJson = """{"sdk":36}""",
                isCrashReport = false,
                createdAtEpochMs = 1_700_000_000L,
                lastAttemptMs = null,
                attemptCount = 0,
            ),
        )
        assertEquals("Tes Draft", bugDao.getById(bugId)?.title)
        bugDao.deleteById(bugId)
        assertNull(bugDao.getById(bugId))
    }
}
