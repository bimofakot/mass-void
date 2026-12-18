package com.massbim.massvoid.data.repository

import android.content.Context
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.core.app.ApplicationProvider
import com.massbim.massvoid.data.local.MassVoidDatabase
import com.massbim.massvoid.domain.WhitelistBackupEntry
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
class WhitelistRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var database: MassVoidDatabase
    private lateinit var repository: WhitelistRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File(tempFolder.root, "whitelist_repo_test.db")
        database = Room.databaseBuilder<MassVoidDatabase>(
            context = context,
            name = dbFile.absolutePath,
        )
            .setDriver(AndroidSQLiteDriver())
            .addCallback(object : RoomDatabase.Callback() {
                override suspend fun onOpen(connection: SQLiteConnection) {
                    connection.execSQL("PRAGMA journal_mode=WAL;")
                    connection.execSQL("PRAGMA foreign_keys=ON;")
                }
            })
            .build()
        repository = WhitelistRepository(database.whitelistDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `addFolder inserts entry and prevents duplicate canonicalPath`() = runTest {
        val firstOutcome = repository.addFolder(
            rawPath = "/storage/emulated/0/Documents",
            displayName = "Documents",
            treeUriString = null,
            addedAtEpochMs = 1_000L,
        )
        assertTrue(firstOutcome is AddWhitelistOutcome.Added)

        val duplicateOutcome = repository.addFolder(
            rawPath = "/storage/emulated/0/Documents/",
            displayName = "Documents Lagi",
            treeUriString = "content://com.android.externalstorage.documents/tree/primary%3ADocuments",
            addedAtEpochMs = 2_000L,
        )
        assertTrue(duplicateOutcome is AddWhitelistOutcome.Duplicate)

        val items = repository.observeWhitelist().first()
        assertEquals(1, items.size)
        assertEquals("/storage/emulated/0/Documents", items.first().canonicalPath)
        assertEquals(
            "content://com.android.externalstorage.documents/tree/primary%3ADocuments",
            items.first().treeUriString,
        )
    }

    @Test
    fun `removeFolder deletes entry from database and flow updates`() = runTest {
        val outcome = repository.addFolder(
            rawPath = "/storage/emulated/0/Music",
            displayName = "Music",
            addedAtEpochMs = 1_500L,
        )
        val added = outcome as AddWhitelistOutcome.Added

        assertEquals(1, repository.observeWhitelist().first().size)
        assertTrue(repository.removeFolder(added.entry.id))
        assertFalse(repository.removeFolder(added.entry.id))
        assertTrue(repository.observeWhitelist().first().isEmpty())
    }

    @Test
    fun `upsertFromBackup merges entries safely without deleting existing folders`() = runTest {
        val existingOutcome = repository.addFolder(
            rawPath = "/storage/emulated/0/Existing",
            displayName = "Existing",
            addedAtEpochMs = 1_000L,
        )
        assertTrue(existingOutcome is AddWhitelistOutcome.Added)

        val restoredCount = repository.upsertFromBackup(
            entries = listOf(
                WhitelistBackupEntry(
                    canonicalPath = "/storage/emulated/0/Existing/",
                    displayName = "Existing Updated",
                    treeUriString = null,
                    addedAtEpochMs = 500L,
                    isUserProtected = true,
                ),
                WhitelistBackupEntry(
                    canonicalPath = "/storage/emulated/0/Foto",
                    displayName = "Foto",
                    treeUriString = "content://com.android.externalstorage.documents/tree/primary%3AFoto",
                    addedAtEpochMs = 2_000L,
                    isUserProtected = true,
                ),
            ),
        )

        assertEquals(2, restoredCount)
        val all = repository.observeWhitelist().first()
        assertEquals(2, all.size)
        assertTrue(all.any { it.canonicalPath == "/storage/emulated/0/Existing" && it.displayName == "Existing Updated" })
        assertTrue(all.any { it.canonicalPath == "/storage/emulated/0/Foto" })
    }
}
