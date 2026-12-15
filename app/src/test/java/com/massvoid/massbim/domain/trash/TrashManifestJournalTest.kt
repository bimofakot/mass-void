package com.massvoid.massbim.domain.trash

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.massvoid.massbim.core.util.FileSafeguards
import com.massvoid.massbim.data.local.MassVoidDatabase
import com.massvoid.massbim.data.local.entity.VoidTrashEntity
import com.massvoid.massbim.data.preferences.MassVoidPreferencesRepository
import com.massvoid.massbim.domain.WhitelistMatcher
import com.massvoid.massbim.domain.scanner.ExploreToolCategory
import com.massvoid.massbim.domain.scanner.JunkFindingKind
import com.massvoid.massbim.domain.scanner.ScanFindingItem
import com.massvoid.massbim.domain.scanner.ScanZone
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TrashManifestJournalTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var database: MassVoidDatabase
    private lateinit var preferencesRepository: MassVoidPreferencesRepository
    private lateinit var volumeRoot: File
    private lateinit var originalLocale: Locale

    @Before
    fun setUp() {
        originalLocale = Locale.getDefault()
        context = ApplicationProvider.getApplicationContext()
        database = MassVoidDatabase.buildInMemoryForTest(context)
        preferencesRepository = MassVoidPreferencesRepository(context)
        volumeRoot = tempFolder.newFolder("journal_vol")
    }

    @After
    fun tearDown() {
        Locale.setDefault(originalLocale)
        database.close()
    }

    @Test
    fun `atomic manifest write uses Locale ROOT without leftover tmp file`() {
        Locale.setDefault(Locale.forLanguageTag("tr-TR"))
        val trashDir = TrashManifestJournalManager.ensureTrashDirectoryReady(volumeRoot)
        assertNotNull(trashDir)

        val entity = VoidTrashEntity(
            id = 1L,
            uuidName = "uuid-atomic-1",
            originalPath = "/storage/emulated/0/Download/INSTANT.LOG",
            trashPath = File(trashDir!!, "uuid-atomic-1").absolutePath,
            fileSize = 2048L,
            diskBlocksBytes = 4096L,
            mimeType = "TEXT/PLAIN",
            tierType = "private_trash",
            state = "trashed",
            trashedAtEpochMs = 1_765_850_000_000L,
            expiresAtEpochMs = 1_767_059_600_000L,
        )

        // Entity with lowercase state/tierType should not be treated as TRASHED unless exact or handled
        val trashedEntity = entity.copy(
            tierType = TrashTierType.PRIVATE_TRASH,
            state = TrashItemState.TRASHED,
        )
        val ok = TrashManifestJournalManager.writeManifestAtomically(
            trashDir = trashDir,
            entities = listOf(trashedEntity),
            generatedAtEpochMs = 1_765_850_001_000L,
        )
        assertTrue(ok)
        assertFalse(File(trashDir, TrashManifestJournalManager.MANIFEST_TEMP_FILE_NAME).exists())

        val manifestFile = File(trashDir, TrashManifestJournalManager.MANIFEST_FILE_NAME)
        val raw = manifestFile.readText()
        assertTrue(raw.contains("\"schema_version\": 1"))
        assertTrue(raw.contains("\"generated_at_epoch_ms\": 1765850001000"))

        val parsed = TrashManifestJournalManager.readManifest(trashDir)
        assertNotNull(parsed)
        assertEquals(1, parsed!!.items.size)
        assertEquals("text/plain", parsed.items.first().mimeType)
        assertEquals("PRIVATE_TRASH", parsed.items.first().tierType)
    }

    @Test
    fun `disaster recovery reimports manifest into empty database and cleans orphaned records`() = runTest {
        val nowMs = 1_765_850_000_000L
        val fileA = File(volumeRoot, "a.tmp").apply {
            writeText("alpha")
            assertTrue(setLastModified(nowMs - 1_200_000L))
        }
        val fileB = File(volumeRoot, "b.tmp").apply {
            writeText("beta")
            assertTrue(setLastModified(nowMs - 1_200_000L))
        }

        val engine = HybridTrashEngine(
            appContext = context,
            voidTrashDao = database.voidTrashDao(),
            cleanupHistoryDao = database.cleanupHistoryDao(),
            preferencesRepository = preferencesRepository,
            volumeRootsProvider = { listOf(volumeRoot) },
            usableSpaceProvider = { 1_000_000_000L },
            mediaScannerNotifier = {},
            nowMsProvider = { nowMs },
            sdkIntProvider = { 35 },
        )

        val candidates = listOf(fileA, fileB).map { file ->
            val path = WhitelistMatcher.toCanonicalPath(file)
            ScanFindingItem(
                id = path,
                name = file.name,
                canonicalPath = path,
                parentFolderPath = WhitelistMatcher.toCanonicalPath(volumeRoot),
                diskBytes = 4096L,
                logicalBytes = file.length(),
                lastModifiedEpochMs = file.lastModified(),
                isDirectory = false,
                zone = ScanZone.SAFE,
                toolCategory = ExploreToolCategory.SAFE_JUNK,
                kind = JunkFindingKind.TEMP_FILE,
            )
        }
        val cleanupOutcome = engine.executeCleanup(candidates, CleanupMode.MOVE_TO_TRASH, "safe_junk")
        assertEquals(2, cleanupOutcome.succeededCount)

        // Simulasikan Clear Data: kosongkan tabel VoidTrashEntity
        val deletedDbRows = database.voidTrashDao().deleteAll()
        assertEquals(2, deletedDbRows)
        assertTrue(database.voidTrashDao().getTrashedSnapshot().isEmpty())

        val recoveryCandidate = engine.inspectDisasterRecoveryCandidate()
        assertNotNull(recoveryCandidate)
        assertEquals(2, recoveryCandidate!!.entries.size)

        val recoveredCount = engine.recoverFromManifest()
        assertEquals(2, recoveredCount)
        assertNull(engine.inspectDisasterRecoveryCandidate())
        val recoveredRows = database.voidTrashDao().getTrashedSnapshot()
        assertEquals(2, recoveredRows.size)

        // Simulasikan pengguna menghapus salah satu file di .massvoid_trash dari file manager eksternal
        val rowToBreak = recoveredRows.first()
        assertTrue(FileSafeguards.safeDelete(File(rowToBreak.trashPath)))

        val orphansRemoved = engine.cleanupOrphanedEntries()
        assertEquals(1, orphansRemoved)
        val remaining = database.voidTrashDao().getTrashedSnapshot()
        assertEquals(1, remaining.size)
        assertFalse(remaining.first().uuidName == rowToBreak.uuidName)
    }
}
