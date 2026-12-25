package com.massbim.massvoid.domain.trash

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.massbim.massvoid.core.util.FileSafeguards
import com.massbim.massvoid.data.local.MassVoidDatabase
import com.massbim.massvoid.data.local.entity.VoidTrashEntity
import com.massbim.massvoid.data.preferences.MassVoidPreferencesRepository
import com.massbim.massvoid.domain.WhitelistMatcher
import com.massbim.massvoid.domain.scanner.ExploreToolCategory
import com.massbim.massvoid.domain.scanner.JunkFindingKind
import com.massbim.massvoid.domain.scanner.ScanFindingItem
import com.massbim.massvoid.domain.scanner.ScanZone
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

    @Test
    fun `readManifest and discoverRecoverableEntries reject traversal, private app paths, and outside trashPath`() =
        runTest {
            val nowMs = 1_765_850_000_000L
            val trashDir = TrashManifestJournalManager.ensureTrashDirectoryReady(volumeRoot)!!
            val validTrashFile = File(trashDir, "uuid-valid").apply { writeText("ok") }
            val outsideFile = File(volumeRoot, "Download/secret.txt").apply {
                parentFile?.let { assertTrue(it.mkdirs()) }
                writeText("outside")
            }

            val volumeRootCanonical = WhitelistMatcher.toCanonicalPath(volumeRoot)
            val validTrashCanonical = WhitelistMatcher.toCanonicalPath(validTrashFile)
            val outsideFileCanonical = WhitelistMatcher.toCanonicalPath(outsideFile)
            val rawManifest = """
                {
                  "schema_version": 1,
                  "generated_at_epoch_ms": $nowMs,
                  "items": [
                    {
                      "uuid_name": "uuid-dotdot",
                      "original_path": "$volumeRootCanonical/Download/../../etc/passwd",
                      "trash_path": "$validTrashCanonical",
                      "file_size": 10,
                      "disk_blocks_bytes": 4096,
                      "mime_type": "text/plain",
                      "tier_type": "PRIVATE_TRASH",
                      "state": "TRASHED",
                      "trashed_at_epoch_ms": ${nowMs - 1000},
                      "expires_at_epoch_ms": ${nowMs + 86400000}
                    },
                    {
                      "uuid_name": "uuid-private-data",
                      "original_path": "/data/data/com.massbim.massvoid/files/private.db",
                      "trash_path": "$validTrashCanonical",
                      "file_size": 10,
                      "disk_blocks_bytes": 4096,
                      "mime_type": "text/plain",
                      "tier_type": "PRIVATE_TRASH",
                      "state": "TRASHED",
                      "trashed_at_epoch_ms": ${nowMs - 1000},
                      "expires_at_epoch_ms": ${nowMs + 86400000}
                    },
                    {
                      "uuid_name": "uuid-private-user",
                      "original_path": "/data/user/0/com.massbim.massvoid/cache/token.txt",
                      "trash_path": "$validTrashCanonical",
                      "file_size": 10,
                      "disk_blocks_bytes": 4096,
                      "mime_type": "text/plain",
                      "tier_type": "PRIVATE_TRASH",
                      "state": "TRASHED",
                      "trashed_at_epoch_ms": ${nowMs - 1000},
                      "expires_at_epoch_ms": ${nowMs + 86400000}
                    },
                    {
                      "uuid_name": "uuid-nullbyte",
                      "original_path": "$volumeRootCanonical/Download/a\u0000b.txt",
                      "trash_path": "$validTrashCanonical",
                      "file_size": 10,
                      "disk_blocks_bytes": 4096,
                      "mime_type": "text/plain",
                      "tier_type": "PRIVATE_TRASH",
                      "state": "TRASHED",
                      "trashed_at_epoch_ms": ${nowMs - 1000},
                      "expires_at_epoch_ms": ${nowMs + 86400000}
                    },
                    {
                      "uuid_name": "uuid-outside-trash",
                      "original_path": "$volumeRootCanonical/Download/note.txt",
                      "trash_path": "$outsideFileCanonical",
                      "file_size": 10,
                      "disk_blocks_bytes": 4096,
                      "mime_type": "text/plain",
                      "tier_type": "PRIVATE_TRASH",
                      "state": "TRASHED",
                      "trashed_at_epoch_ms": ${nowMs - 1000},
                      "expires_at_epoch_ms": ${nowMs + 86400000}
                    },
                    {
                      "uuid_name": "uuid-bad-media-uri",
                      "original_path": "$volumeRootCanonical/DCIM/pic.jpg",
                      "trash_path": "file:///data/data/com.massbim.massvoid/pic.jpg",
                      "file_size": 10,
                      "disk_blocks_bytes": 4096,
                      "mime_type": "image/jpeg",
                      "tier_type": "MEDIASTORE",
                      "state": "TRASHED",
                      "trashed_at_epoch_ms": ${nowMs - 1000},
                      "expires_at_epoch_ms": ${nowMs + 86400000}
                    },
                    {
                      "uuid_name": "uuid-valid",
                      "original_path": "$volumeRootCanonical/Download/safe.txt",
                      "trash_path": "$validTrashCanonical",
                      "file_size": 2,
                      "disk_blocks_bytes": 4096,
                      "mime_type": "text/plain",
                      "tier_type": "PRIVATE_TRASH",
                      "state": "TRASHED",
                      "trashed_at_epoch_ms": ${nowMs - 1000},
                      "expires_at_epoch_ms": ${nowMs + 86400000}
                    }
                  ]
                }
            """.trimIndent()
            File(trashDir, TrashManifestJournalManager.MANIFEST_FILE_NAME).writeText(rawManifest)

            val parsed = TrashManifestJournalManager.readManifest(trashDir)
            assertNotNull(parsed)
            assertEquals(1, parsed!!.items.size)
            assertEquals("uuid-valid", parsed.items.first().uuidName)

            val discovered = TrashManifestJournalManager.discoverRecoverableEntries(listOf(volumeRoot))
            assertEquals(1, discovered.size)
            assertEquals("uuid-valid", discovered.first().uuidName)

            val engine = HybridTrashEngine(
                appContext = context,
                voidTrashDao = database.voidTrashDao(),
                cleanupHistoryDao = database.cleanupHistoryDao(),
                preferencesRepository = preferencesRepository,
                volumeRootsProvider = { listOf(volumeRoot) },
                mediaScannerNotifier = {},
                nowMsProvider = { nowMs },
                sdkIntProvider = { 35 },
            )
            assertEquals(1, engine.recoverFromManifest())
            val dbRows = database.voidTrashDao().getTrashedSnapshot()
            assertEquals(1, dbRows.size)
            assertEquals("uuid-valid", dbRows.first().uuidName)
        }

    @Test
    fun `resolveVolumeRootForPath returns null instead of internal fallback on unknown volume`() {
        val internalRoot = File(volumeRoot, "internal").apply { assertTrue(mkdirs()) }
        val unknownPath = "/storage/AAAA-BBBB/DCIM/Camera/IMG_01.jpg"
        val resolved = TrashManifestJournalManager.resolveVolumeRootForPath(
            rawPath = unknownPath,
            availableVolumeRoots = listOf(internalRoot),
        )
        assertNull(resolved)
    }

    @Test
    fun `inspectDisasterRecoveryCandidate works when existingCount gt 0, filters expired, and checks MediaStore`() =
        runTest {
            val nowMs = 1_765_850_000_000L
            val trashDir = TrashManifestJournalManager.ensureTrashDirectoryReady(volumeRoot)!!
            val existingFile = File(trashDir, "uuid-existing").apply { writeText("already-in-db") }
            val expiredFile = File(trashDir, "uuid-expired").apply { writeText("expired") }
            val validRecoverFile = File(trashDir, "uuid-recover-private").apply { writeText("recover-me") }

            val validMediaUri = Uri.parse("content://media/external/images/media/501")
            val missingMediaUri = Uri.parse("content://media/external/images/media/502")
            val unavailMediaUri = Uri.parse("content://media/external/images/media/503")

            val existingEntity = VoidTrashEntity(
                uuidName = "uuid-existing",
                originalPath = File(volumeRoot, "Download/existing.txt").absolutePath,
                trashPath = existingFile.absolutePath,
                fileSize = 13L,
                diskBlocksBytes = 4096L,
                mimeType = "text/plain",
                tierType = TrashTierType.PRIVATE_TRASH,
                state = TrashItemState.TRASHED,
                trashedAtEpochMs = nowMs - 2_000L,
                expiresAtEpochMs = nowMs + 86_400_000L,
            )
            val _ = database.voidTrashDao().upsert(existingEntity)

            val manifestEntities = listOf(
                existingEntity,
                VoidTrashEntity(
                    uuidName = "uuid-expired",
                    originalPath = File(volumeRoot, "Download/expired.txt").absolutePath,
                    trashPath = expiredFile.absolutePath,
                    fileSize = 7L,
                    diskBlocksBytes = 4096L,
                    mimeType = "text/plain",
                    tierType = TrashTierType.PRIVATE_TRASH,
                    state = TrashItemState.TRASHED,
                    trashedAtEpochMs = nowMs - 20L * TrashRetentionPolicy.DAY_MILLIS,
                    expiresAtEpochMs = nowMs - 1_000L,
                ),
                VoidTrashEntity(
                    uuidName = "uuid-recover-private",
                    originalPath = File(volumeRoot, "Download/recover.txt").absolutePath,
                    trashPath = validRecoverFile.absolutePath,
                    fileSize = 10L,
                    diskBlocksBytes = 4096L,
                    mimeType = "text/plain",
                    tierType = TrashTierType.PRIVATE_TRASH,
                    state = TrashItemState.TRASHED,
                    trashedAtEpochMs = nowMs - 1_000L,
                    expiresAtEpochMs = nowMs + 86_400_000L,
                ),
                VoidTrashEntity(
                    uuidName = "uuid-media-valid",
                    originalPath = File(volumeRoot, "DCIM/valid.jpg").absolutePath,
                    trashPath = validMediaUri.toString(),
                    fileSize = 2048L,
                    diskBlocksBytes = 4096L,
                    mimeType = "image/jpeg",
                    tierType = TrashTierType.MEDIASTORE,
                    state = TrashItemState.TRASHED,
                    trashedAtEpochMs = nowMs - 1_000L,
                    expiresAtEpochMs = nowMs + 86_400_000L,
                ),
                VoidTrashEntity(
                    uuidName = "uuid-media-missing",
                    originalPath = File(volumeRoot, "DCIM/missing.jpg").absolutePath,
                    trashPath = missingMediaUri.toString(),
                    fileSize = 2048L,
                    diskBlocksBytes = 4096L,
                    mimeType = "image/jpeg",
                    tierType = TrashTierType.MEDIASTORE,
                    state = TrashItemState.TRASHED,
                    trashedAtEpochMs = nowMs - 1_000L,
                    expiresAtEpochMs = nowMs + 86_400_000L,
                ),
                VoidTrashEntity(
                    uuidName = "uuid-media-unavail",
                    originalPath = File(volumeRoot, "DCIM/unavail.jpg").absolutePath,
                    trashPath = unavailMediaUri.toString(),
                    fileSize = 2048L,
                    diskBlocksBytes = 4096L,
                    mimeType = "image/jpeg",
                    tierType = TrashTierType.MEDIASTORE,
                    state = TrashItemState.TRASHED,
                    trashedAtEpochMs = nowMs - 1_000L,
                    expiresAtEpochMs = nowMs + 86_400_000L,
                ),
            )
            assertTrue(
                TrashManifestJournalManager.writeManifestAtomically(
                    trashDir = trashDir,
                    entities = manifestEntities,
                    generatedAtEpochMs = nowMs,
                ),
            )

            val engine = HybridTrashEngine(
                appContext = context,
                voidTrashDao = database.voidTrashDao(),
                cleanupHistoryDao = database.cleanupHistoryDao(),
                preferencesRepository = preferencesRepository,
                volumeRootsProvider = { listOf(volumeRoot) },
                mediaScannerNotifier = {},
                nowMsProvider = { nowMs },
                sdkIntProvider = { 35 },
                mediaStoreStatusProvider = { uris ->
                    uris.associateWith { uri ->
                        when (uri) {
                            validMediaUri -> MediaStoreTrashHelper.MediaStoreUriStatus.TRASHED
                            missingMediaUri -> MediaStoreTrashHelper.MediaStoreUriStatus.MISSING
                            else -> MediaStoreTrashHelper.MediaStoreUriStatus.UNAVAILABLE
                        }
                    }
                },
            )

            val candidate = engine.inspectDisasterRecoveryCandidate()
            assertNotNull(candidate)
            val candidateUuids = candidate!!.entries.map { it.uuidName }.toSet()
            assertEquals(setOf("uuid-recover-private", "uuid-media-valid"), candidateUuids)

            assertEquals(2, engine.recoverFromManifest())
            assertNull(engine.inspectDisasterRecoveryCandidate())
            assertEquals(3, database.voidTrashDao().getTrashedSnapshot().size)
        }
}
