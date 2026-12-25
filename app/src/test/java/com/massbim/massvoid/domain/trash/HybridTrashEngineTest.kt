package com.massbim.massvoid.domain.trash

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import com.massbim.massvoid.data.local.MassVoidDatabase
import com.massbim.massvoid.data.local.dao.VoidTrashDao
import com.massbim.massvoid.data.local.entity.VoidTrashEntity
import com.massbim.massvoid.data.preferences.MassVoidPreferencesRepository
import com.massbim.massvoid.worker.TrashPurgeWorker
import com.massbim.massvoid.domain.WhitelistMatcher
import com.massbim.massvoid.domain.scanner.ExploreToolCategory
import com.massbim.massvoid.domain.scanner.JunkFindingKind
import com.massbim.massvoid.domain.scanner.ScanFindingItem
import com.massbim.massvoid.domain.scanner.ScanZone
import kotlinx.coroutines.flow.first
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
class HybridTrashEngineTest {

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
        volumeRoot = tempFolder.newFolder("primary_vol")
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `two-phase commit moves file to massvoid_trash with nomedia and restores to recreated original folder`() = runTest {
        val nowMs = 1_765_850_000_000L
        val originalDir = File(volumeRoot, "Download/SisaLama").apply { assertTrue(mkdirs()) }
        val targetFile = File(originalDir, "old_archive.txt").apply {
            writeText("data penting sementara")
            assertTrue(setLastModified(nowMs - 3_600_000L))
        }
        val canonical = WhitelistMatcher.toCanonicalPath(targetFile)
        val scannedPaths = mutableListOf<String>()

        val engine = HybridTrashEngine(
            appContext = context,
            voidTrashDao = database.voidTrashDao(),
            cleanupHistoryDao = database.cleanupHistoryDao(),
            preferencesRepository = preferencesRepository,
            volumeRootsProvider = { listOf(volumeRoot) },
            usableSpaceProvider = { 1_000_000_000L },
            mediaScannerNotifier = { scannedPaths.addAll(it) },
            nowMsProvider = { nowMs },
            sdkIntProvider = { 35 },
        )

        val item = ScanFindingItem(
            id = canonical,
            name = targetFile.name,
            canonicalPath = canonical,
            parentFolderPath = WhitelistMatcher.toCanonicalPath(originalDir),
            diskBytes = 4096L,
            logicalBytes = targetFile.length(),
            lastModifiedEpochMs = targetFile.lastModified(),
            isDirectory = false,
            zone = ScanZone.SAFE,
            toolCategory = ExploreToolCategory.SAFE_JUNK,
            kind = JunkFindingKind.TEMP_FILE,
        )

        val outcome = engine.executeCleanup(
            candidates = listOf(item),
            mode = CleanupMode.MOVE_TO_TRASH,
            categoryLabel = "safe_junk",
        )

        assertEquals(1, outcome.succeededCount)
        assertEquals(0, outcome.failedCount)
        assertEquals(4096L, outcome.reclaimedBytes)
        assertFalse(targetFile.exists())

        val trashDir = File(volumeRoot, TrashManifestJournalManager.TRASH_DIR_NAME)
        assertTrue(trashDir.isDirectory)
        assertTrue(File(trashDir, TrashManifestJournalManager.NOMEDIA_FILE_NAME).isFile)
        assertTrue(File(trashDir, TrashManifestJournalManager.MANIFEST_FILE_NAME).isFile)

        val trashedRows = database.voidTrashDao().getTrashedSnapshot()
        assertEquals(1, trashedRows.size)
        val row = trashedRows.first()
        assertEquals(TrashItemState.TRASHED, row.state)
        assertEquals(TrashTierType.PRIVATE_TRASH, row.tierType)
        assertTrue(File(row.trashPath).isFile)
        assertTrue(canonical in scannedPaths)

        val history = database.cleanupHistoryDao().observeAll().first()
        assertEquals(1, history.size)
        assertEquals("VOID_TRASH", history.first().trashMode)
        assertEquals(4096L, history.first().reclaimedBytes)

        // Hapus folder induk asli untuk menguji safeMkdirs() saat Restore
        assertTrue(originalDir.delete())
        scannedPaths.clear()

        val restoreOutcome = engine.restoreTrashItems(listOf(row))
        assertEquals(1, restoreOutcome.succeededCount)
        assertTrue(targetFile.isFile)
        assertEquals("data penting sementara", targetFile.readText())
        assertTrue(database.voidTrashDao().getTrashedSnapshot().isEmpty())
        assertTrue(canonical in scannedPaths)
        val manifestAfterRestore = TrashManifestJournalManager.readManifest(trashDir)
        assertNotNull(manifestAfterRestore)
        assertTrue(manifestAfterRestore!!.items.isEmpty())
    }

    @Test
    fun `rejects move to trash when usableSpace is not greater than 110 percent of file size without leaving PENDING_TRASH`() = runTest {
        val nowMs = 1_765_850_000_000L
        val targetFile = File(volumeRoot, "big_log.bak").apply {
            writeBytes(ByteArray(1_000))
            assertTrue(setLastModified(nowMs - 3_600_000L))
        }
        val canonical = WhitelistMatcher.toCanonicalPath(targetFile)

        val engine = HybridTrashEngine(
            appContext = context,
            voidTrashDao = database.voidTrashDao(),
            cleanupHistoryDao = database.cleanupHistoryDao(),
            preferencesRepository = preferencesRepository,
            volumeRootsProvider = { listOf(volumeRoot) },
            // 1000 * 1.1 = 1100; berikan tepat 1100 sehingga usableSpace > 1100 gagal
            usableSpaceProvider = { 1_100L },
            mediaScannerNotifier = {},
            nowMsProvider = { nowMs },
            sdkIntProvider = { 35 },
        )

        val item = ScanFindingItem(
            id = canonical,
            name = targetFile.name,
            canonicalPath = canonical,
            parentFolderPath = WhitelistMatcher.toCanonicalPath(volumeRoot),
            diskBytes = 4096L,
            logicalBytes = targetFile.length(),
            lastModifiedEpochMs = targetFile.lastModified(),
            isDirectory = false,
            zone = ScanZone.SAFE,
            toolCategory = ExploreToolCategory.SAFE_JUNK,
            kind = JunkFindingKind.TEMP_FILE,
        )

        val outcome = engine.executeCleanup(
            candidates = listOf(item),
            mode = CleanupMode.MOVE_TO_TRASH,
            categoryLabel = "safe_junk",
        )

        assertEquals(0, outcome.succeededCount)
        assertEquals(1, outcome.failedCount)
        assertNotNull(outcome.errorMessage)
        assertTrue(targetFile.exists())
        assertTrue(database.voidTrashDao().getAllSnapshot().isEmpty())
    }

    @Test
    fun `permanent delete removes file immediately, notifies MediaScanner, and logs PERMANENT history`() = runTest {
        val nowMs = 1_765_850_000_000L
        val targetFile = File(volumeRoot, "DCIM/photo_copy.jpg").apply {
            parentFile?.let { assertTrue(it.mkdirs()) }
            writeBytes(ByteArray(512))
            assertTrue(setLastModified(nowMs - 3_600_000L))
        }
        val canonical = WhitelistMatcher.toCanonicalPath(targetFile)
        val scannedPaths = mutableListOf<String>()

        val engine = HybridTrashEngine(
            appContext = context,
            voidTrashDao = database.voidTrashDao(),
            cleanupHistoryDao = database.cleanupHistoryDao(),
            preferencesRepository = preferencesRepository,
            volumeRootsProvider = { listOf(volumeRoot) },
            usableSpaceProvider = { 1_000_000_000L },
            mediaScannerNotifier = { scannedPaths.addAll(it) },
            nowMsProvider = { nowMs },
            sdkIntProvider = { 35 },
        )

        val item = ScanFindingItem(
            id = canonical,
            name = targetFile.name,
            canonicalPath = canonical,
            parentFolderPath = WhitelistMatcher.toCanonicalPath(targetFile.parentFile!!),
            diskBytes = 4096L,
            logicalBytes = targetFile.length(),
            lastModifiedEpochMs = targetFile.lastModified(),
            isDirectory = false,
            zone = ScanZone.REVIEW,
            toolCategory = ExploreToolCategory.DUPLICATE_FILES,
            kind = JunkFindingKind.DUPLICATE_COPY,
        )

        val outcome = engine.executeCleanup(
            candidates = listOf(item),
            mode = CleanupMode.PERMANENT_DELETE,
            categoryLabel = "duplicate_files",
        )

        assertEquals(1, outcome.succeededCount)
        assertFalse(targetFile.exists())
        assertTrue(database.voidTrashDao().getAllSnapshot().isEmpty())
        assertTrue(canonical in scannedPaths)

        val history = database.cleanupHistoryDao().observeAll().first()
        assertEquals(1, history.size)
        assertEquals("PERMANENT", history.first().trashMode)
    }

    @Test
    fun `cleanupOrphanedEntries preserves MEDIASTORE entry when UNAVAILABLE and removes MISSING entry`() = runTest {
        val nowMs = 1_765_850_000_000L
        val unavailableUri = Uri.parse("content://media/external/images/media/101")
        val missingUri = Uri.parse("content://media/external/images/media/102")

        val _ = database.voidTrashDao().upsert(
            VoidTrashEntity(
                uuidName = "uuid-unavailable",
                originalPath = "${WhitelistMatcher.toCanonicalPath(volumeRoot)}/DCIM/temp1.jpg",
                trashPath = unavailableUri.toString(),
                fileSize = 1000L,
                diskBlocksBytes = 4096L,
                mimeType = "image/jpeg",
                tierType = TrashTierType.MEDIASTORE,
                state = TrashItemState.TRASHED,
                trashedAtEpochMs = nowMs - 10_000L,
                expiresAtEpochMs = nowMs + 86_400_000L,
            ),
        )
        val _ = database.voidTrashDao().upsert(
            VoidTrashEntity(
                uuidName = "uuid-missing",
                originalPath = "${WhitelistMatcher.toCanonicalPath(volumeRoot)}/DCIM/temp2.jpg",
                trashPath = missingUri.toString(),
                fileSize = 1000L,
                diskBlocksBytes = 4096L,
                mimeType = "image/jpeg",
                tierType = TrashTierType.MEDIASTORE,
                state = TrashItemState.TRASHED,
                trashedAtEpochMs = nowMs - 10_000L,
                expiresAtEpochMs = nowMs + 86_400_000L,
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
                        unavailableUri -> MediaStoreTrashHelper.MediaStoreUriStatus.UNAVAILABLE
                        missingUri -> MediaStoreTrashHelper.MediaStoreUriStatus.MISSING
                        else -> MediaStoreTrashHelper.MediaStoreUriStatus.TRASHED
                    }
                }
            },
        )

        val removed = engine.cleanupOrphanedEntries()
        assertEquals(1, removed)

        val remaining = database.voidTrashDao().getTrashedSnapshot()
        assertEquals(1, remaining.size)
        assertEquals("uuid-unavailable", remaining.first().uuidName)
    }

    @Test
    fun `completeMediaStoreConsentBatch counts MISSING as permanent delete success and UNAVAILABLE as failed`() = runTest {
        val nowMs = 1_765_850_000_000L
        val deletedUri = Uri.parse("content://media/external/images/media/201")
        val unavailableUri = Uri.parse("content://media/external/images/media/202")

        val deletedId = database.voidTrashDao().upsert(
            VoidTrashEntity(
                uuidName = "uuid-del-201",
                originalPath = "${WhitelistMatcher.toCanonicalPath(volumeRoot)}/DCIM/a.jpg",
                trashPath = deletedUri.toString(),
                fileSize = 2000L,
                diskBlocksBytes = 4096L,
                mimeType = "image/jpeg",
                tierType = TrashTierType.MEDIASTORE,
                state = TrashItemState.TRASHED,
                trashedAtEpochMs = nowMs - 10_000L,
                expiresAtEpochMs = nowMs + 86_400_000L,
            ),
        )
        val unavailableId = database.voidTrashDao().upsert(
            VoidTrashEntity(
                uuidName = "uuid-unavail-202",
                originalPath = "${WhitelistMatcher.toCanonicalPath(volumeRoot)}/DCIM/b.jpg",
                trashPath = unavailableUri.toString(),
                fileSize = 2000L,
                diskBlocksBytes = 4096L,
                mimeType = "image/jpeg",
                tierType = TrashTierType.MEDIASTORE,
                state = TrashItemState.TRASHED,
                trashedAtEpochMs = nowMs - 10_000L,
                expiresAtEpochMs = nowMs + 86_400_000L,
            ),
        )

        val deletedEntity = database.voidTrashDao().getById(deletedId)!!
        val unavailableEntity = database.voidTrashDao().getById(unavailableId)!!

        val dummySender = android.app.PendingIntent.getActivity(
            context,
            0,
            android.content.Intent(),
            android.app.PendingIntent.FLAG_IMMUTABLE,
        ).intentSender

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
                    if (uri == deletedUri) {
                        MediaStoreTrashHelper.MediaStoreUriStatus.MISSING
                    } else {
                        MediaStoreTrashHelper.MediaStoreUriStatus.UNAVAILABLE
                    }
                }
            },
        )

        val outcome = engine.completeMediaStoreConsentBatch(
            PendingMediaStoreBatchConsent(
                intentSender = dummySender,
                action = MediaStoreConsentAction.PERMANENT_DELETE,
                currentBatchUris = listOf(deletedUri, unavailableUri),
                remainingBatches = emptyList(),
                findingsByUri = emptyMap(),
                entitiesByUri = mapOf(
                    deletedUri to deletedEntity,
                    unavailableUri to unavailableEntity,
                ),
                retentionDays = 14,
                categoryLabel = "TRASH_PURGE",
                startedAtEpochMs = nowMs - 500L,
                accumulatedSucceededCount = 0,
                accumulatedFailedCount = 0,
                accumulatedSkippedStaleCount = 0,
                accumulatedReclaimedBytes = 0L,
            ),
        )

        assertEquals(1, outcome.succeededCount)
        assertEquals(1, outcome.failedCount)
        assertEquals(4096L, outcome.reclaimedBytes)
        val remaining = database.voidTrashDao().getTrashedSnapshot()
        assertEquals(1, remaining.size)
        assertEquals("uuid-unavail-202", remaining.first().uuidName)
    }

    @Test
    fun `two-phase commit rolls back physical file and deletes PENDING_TRASH when updateState returns 0`() = runTest {
        val nowMs = 1_765_850_000_000L
        val originalDir = File(volumeRoot, "Download/RollbackTest").apply { assertTrue(mkdirs()) }
        val targetFile = File(originalDir, "important.tmp").apply {
            writeText("isi asli harus utuh")
            assertTrue(setLastModified(nowMs - 3_600_000L))
        }
        val canonical = WhitelistMatcher.toCanonicalPath(targetFile)

        val realDao = database.voidTrashDao()
        val failingUpdateDao = object : VoidTrashDao by realDao {
            override suspend fun updateState(id: Long, newState: String): Int = 0
        }

        val engine = HybridTrashEngine(
            appContext = context,
            voidTrashDao = failingUpdateDao,
            cleanupHistoryDao = database.cleanupHistoryDao(),
            preferencesRepository = preferencesRepository,
            volumeRootsProvider = { listOf(volumeRoot) },
            usableSpaceProvider = { 1_000_000_000L },
            mediaScannerNotifier = {},
            nowMsProvider = { nowMs },
            sdkIntProvider = { 35 },
        )

        val item = ScanFindingItem(
            id = canonical,
            name = targetFile.name,
            canonicalPath = canonical,
            parentFolderPath = WhitelistMatcher.toCanonicalPath(originalDir),
            diskBytes = 4096L,
            logicalBytes = targetFile.length(),
            lastModifiedEpochMs = targetFile.lastModified(),
            isDirectory = false,
            zone = ScanZone.SAFE,
            toolCategory = ExploreToolCategory.SAFE_JUNK,
            kind = JunkFindingKind.TEMP_FILE,
        )

        val outcome = engine.executeCleanup(
            candidates = listOf(item),
            mode = CleanupMode.MOVE_TO_TRASH,
            categoryLabel = "safe_junk",
        )

        assertEquals(0, outcome.succeededCount)
        assertEquals(1, outcome.failedCount)
        assertTrue(targetFile.isFile)
        assertEquals("isi asli harus utuh", targetFile.readText())
        assertTrue(realDao.getAllSnapshot().isEmpty())
        val trashDir = File(volumeRoot, TrashManifestJournalManager.TRASH_DIR_NAME)
        val leftoverFiles = trashDir.listFiles().orEmpty().filter {
            it.name != TrashManifestJournalManager.NOMEDIA_FILE_NAME &&
                it.name != TrashManifestJournalManager.MANIFEST_FILE_NAME
        }
        assertTrue(leftoverFiles.isEmpty())
    }

    @Test
    fun `volume root mismatch fails safely without copying external file into internal storage`() = runTest {
        val nowMs = 1_765_850_000_000L
        val unmountedVolumeRoot = tempFolder.newFolder("unmounted_sd")
        val externalFile = File(unmountedVolumeRoot, "DCIM/orphaned_sd.tmp").apply {
            parentFile?.let { assertTrue(it.mkdirs()) }
            writeText("data sd card")
            assertTrue(setLastModified(nowMs - 3_600_000L))
        }
        val canonical = WhitelistMatcher.toCanonicalPath(externalFile)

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

        val item = ScanFindingItem(
            id = canonical,
            name = externalFile.name,
            canonicalPath = canonical,
            parentFolderPath = WhitelistMatcher.toCanonicalPath(externalFile.parentFile!!),
            diskBytes = 4096L,
            logicalBytes = externalFile.length(),
            lastModifiedEpochMs = externalFile.lastModified(),
            isDirectory = false,
            zone = ScanZone.SAFE,
            toolCategory = ExploreToolCategory.SAFE_JUNK,
            kind = JunkFindingKind.TEMP_FILE,
        )

        val outcome = engine.executeCleanup(
            candidates = listOf(item),
            mode = CleanupMode.MOVE_TO_TRASH,
            categoryLabel = "safe_junk",
        )

        assertEquals(0, outcome.succeededCount)
        assertEquals(1, outcome.failedCount)
        assertTrue(externalFile.isFile)
        assertFalse(File(volumeRoot, TrashManifestJournalManager.TRASH_DIR_NAME).exists())
        assertTrue(database.voidTrashDao().getAllSnapshot().isEmpty())
    }

    @Test
    fun `purgeExpiredItems marks MEDIASTORE consent-required without infinite retry while purging PRIVATE_TRASH`() =
        runTest {
            val nowMs = 1_765_850_000_000L
            val trashDir = TrashManifestJournalManager.ensureTrashDirectoryReady(volumeRoot)!!
            val privateExpiredFile = File(trashDir, "uuid-private-exp").apply { writeText("expired") }
            val mediaUri = Uri.parse("content://media/external/images/media/901")

            val mediaRowId = database.voidTrashDao().upsert(
                VoidTrashEntity(
                    uuidName = "uuid-media-exp",
                    originalPath = File(volumeRoot, "DCIM/photo.jpg").absolutePath,
                    trashPath = mediaUri.toString(),
                    fileSize = 2000L,
                    diskBlocksBytes = 4096L,
                    mimeType = "image/jpeg",
                    tierType = TrashTierType.MEDIASTORE,
                    state = TrashItemState.TRASHED,
                    trashedAtEpochMs = nowMs - 15L * TrashRetentionPolicy.DAY_MILLIS,
                    expiresAtEpochMs = nowMs - 1_000L,
                ),
            )
            val _ = database.voidTrashDao().upsert(
                VoidTrashEntity(
                    uuidName = "uuid-private-exp",
                    originalPath = File(volumeRoot, "Download/old.tmp").absolutePath,
                    trashPath = privateExpiredFile.absolutePath,
                    fileSize = 7L,
                    diskBlocksBytes = 4096L,
                    mimeType = "application/octet-stream",
                    tierType = TrashTierType.PRIVATE_TRASH,
                    state = TrashItemState.TRASHED,
                    trashedAtEpochMs = nowMs - 15L * TrashRetentionPolicy.DAY_MILLIS,
                    expiresAtEpochMs = nowMs - 1_000L,
                ),
            )

            var deleteAttempts = 0
            val engine = HybridTrashEngine(
                appContext = context,
                voidTrashDao = database.voidTrashDao(),
                cleanupHistoryDao = database.cleanupHistoryDao(),
                preferencesRepository = preferencesRepository,
                volumeRootsProvider = { listOf(volumeRoot) },
                mediaScannerNotifier = {},
                nowMsProvider = { nowMs },
                sdkIntProvider = { 35 },
                mediaStoreDirectDeleter = {
                    deleteAttempts++
                    MediaStoreTrashHelper.DirectDeleteResult.CONSENT_REQUIRED
                },
            )

            val firstPurged = engine.purgeExpiredItems()
            assertEquals(1, firstPurged)
            assertFalse(privateExpiredFile.exists())
            assertEquals(1, deleteAttempts)

            val updatedMediaEntity = database.voidTrashDao().getById(mediaRowId)
            assertNotNull(updatedMediaEntity)
            assertEquals(TrashItemState.PURGE_REQUIRES_CONSENT, updatedMediaEntity!!.state)
            assertEquals(1, database.voidTrashDao().observeTrashed().first().size)

            // Pemanggilan kedua tidak boleh mengulang delete MediaStore terus-menerus
            val secondPurged = engine.purgeExpiredItems()
            assertEquals(0, secondPurged)
            assertEquals(1, deleteAttempts)
        }

    @Test
    fun `restoreTrashItems and permanentlyDeleteTrashItems reject entities with path traversal`() = runTest {
        val outsideFile = File(volumeRoot, "Download/outside.txt").apply {
            parentFile?.let { assertTrue(it.mkdirs()) }
            writeText("do not touch")
        }
        val validTrashDir = TrashManifestJournalManager.ensureTrashDirectoryReady(volumeRoot)!!
        val validTrashFile = File(validTrashDir, "uuid-good").apply { writeText("trash") }

        val badOriginal = VoidTrashEntity(
            id = 10L,
            uuidName = "uuid-bad-orig",
            originalPath = "/data/data/com.massbim.massvoid/files/secret.db",
            trashPath = validTrashFile.absolutePath,
            fileSize = 5L,
            diskBlocksBytes = 4096L,
            mimeType = "text/plain",
            tierType = TrashTierType.PRIVATE_TRASH,
            state = TrashItemState.TRASHED,
            trashedAtEpochMs = 1_000L,
            expiresAtEpochMs = 2_000L,
        )
        val badTrashOutside = VoidTrashEntity(
            id = 11L,
            uuidName = "uuid-bad-trash",
            originalPath = File(volumeRoot, "Download/target.txt").absolutePath,
            trashPath = outsideFile.absolutePath,
            fileSize = 12L,
            diskBlocksBytes = 4096L,
            mimeType = "text/plain",
            tierType = TrashTierType.PRIVATE_TRASH,
            state = TrashItemState.TRASHED,
            trashedAtEpochMs = 1_000L,
            expiresAtEpochMs = 2_000L,
        )

        val engine = HybridTrashEngine(
            appContext = context,
            voidTrashDao = database.voidTrashDao(),
            cleanupHistoryDao = database.cleanupHistoryDao(),
            preferencesRepository = preferencesRepository,
            volumeRootsProvider = { listOf(volumeRoot) },
            mediaScannerNotifier = {},
        )

        val restoreOutcome = engine.restoreTrashItems(listOf(badOriginal, badTrashOutside))
        assertEquals(0, restoreOutcome.succeededCount)
        assertEquals(2, restoreOutcome.failedCount)

        val purgeOutcome = engine.permanentlyDeleteTrashItems(listOf(badOriginal, badTrashOutside))
        assertEquals(0, purgeOutcome.succeededCount)
        assertEquals(2, purgeOutcome.failedCount)
        assertTrue(outsideFile.exists())
        assertTrue(validTrashFile.exists())
    }

    @Test
    fun `TrashPurgeWorker classifies permanent errors as failure and transient errors as retry up to limit`() {
        assertEquals(
            ListenableWorker.Result.failure(),
            TrashPurgeWorker.classifyFailureResult(SecurityException("denied"), runAttemptCount = 0),
        )
        assertEquals(
            ListenableWorker.Result.failure(),
            TrashPurgeWorker.classifyFailureResult(IllegalStateException("corrupt"), runAttemptCount = 0),
        )
        assertEquals(
            ListenableWorker.Result.retry(),
            TrashPurgeWorker.classifyFailureResult(java.io.IOException("storage busy"), runAttemptCount = 0),
        )
        assertEquals(
            ListenableWorker.Result.failure(),
            TrashPurgeWorker.classifyFailureResult(
                java.io.IOException("storage busy"),
                runAttemptCount = TrashPurgeWorker.MAX_TRANSIENT_RETRIES,
            ),
        )
    }
}
