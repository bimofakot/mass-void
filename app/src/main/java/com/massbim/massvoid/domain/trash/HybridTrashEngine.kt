package com.massbim.massvoid.domain.trash

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.massbim.massvoid.R
import com.massbim.massvoid.core.util.DiskBlockStat
import com.massbim.massvoid.core.util.FileSafeguards
import com.massbim.massvoid.core.util.LocaleFormatters
import com.massbim.massvoid.data.local.dao.CleanupHistoryDao
import com.massbim.massvoid.data.local.dao.VoidTrashDao
import com.massbim.massvoid.data.local.entity.CleanupHistoryEntity
import com.massbim.massvoid.data.local.entity.VoidTrashEntity
import com.massbim.massvoid.data.preferences.MassVoidPreferencesRepository
import com.massbim.massvoid.domain.WhitelistMatcher
import com.massbim.massvoid.domain.scanner.JunkFindingKind
import com.massbim.massvoid.domain.scanner.SafeJunkScanner
import com.massbim.massvoid.domain.scanner.ScanFindingItem
import com.massbim.massvoid.domain.scanner.StorageVolumeDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

/**
 * Mesin Hybrid Safe Trash 3-Tier (v0.6.0):
 * - Tier 1: Media Android 11+ (MediaStore.createTrashRequest batching maks 100 URI)
 * - Tier 2: Non-Media, Android 8-10, & MicroSD (.massvoid_trash/ UUID + .nomedia + Two-Phase Commit + jurnal atomik)
 * - Tier 3: Hapus Permanen + sinkronisasi MediaScannerConnection
 */
class HybridTrashEngine(
    private val appContext: Context,
    private val voidTrashDao: VoidTrashDao,
    private val cleanupHistoryDao: CleanupHistoryDao,
    private val preferencesRepository: MassVoidPreferencesRepository,
    private val volumeRootsProvider: () -> List<File> = { defaultVolumeRoots(appContext) },
    private val usableSpaceProvider: (File) -> Long = { dir -> dir.usableSpace },
    private val mediaScannerNotifier: (List<String>) -> Unit = { paths ->
        MediaStoreTrashHelper.scanMediaPaths(appContext, paths)
    },
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() },
    private val sdkIntProvider: () -> Int = { Build.VERSION.SDK_INT },
    private val mediaStoreStatusProvider: (List<Uri>) -> Map<Uri, MediaStoreTrashHelper.MediaStoreUriStatus> = { uris ->
        MediaStoreTrashHelper.queryDetailedMediaStoreStates(appContext, uris)
    },
    private val mediaStoreDirectDeleter: (Uri) -> MediaStoreTrashHelper.DirectDeleteResult = { uri ->
        MediaStoreTrashHelper.deleteMediaStoreUriWithStatus(appContext, uri)
    },
) {

    fun validateCandidates(items: List<ScanFindingItem>): CleanupValidationSummary {
        val nowMs = nowMsProvider()
        val valid = mutableListOf<ScanFindingItem>()
        val skipped = mutableListOf<ScanFindingItem>()
        var totalDisk = 0L
        var totalLogical = 0L

        for (item in items) {
            if (item.isProtectedOriginal) {
                skipped += item
                continue
            }
            val file = File(item.canonicalPath)
            val isValid = SafeJunkScanner.isStillValidForCleanup(
                file = file,
                expectedSize = item.logicalBytes,
                expectedLastModified = item.lastModifiedEpochMs,
                nowMs = nowMs,
                allowNonEmptyDirectory = item.kind == JunkFindingKind.CORPSE_FOLDER,
            )
            if (isValid) {
                valid += item
                totalDisk += item.diskBytes
                totalLogical += item.logicalBytes
            } else {
                skipped += item
            }
        }

        return CleanupValidationSummary(
            validItems = valid,
            skippedStaleItems = skipped,
            totalDiskBytes = totalDisk,
            totalLogicalBytes = totalLogical,
        )
    }

    suspend fun executeCleanup(
        candidates: List<ScanFindingItem>,
        mode: CleanupMode,
        categoryLabel: String,
    ): CleanupExecutionOutcome = withContext(Dispatchers.IO) {
        val startedAtMs = nowMsProvider()
        val validation = validateCandidates(candidates)
        if (validation.validItems.isEmpty()) {
            return@withContext CleanupExecutionOutcome(
                succeededCount = 0,
                failedCount = 0,
                skippedStaleCount = validation.skippedStaleItems.size,
                reclaimedBytes = 0L,
                mode = mode,
                durationMs = (nowMsProvider() - startedAtMs).coerceAtLeast(1L),
                errorMessage = if (validation.skippedStaleItems.isNotEmpty()) {
                    "Semua file terpilih sudah berubah atau tidak memenuhi masa aman sebelum pembersihan."
                } else {
                    "Tidak ada item valid untuk diproses."
                },
            )
        }

        val retentionDays = preferencesRepository.readTrashRetentionDays()
        when (mode) {
            CleanupMode.PERMANENT_DELETE -> executePermanentDeleteCleanup(
                validItems = validation.validItems,
                skippedStaleCount = validation.skippedStaleItems.size,
                categoryLabel = categoryLabel,
                retentionDays = retentionDays,
                startedAtMs = startedAtMs,
            )

            CleanupMode.MOVE_TO_TRASH -> executeHybridMoveToTrash(
                validItems = validation.validItems,
                skippedStaleCount = validation.skippedStaleItems.size,
                categoryLabel = categoryLabel,
                retentionDays = retentionDays,
                startedAtMs = startedAtMs,
            )
        }
    }

    private suspend fun executeHybridMoveToTrash(
        validItems: List<ScanFindingItem>,
        skippedStaleCount: Int,
        categoryLabel: String,
        retentionDays: Int,
        startedAtMs: Long,
    ): CleanupExecutionOutcome {
        val sdkInt = sdkIntProvider()
        val tier1UriToItem = LinkedHashMap<Uri, ScanFindingItem>()
        val tier2Items = mutableListOf<ScanFindingItem>()

        for (item in validItems) {
            if (MediaStoreTrashHelper.isEligibleForTier1MediaStoreTrash(item, sdkInt)) {
                val mime = MediaStoreTrashHelper.resolveMimeType(item.name, item.isDirectory)
                val resolvedUri = MediaStoreTrashHelper.resolveMediaStoreUri(
                    context = appContext,
                    canonicalPath = item.canonicalPath,
                    mimeType = mime,
                    includeTrashed = false,
                )
                if (resolvedUri != null) {
                    tier1UriToItem[resolvedUri] = item
                } else {
                    tier2Items += item
                }
            } else {
                tier2Items += item
            }
        }

        var succeededCount = 0
        var failedCount = 0
        var reclaimedBytes = 0L
        var spaceErrorMessage: String? = null
        val affectedScanPaths = mutableListOf<String>()
        val roots = volumeRootsProvider()

        for (item in tier2Items) {
            val moveResult = moveItemToPrivateTrashTwoPhase(
                item = item,
                volumeRoots = roots,
                retentionDays = retentionDays,
            )
            when (moveResult) {
                is PrivateTrashMoveResult.Success -> {
                    succeededCount++
                    reclaimedBytes += moveResult.reclaimedBytes
                    affectedScanPaths += item.canonicalPath
                }

                is PrivateTrashMoveResult.InsufficientSpace -> {
                    failedCount++
                    spaceErrorMessage = moveResult.message
                    break
                }

                is PrivateTrashMoveResult.Failed -> {
                    failedCount++
                }
            }
        }

        if (succeededCount > 0) {
            syncManifestsAcrossVolumes(roots)
            mediaScannerNotifier(affectedScanPaths)
        }

        if (spaceErrorMessage != null && tier1UriToItem.isEmpty()) {
            val durationMs = (nowMsProvider() - startedAtMs).coerceAtLeast(1L)
            if (succeededCount > 0) {
                recordCleanupHistoryAndNotify(
                    categoryLabel = categoryLabel,
                    itemsCount = succeededCount,
                    reclaimedBytes = reclaimedBytes,
                    trashMode = CleanupMode.MOVE_TO_TRASH.historyModeKey,
                    durationMs = durationMs,
                )
            }
            return CleanupExecutionOutcome(
                succeededCount = succeededCount,
                failedCount = failedCount,
                skippedStaleCount = skippedStaleCount,
                reclaimedBytes = reclaimedBytes,
                mode = CleanupMode.MOVE_TO_TRASH,
                durationMs = durationMs,
                errorMessage = spaceErrorMessage,
            )
        }

        if (tier1UriToItem.isNotEmpty()) {
            val batches = MediaStoreUriBatcher.chunkUris(tier1UriToItem.keys.toList())
            val firstBatch = batches.firstOrNull().orEmpty()
            val intentSender = MediaStoreTrashHelper.createTrashRequestIntentSender(
                context = appContext,
                uris = firstBatch,
                putInTrash = true,
            )
            if (intentSender != null) {
                return CleanupExecutionOutcome(
                    succeededCount = succeededCount,
                    failedCount = failedCount,
                    skippedStaleCount = skippedStaleCount,
                    reclaimedBytes = reclaimedBytes,
                    mode = CleanupMode.MOVE_TO_TRASH,
                    durationMs = (nowMsProvider() - startedAtMs).coerceAtLeast(1L),
                    errorMessage = spaceErrorMessage,
                    pendingMediaStoreConsent = PendingMediaStoreBatchConsent(
                        intentSender = intentSender,
                        action = MediaStoreConsentAction.MOVE_TO_TRASH,
                        currentBatchUris = firstBatch,
                        remainingBatches = batches.drop(1),
                        findingsByUri = tier1UriToItem,
                        entitiesByUri = emptyMap(),
                        retentionDays = retentionDays,
                        categoryLabel = categoryLabel,
                        startedAtEpochMs = startedAtMs,
                        accumulatedSucceededCount = succeededCount,
                        accumulatedFailedCount = failedCount,
                        accumulatedSkippedStaleCount = skippedStaleCount,
                        accumulatedReclaimedBytes = reclaimedBytes,
                    ),
                )
            } else {
                // Fallback ke Tier 2 bila sistem tidak bisa membuat TrashRequest IntentSender
                val fallbackPaths = mutableListOf<String>()
                var fallbackMoved = 0
                for ((_, mediaItem) in tier1UriToItem) {
                    when (val fallbackResult = moveItemToPrivateTrashTwoPhase(mediaItem, roots, retentionDays)) {
                        is PrivateTrashMoveResult.Success -> {
                            succeededCount++
                            fallbackMoved++
                            reclaimedBytes += fallbackResult.reclaimedBytes
                            fallbackPaths += mediaItem.canonicalPath
                        }

                        is PrivateTrashMoveResult.InsufficientSpace -> {
                            failedCount++
                            spaceErrorMessage = fallbackResult.message
                            break
                        }

                        is PrivateTrashMoveResult.Failed -> {
                            failedCount++
                        }
                    }
                }
                if (fallbackMoved > 0) {
                    syncManifestsAcrossVolumes(roots)
                    mediaScannerNotifier(fallbackPaths)
                }
            }
        }

        val durationMs = (nowMsProvider() - startedAtMs).coerceAtLeast(1L)
        if (succeededCount > 0) {
            recordCleanupHistoryAndNotify(
                categoryLabel = categoryLabel,
                itemsCount = succeededCount,
                reclaimedBytes = reclaimedBytes,
                trashMode = CleanupMode.MOVE_TO_TRASH.historyModeKey,
                durationMs = durationMs,
            )
        }
        return CleanupExecutionOutcome(
            succeededCount = succeededCount,
            failedCount = failedCount,
            skippedStaleCount = skippedStaleCount,
            reclaimedBytes = reclaimedBytes,
            mode = CleanupMode.MOVE_TO_TRASH,
            durationMs = durationMs,
            errorMessage = spaceErrorMessage,
        )
    }

    private suspend fun executePermanentDeleteCleanup(
        validItems: List<ScanFindingItem>,
        skippedStaleCount: Int,
        categoryLabel: String,
        retentionDays: Int,
        startedAtMs: Long,
    ): CleanupExecutionOutcome {
        var succeededCount = 0
        var failedCount = 0
        var reclaimedBytes = 0L
        val scannedPaths = mutableListOf<String>()
        val needsMediaStoreConsentUris = LinkedHashMap<Uri, ScanFindingItem>()
        val sdkInt = sdkIntProvider()

        for (item in validItems) {
            val file = File(item.canonicalPath)
            val deletedDirectly = FileSafeguards.safeDeleteRecursively(file)
            if (deletedDirectly) {
                succeededCount++
                reclaimedBytes += item.diskBytes
                scannedPaths += item.canonicalPath
            } else if (sdkInt >= Build.VERSION_CODES.R && !item.isDirectory) {
                val mime = MediaStoreTrashHelper.resolveMimeType(item.name, false)
                val uri = if (MediaStoreTrashHelper.isMediaMimeType(mime)) {
                    MediaStoreTrashHelper.resolveMediaStoreUri(appContext, item.canonicalPath, mime)
                } else {
                    null
                }
                if (uri != null) {
                    needsMediaStoreConsentUris[uri] = item
                } else {
                    failedCount++
                }
            } else {
                failedCount++
            }
        }

        if (scannedPaths.isNotEmpty()) {
            mediaScannerNotifier(scannedPaths)
        }

        if (needsMediaStoreConsentUris.isNotEmpty()) {
            val batches = MediaStoreUriBatcher.chunkUris(needsMediaStoreConsentUris.keys.toList())
            val firstBatch = batches.firstOrNull().orEmpty()
            val intentSender = MediaStoreTrashHelper.createDeleteRequestIntentSender(appContext, firstBatch)
            if (intentSender != null) {
                return CleanupExecutionOutcome(
                    succeededCount = succeededCount,
                    failedCount = failedCount,
                    skippedStaleCount = skippedStaleCount,
                    reclaimedBytes = reclaimedBytes,
                    mode = CleanupMode.PERMANENT_DELETE,
                    durationMs = (nowMsProvider() - startedAtMs).coerceAtLeast(1L),
                    pendingMediaStoreConsent = PendingMediaStoreBatchConsent(
                        intentSender = intentSender,
                        action = MediaStoreConsentAction.PERMANENT_DELETE,
                        currentBatchUris = firstBatch,
                        remainingBatches = batches.drop(1),
                        findingsByUri = needsMediaStoreConsentUris,
                        entitiesByUri = emptyMap(),
                        retentionDays = retentionDays,
                        categoryLabel = categoryLabel,
                        startedAtEpochMs = startedAtMs,
                        accumulatedSucceededCount = succeededCount,
                        accumulatedFailedCount = failedCount,
                        accumulatedSkippedStaleCount = skippedStaleCount,
                        accumulatedReclaimedBytes = reclaimedBytes,
                    ),
                )
            } else {
                failedCount += needsMediaStoreConsentUris.size
            }
        }

        val durationMs = (nowMsProvider() - startedAtMs).coerceAtLeast(1L)
        if (succeededCount > 0) {
            recordCleanupHistoryAndNotify(
                categoryLabel = categoryLabel,
                itemsCount = succeededCount,
                reclaimedBytes = reclaimedBytes,
                trashMode = CleanupMode.PERMANENT_DELETE.historyModeKey,
                durationMs = durationMs,
            )
        }

        return CleanupExecutionOutcome(
            succeededCount = succeededCount,
            failedCount = failedCount,
            skippedStaleCount = skippedStaleCount,
            reclaimedBytes = reclaimedBytes,
            mode = CleanupMode.PERMANENT_DELETE,
            durationMs = durationMs,
        )
    }

    /**
     * Memproses hasil MediaStore IntentSender (termasuk partial cancel atau RESULT_CANCELED)
     * dan melanjutkan batch berikutnya (maksimal 100 URI/batch) jika masih ada.
     */
    suspend fun completeMediaStoreConsentBatch(
        pending: PendingMediaStoreBatchConsent,
    ): CleanupExecutionOutcome = withContext(Dispatchers.IO) {
        val nowMs = nowMsProvider()
        val statuses = mediaStoreStatusProvider(pending.currentBatchUris)
        var batchSucceeded = 0
        var batchFailed = 0
        var batchBytes = 0L
        val affectedPaths = mutableListOf<String>()

        when (pending.action) {
            MediaStoreConsentAction.MOVE_TO_TRASH -> {
                for (uri in pending.currentBatchUris) {
                    val item = pending.findingsByUri[uri] ?: continue
                    val isNowTrashed = statuses[uri] == MediaStoreTrashHelper.MediaStoreUriStatus.TRASHED
                    if (isNowTrashed) {
                        val uuidName = UUID.randomUUID().toString()
                        val mime = MediaStoreTrashHelper.resolveMimeType(item.name, item.isDirectory)
                        val expiresAt = TrashRetentionPolicy.computeExpiresAtEpochMs(nowMs, pending.retentionDays)
                        val entity = VoidTrashEntity(
                            uuidName = uuidName,
                            originalPath = item.canonicalPath,
                            trashPath = uri.toString(),
                            fileSize = item.logicalBytes,
                            diskBlocksBytes = item.diskBytes,
                            mimeType = mime,
                            tierType = TrashTierType.MEDIASTORE,
                            state = TrashItemState.TRASHED,
                            trashedAtEpochMs = nowMs,
                            expiresAtEpochMs = expiresAt,
                        )
                        val _ = voidTrashDao.upsert(entity)
                        batchSucceeded++
                        batchBytes += item.diskBytes
                        affectedPaths += item.canonicalPath
                    } else {
                        batchFailed++
                    }
                }
                if (batchSucceeded > 0) {
                    syncManifestsAcrossVolumes(volumeRootsProvider())
                }
            }

            MediaStoreConsentAction.RESTORE_FROM_TRASH -> {
                for (uri in pending.currentBatchUris) {
                    val entity = pending.entitiesByUri[uri] ?: continue
                    // Berhasil direstore bila status berubah jadi ACTIVE_NOT_TRASHED (IS_TRASHED = 0)
                    if (statuses[uri] == MediaStoreTrashHelper.MediaStoreUriStatus.ACTIVE_NOT_TRASHED) {
                        val _ = voidTrashDao.deleteById(entity.id)
                        batchSucceeded++
                        batchBytes += entity.diskBlocksBytes
                        affectedPaths += entity.originalPath
                    } else {
                        batchFailed++
                    }
                }
                if (batchSucceeded > 0) {
                    syncManifestsAcrossVolumes(volumeRootsProvider())
                }
            }

            MediaStoreConsentAction.PERMANENT_DELETE -> {
                for (uri in pending.currentBatchUris) {
                    val status = statuses[uri]
                    val deletedEntity = pending.entitiesByUri[uri]
                    val findingItem = pending.findingsByUri[uri]
                    if (status == MediaStoreTrashHelper.MediaStoreUriStatus.MISSING) {
                        if (deletedEntity != null) {
                            val _ = voidTrashDao.deleteById(deletedEntity.id)
                            batchBytes += deletedEntity.diskBlocksBytes
                            affectedPaths += deletedEntity.originalPath
                        } else if (findingItem != null) {
                            batchBytes += findingItem.diskBytes
                            affectedPaths += findingItem.canonicalPath
                        }
                        batchSucceeded++
                    } else {
                        batchFailed++
                    }
                }
                if (batchSucceeded > 0 && pending.entitiesByUri.isNotEmpty()) {
                    syncManifestsAcrossVolumes(volumeRootsProvider())
                }
            }
        }

        if (affectedPaths.isNotEmpty()) {
            mediaScannerNotifier(affectedPaths)
        }

        val totalSucceeded = pending.accumulatedSucceededCount + batchSucceeded
        val totalFailed = pending.accumulatedFailedCount + batchFailed
        val totalBytes = pending.accumulatedReclaimedBytes + batchBytes

        if (pending.remainingBatches.isNotEmpty()) {
            val nextBatch = pending.remainingBatches.first()
            val nextIntentSender = when (pending.action) {
                MediaStoreConsentAction.MOVE_TO_TRASH ->
                    MediaStoreTrashHelper.createTrashRequestIntentSender(appContext, nextBatch, putInTrash = true)
                MediaStoreConsentAction.RESTORE_FROM_TRASH ->
                    MediaStoreTrashHelper.createTrashRequestIntentSender(appContext, nextBatch, putInTrash = false)
                MediaStoreConsentAction.PERMANENT_DELETE ->
                    MediaStoreTrashHelper.createDeleteRequestIntentSender(appContext, nextBatch)
            }
            if (nextIntentSender != null) {
                return@withContext CleanupExecutionOutcome(
                    succeededCount = totalSucceeded,
                    failedCount = totalFailed,
                    skippedStaleCount = pending.accumulatedSkippedStaleCount,
                    reclaimedBytes = totalBytes,
                    mode = if (pending.action == MediaStoreConsentAction.PERMANENT_DELETE) {
                        CleanupMode.PERMANENT_DELETE
                    } else {
                        CleanupMode.MOVE_TO_TRASH
                    },
                    durationMs = (nowMsProvider() - pending.startedAtEpochMs).coerceAtLeast(1L),
                    pendingMediaStoreConsent = pending.copy(
                        intentSender = nextIntentSender,
                        currentBatchUris = nextBatch,
                        remainingBatches = pending.remainingBatches.drop(1),
                        accumulatedSucceededCount = totalSucceeded,
                        accumulatedFailedCount = totalFailed,
                        accumulatedReclaimedBytes = totalBytes,
                    ),
                )
            }
        }

        val durationMs = (nowMsProvider() - pending.startedAtEpochMs).coerceAtLeast(1L)
        val resultMode = if (pending.action == MediaStoreConsentAction.PERMANENT_DELETE) {
            CleanupMode.PERMANENT_DELETE
        } else {
            CleanupMode.MOVE_TO_TRASH
        }
        if (totalSucceeded > 0 && pending.action != MediaStoreConsentAction.RESTORE_FROM_TRASH) {
            recordCleanupHistoryAndNotify(
                categoryLabel = pending.categoryLabel,
                itemsCount = totalSucceeded,
                reclaimedBytes = totalBytes,
                trashMode = resultMode.historyModeKey,
                durationMs = durationMs,
            )
        }
        return@withContext CleanupExecutionOutcome(
            succeededCount = totalSucceeded,
            failedCount = totalFailed,
            skippedStaleCount = pending.accumulatedSkippedStaleCount,
            reclaimedBytes = totalBytes,
            mode = resultMode,
            durationMs = durationMs,
        )
    }

    private sealed interface PrivateTrashMoveResult {
        data class Success(val reclaimedBytes: Long) : PrivateTrashMoveResult
        data class InsufficientSpace(val message: String) : PrivateTrashMoveResult
        data object Failed : PrivateTrashMoveResult
    }

    private suspend fun moveItemToPrivateTrashTwoPhase(
        item: ScanFindingItem,
        volumeRoots: List<File>,
        retentionDays: Int,
    ): PrivateTrashMoveResult {
        val sourceFile = File(item.canonicalPath)
        if (!sourceFile.exists()) return PrivateTrashMoveResult.Failed

        val resolvedRoot = TrashManifestJournalManager.resolveVolumeRootForPath(
            rawPath = item.canonicalPath,
            availableVolumeRoots = volumeRoots,
        ) ?: return PrivateTrashMoveResult.Failed

        val trashDir = TrashManifestJournalManager.ensureTrashDirectoryReady(resolvedRoot)
            ?: return PrivateTrashMoveResult.Failed

        val requiredSafetyBytes = (item.logicalBytes * 1.1).toLong()
        val availableBytes = usableSpaceProvider(trashDir)
        if (availableBytes <= requiredSafetyBytes) {
            val neededFormatted = LocaleFormatters.formatFileSizeDisplay(appContext, requiredSafetyBytes)
            val freeFormatted = LocaleFormatters.formatFileSizeDisplay(appContext, availableBytes)
            return PrivateTrashMoveResult.InsufficientSpace(
                message = "Sisa ruang tidak mencukupi untuk memindahkan \"${item.name}\" ke Trash " +
                    "(tersedia $freeFormatted, butuh lebih dari $neededFormatted).",
            )
        }

        val uuidName = UUID.randomUUID().toString()
        val destFile = File(trashDir, uuidName)
        val nowMs = nowMsProvider()
        val expiresAt = TrashRetentionPolicy.computeExpiresAtEpochMs(nowMs, retentionDays)
        val mime = MediaStoreTrashHelper.resolveMimeType(item.name, item.isDirectory)

        // Phase 1: Simpan entri dengan status PENDING_TRASH di Room 3
        val pendingEntity = VoidTrashEntity(
            uuidName = uuidName,
            originalPath = item.canonicalPath,
            trashPath = WhitelistMatcher.toCanonicalPath(destFile),
            fileSize = item.logicalBytes,
            diskBlocksBytes = item.diskBytes,
            mimeType = mime,
            tierType = TrashTierType.PRIVATE_TRASH,
            state = TrashItemState.PENDING_TRASH,
            trashedAtEpochMs = nowMs,
            expiresAtEpochMs = expiresAt,
        )
        val insertedId = voidTrashDao.upsert(pendingEntity)
        if (insertedId <= 0L) {
            return PrivateTrashMoveResult.Failed
        }

        // Phase 2: Pindahkan fisik via FileSafeguards
        val movedOk = FileSafeguards.safeMoveFileOrDirectory(sourceFile, destFile)
        if (!movedOk) {
            val _ = voidTrashDao.deleteById(insertedId)
            return PrivateTrashMoveResult.Failed
        }

        // Phase 3: Commit state -> TRASHED
        val updatedRows = voidTrashDao.updateState(insertedId, TrashItemState.TRASHED)
        if (updatedRows <= 0) {
            if (destFile.exists()) {
                val rolledBack = FileSafeguards.safeMoveFileOrDirectory(destFile, sourceFile)
                if (!rolledBack) {
                    Log.w(TAG, "Rollback fisik gagal untuk $uuidName")
                }
            }
            val _ = voidTrashDao.deleteById(insertedId)
            return PrivateTrashMoveResult.Failed
        }
        return PrivateTrashMoveResult.Success(item.diskBytes)
    }

    suspend fun restoreTrashItems(
        items: List<VoidTrashEntity>,
    ): TrashActionOutcome = withContext(Dispatchers.IO) {
        if (items.isEmpty()) {
            return@withContext TrashActionOutcome(succeededCount = 0, failedCount = 0, affectedBytes = 0L)
        }

        var succeeded = 0
        var failed = 0
        var restoredBytes = 0L
        val restoredPaths = mutableListOf<String>()
        val mediaStoreUriMap = LinkedHashMap<Uri, VoidTrashEntity>()
        val roots = volumeRootsProvider()

        for (entity in items) {
            if (!TrashManifestJournalManager.isValidEntityForRoots(entity, roots)) {
                failed++
                continue
            }
            if (entity.tierType == TrashTierType.MEDIASTORE) {
                val parsedUri = runCatching { Uri.parse(entity.trashPath) }.getOrNull()
                if (parsedUri != null) {
                    mediaStoreUriMap[parsedUri] = entity
                } else {
                    failed++
                }
                continue
            }

            val trashedFile = File(entity.trashPath)
            if (!trashedFile.exists()) {
                val _ = voidTrashDao.deleteById(entity.id)
                failed++
                continue
            }

            val targetFile = resolveAvailableRestoreTarget(File(entity.originalPath))
            val parent = targetFile.parentFile
            if (parent != null && !FileSafeguards.safeMkdirs(parent)) {
                failed++
                continue
            }

            val movedBack = FileSafeguards.safeMoveFileOrDirectory(trashedFile, targetFile)
            if (movedBack) {
                val _ = voidTrashDao.deleteById(entity.id)
                succeeded++
                restoredBytes += entity.diskBlocksBytes
                restoredPaths += WhitelistMatcher.toCanonicalPath(targetFile)
            } else {
                failed++
            }
        }

        if (succeeded > 0 || failed > 0) {
            syncManifestsAcrossVolumes(roots)
        }
        if (restoredPaths.isNotEmpty()) {
            mediaScannerNotifier(restoredPaths)
        }

        if (mediaStoreUriMap.isNotEmpty()) {
            val batches = MediaStoreUriBatcher.chunkUris(mediaStoreUriMap.keys.toList())
            val firstBatch = batches.firstOrNull().orEmpty()
            val intentSender = MediaStoreTrashHelper.createTrashRequestIntentSender(
                context = appContext,
                uris = firstBatch,
                putInTrash = false,
            )
            if (intentSender != null) {
                return@withContext TrashActionOutcome(
                    succeededCount = succeeded,
                    failedCount = failed,
                    affectedBytes = restoredBytes,
                    pendingMediaStoreConsent = PendingMediaStoreBatchConsent(
                        intentSender = intentSender,
                        action = MediaStoreConsentAction.RESTORE_FROM_TRASH,
                        currentBatchUris = firstBatch,
                        remainingBatches = batches.drop(1),
                        findingsByUri = emptyMap(),
                        entitiesByUri = mediaStoreUriMap,
                        retentionDays = TrashRetentionPolicy.DEFAULT_RETENTION_DAYS,
                        categoryLabel = "RESTORE",
                        startedAtEpochMs = nowMsProvider(),
                        accumulatedSucceededCount = succeeded,
                        accumulatedFailedCount = failed,
                        accumulatedSkippedStaleCount = 0,
                        accumulatedReclaimedBytes = restoredBytes,
                    ),
                )
            } else {
                failed += mediaStoreUriMap.size
            }
        }

        TrashActionOutcome(
            succeededCount = succeeded,
            failedCount = failed,
            affectedBytes = restoredBytes,
        )
    }

    private fun resolveAvailableRestoreTarget(desiredFile: File): File {
        if (!desiredFile.exists()) return desiredFile
        val parent = desiredFile.parentFile ?: return desiredFile
        val name = desiredFile.name
        val dotIdx = name.lastIndexOf('.')
        val (base, ext) = if (dotIdx > 0) {
            name.substring(0, dotIdx) to name.substring(dotIdx)
        } else {
            name to ""
        }
        var attempt = 1
        while (attempt <= 50) {
            val candidate = File(parent, "${base}_pulih_${attempt}$ext")
            if (!candidate.exists()) return candidate
            attempt++
        }
        return File(parent, "${base}_${UUID.randomUUID().toString().take(6)}$ext")
    }

    suspend fun permanentlyDeleteTrashItems(
        items: List<VoidTrashEntity>,
    ): TrashActionOutcome = withContext(Dispatchers.IO) {
        if (items.isEmpty()) {
            return@withContext TrashActionOutcome(succeededCount = 0, failedCount = 0, affectedBytes = 0L)
        }

        var succeeded = 0
        var failed = 0
        var deletedBytes = 0L
        val deletedPaths = mutableListOf<String>()
        val pendingConsentMap = LinkedHashMap<Uri, VoidTrashEntity>()
        val roots = volumeRootsProvider()

        for (entity in items) {
            if (!TrashManifestJournalManager.isValidEntityForRoots(entity, roots)) {
                failed++
                continue
            }
            if (entity.tierType == TrashTierType.MEDIASTORE) {
                val uri = runCatching { Uri.parse(entity.trashPath) }.getOrNull()
                if (uri != null) {
                    val directOk = MediaStoreTrashHelper.deleteMediaStoreUriDirectly(appContext, uri)
                    if (directOk) {
                        val _ = voidTrashDao.deleteById(entity.id)
                        succeeded++
                        deletedBytes += entity.diskBlocksBytes
                        deletedPaths += entity.originalPath
                    } else if (sdkIntProvider() >= Build.VERSION_CODES.R) {
                        pendingConsentMap[uri] = entity
                    } else {
                        failed++
                    }
                } else {
                    val _ = voidTrashDao.deleteById(entity.id)
                    failed++
                }
                continue
            }

            val trashFile = File(entity.trashPath)
            val physicalRemoved = if (!trashFile.exists()) {
                true
            } else {
                FileSafeguards.safeDeleteRecursively(trashFile)
            }
            if (physicalRemoved) {
                val _ = voidTrashDao.deleteById(entity.id)
                succeeded++
                deletedBytes += entity.diskBlocksBytes
                deletedPaths += entity.originalPath
            } else {
                failed++
            }
        }

        if (succeeded > 0) {
            syncManifestsAcrossVolumes(roots)
            mediaScannerNotifier(deletedPaths)
        }

        if (pendingConsentMap.isNotEmpty()) {
            val batches = MediaStoreUriBatcher.chunkUris(pendingConsentMap.keys.toList())
            val firstBatch = batches.firstOrNull().orEmpty()
            val intentSender = MediaStoreTrashHelper.createDeleteRequestIntentSender(appContext, firstBatch)
            if (intentSender != null) {
                return@withContext TrashActionOutcome(
                    succeededCount = succeeded,
                    failedCount = failed,
                    affectedBytes = deletedBytes,
                    pendingMediaStoreConsent = PendingMediaStoreBatchConsent(
                        intentSender = intentSender,
                        action = MediaStoreConsentAction.PERMANENT_DELETE,
                        currentBatchUris = firstBatch,
                        remainingBatches = batches.drop(1),
                        findingsByUri = emptyMap(),
                        entitiesByUri = pendingConsentMap,
                        retentionDays = TrashRetentionPolicy.DEFAULT_RETENTION_DAYS,
                        categoryLabel = "TRASH_PURGE",
                        startedAtEpochMs = nowMsProvider(),
                        accumulatedSucceededCount = succeeded,
                        accumulatedFailedCount = failed,
                        accumulatedSkippedStaleCount = 0,
                        accumulatedReclaimedBytes = deletedBytes,
                    ),
                )
            } else {
                failed += pendingConsentMap.size
            }
        }

        TrashActionOutcome(
            succeededCount = succeeded,
            failedCount = failed,
            affectedBytes = deletedBytes,
        )
    }

    /**
     * Membersihkan catatan yatim di Room 3 & .trash_manifest.json apabila file fisik
     * telah dihapus oleh pengguna dari luar aplikasi (serta membersihkan sisa PENDING_TRASH).
     */
    suspend fun cleanupOrphanedEntries(): Int = withContext(Dispatchers.IO) {
        val allEntries = voidTrashDao.getAllSnapshot()
        if (allEntries.isEmpty()) return@withContext 0

        var removedCount = 0
        val pendingEntries = allEntries.filter { it.state == TrashItemState.PENDING_TRASH }
        for (pending in pendingEntries) {
            val trashFile = File(pending.trashPath)
            if (!trashFile.exists()) {
                val _ = voidTrashDao.deleteById(pending.id)
                removedCount++
            } else if (!File(pending.originalPath).exists()) {
                // Pemindahan fisik ternyata sudah selesai namun commit terakhir terputus
                val _ = voidTrashDao.updateState(pending.id, TrashItemState.TRASHED)
            }
        }

        val activeTrashEntries = voidTrashDao.getAllSnapshot().filter {
            it.state == TrashItemState.TRASHED || it.state == TrashItemState.PURGE_REQUIRES_CONSENT
        }
        val mediaUrisToCheck = mutableListOf<Pair<VoidTrashEntity, Uri>>()

        for (entry in activeTrashEntries) {
            when (entry.tierType) {
                TrashTierType.PRIVATE_TRASH -> {
                    if (entry.state == TrashItemState.TRASHED && !File(entry.trashPath).exists()) {
                        val _ = voidTrashDao.deleteById(entry.id)
                        removedCount++
                    }
                }

                TrashTierType.MEDIASTORE -> {
                    val uri = runCatching { Uri.parse(entry.trashPath) }.getOrNull()
                    if (uri == null || !TrashManifestJournalManager.isValidMediaStoreContentUri(entry.trashPath)) {
                        val _ = voidTrashDao.deleteById(entityId(entry))
                        removedCount++
                    } else {
                        mediaUrisToCheck += entry to uri
                    }
                }
            }
        }

        if (mediaUrisToCheck.isNotEmpty() && sdkIntProvider() >= Build.VERSION_CODES.R) {
            val statuses = mediaStoreStatusProvider(mediaUrisToCheck.map { it.second })
            for ((entry, uri) in mediaUrisToCheck) {
                // Hapus entri hanya bila benar-benar MISSING atau sudah ACTIVE_NOT_TRASHED;
                // pertahankan saat UNAVAILABLE (storage sibuk / gagal kueri sementara).
                val status = statuses[uri]
                if (status == MediaStoreTrashHelper.MediaStoreUriStatus.MISSING ||
                    status == MediaStoreTrashHelper.MediaStoreUriStatus.ACTIVE_NOT_TRASHED
                ) {
                    val _ = voidTrashDao.deleteById(entry.id)
                    removedCount++
                }
            }
        }

        if (removedCount > 0) {
            syncManifestsAcrossVolumes(volumeRootsProvider())
        }
        removedCount
    }

    private fun entityId(entry: VoidTrashEntity): Long = entry.id

    private fun normalizeTrashPathKey(rawTrashPath: String): String {
        val trimmed = rawTrashPath.trim()
        return if (trimmed.startsWith("content://", ignoreCase = true)) {
            trimmed
        } else {
            WhitelistMatcher.normalizePath(trimmed)
        }
    }

    suspend fun inspectDisasterRecoveryCandidate(): DisasterRecoveryCandidate? = withContext(Dispatchers.IO) {
        val nowMs = nowMsProvider()
        val roots = volumeRootsProvider()
        val existingEntries = voidTrashDao.getAllSnapshot()
        val existingUuids = existingEntries.map { it.uuidName }.toSet()
        val existingTrashPaths = existingEntries.map { normalizeTrashPathKey(it.trashPath) }.toSet()

        val discovered = TrashManifestJournalManager.discoverRecoverableEntries(
            volumeRoots = roots,
            nowEpochMs = nowMs,
        ).filter { entry ->
            entry.uuidName !in existingUuids && normalizeTrashPathKey(entry.trashPath) !in existingTrashPaths
        }
        if (discovered.isEmpty()) return@withContext null

        val recoverable = filterAccessibleRecoverableEntries(discovered)
        if (recoverable.isEmpty()) return@withContext null

        val totalBytes = recoverable.sumOf { entry ->
            if (entry.diskBlocksBytes > 0L) {
                entry.diskBlocksBytes
            } else if (entry.tierType == TrashTierType.PRIVATE_TRASH) {
                DiskBlockStat.measureFile(File(entry.trashPath)).allocatedBlockBytes
            } else {
                entry.fileSize
            }
        }
        DisasterRecoveryCandidate(
            entries = recoverable,
            totalDiskBytes = totalBytes,
        )
    }

    private fun filterAccessibleRecoverableEntries(
        entries: List<TrashManifestEntry>,
    ): List<TrashManifestEntry> {
        val mediaUris = entries
            .filter { it.tierType == TrashTierType.MEDIASTORE }
            .mapNotNull { entry -> runCatching { Uri.parse(entry.trashPath) }.getOrNull() }
            .distinct()

        val mediaStatuses = if (mediaUris.isNotEmpty() && sdkIntProvider() >= Build.VERSION_CODES.R) {
            mediaStoreStatusProvider(mediaUris)
        } else {
            emptyMap()
        }

        return entries.filter { entry ->
            when (entry.tierType) {
                TrashTierType.PRIVATE_TRASH -> true
                TrashTierType.MEDIASTORE -> {
                    val uri = runCatching { Uri.parse(entry.trashPath) }.getOrNull() ?: return@filter false
                    mediaStatuses[uri] == MediaStoreTrashHelper.MediaStoreUriStatus.TRASHED
                }
                else -> false
            }
        }
    }

    suspend fun recoverFromManifest(): Int = withContext(Dispatchers.IO) {
        val candidate = inspectDisasterRecoveryCandidate() ?: return@withContext 0
        val roots = volumeRootsProvider()
        var importedCount = 0
        for (entry in candidate.entries) {
            val entity = entry.toEntity()
            if (!TrashManifestJournalManager.isValidEntityForRoots(entity, roots)) continue
            val id = voidTrashDao.upsert(entity)
            if (id > 0L) {
                importedCount++
            }
        }
        if (importedCount > 0) {
            syncManifestsAcrossVolumes(roots)
        }
        importedCount
    }

    private enum class SinglePurgeResult {
        DELETED,
        CONSENT_REQUIRED,
        ORPHAN_REMOVED,
        SKIPPED_TRANSIENT,
    }

    suspend fun purgeExpiredItems(): Int = withContext(Dispatchers.IO) {
        val nowMs = nowMsProvider()
        val expired = voidTrashDao.getExpiredTrashed(nowMs)
        if (expired.isEmpty()) return@withContext 0

        var purgedCount = 0
        var consentRequiredCount = 0
        var reclaimedBytes = 0L
        val scannedPaths = mutableListOf<String>()

        for (entity in expired) {
            when (purgeSingleExpiredEntity(entity)) {
                SinglePurgeResult.DELETED -> {
                    val _ = voidTrashDao.deleteById(entity.id)
                    purgedCount++
                    reclaimedBytes += entity.diskBlocksBytes
                    scannedPaths += entity.originalPath
                }

                SinglePurgeResult.CONSENT_REQUIRED -> {
                    val _ = voidTrashDao.updateState(entity.id, TrashItemState.PURGE_REQUIRES_CONSENT)
                    consentRequiredCount++
                    Log.w(TAG, "Auto-purge MediaStore butuh persetujuan pengguna untuk ${entity.uuidName}")
                }

                SinglePurgeResult.ORPHAN_REMOVED -> {
                    val _ = voidTrashDao.deleteById(entity.id)
                    consentRequiredCount++
                }

                SinglePurgeResult.SKIPPED_TRANSIENT -> Unit
            }
        }

        if (purgedCount > 0 || consentRequiredCount > 0) {
            syncManifestsAcrossVolumes(volumeRootsProvider())
        }
        if (purgedCount > 0) {
            mediaScannerNotifier(scannedPaths)
            val _ = cleanupHistoryDao.insert(
                CleanupHistoryEntity(
                    sessionTimestampMs = nowMs,
                    category = "AUTO_PURGE",
                    itemsDeletedCount = purgedCount,
                    reclaimedBytes = reclaimedBytes,
                    trashMode = "AUTO_PURGE",
                    durationMs = (nowMsProvider() - nowMs).coerceAtLeast(1L),
                ),
            )
        }
        purgedCount
    }

    private fun purgeSingleExpiredEntity(entity: VoidTrashEntity): SinglePurgeResult {
        return when (entity.tierType) {
            TrashTierType.PRIVATE_TRASH -> {
                val file = File(entity.trashPath)
                if (!file.exists()) {
                    SinglePurgeResult.DELETED
                } else if (FileSafeguards.safeDeleteRecursively(file)) {
                    SinglePurgeResult.DELETED
                } else {
                    SinglePurgeResult.SKIPPED_TRANSIENT
                }
            }

            TrashTierType.MEDIASTORE -> purgeExpiredMediaStoreEntity(entity)

            else -> SinglePurgeResult.DELETED
        }
    }

    private fun purgeExpiredMediaStoreEntity(entity: VoidTrashEntity): SinglePurgeResult {
        if (!TrashManifestJournalManager.isValidMediaStoreContentUri(entity.trashPath)) {
            return SinglePurgeResult.ORPHAN_REMOVED
        }
        val uri = runCatching { Uri.parse(entity.trashPath) }.getOrNull()
            ?: return SinglePurgeResult.ORPHAN_REMOVED
        return when (mediaStoreDirectDeleter(uri)) {
            MediaStoreTrashHelper.DirectDeleteResult.DELETED -> SinglePurgeResult.DELETED
            MediaStoreTrashHelper.DirectDeleteResult.CONSENT_REQUIRED -> SinglePurgeResult.CONSENT_REQUIRED
            MediaStoreTrashHelper.DirectDeleteResult.FAILED -> {
                val status = if (sdkIntProvider() >= Build.VERSION_CODES.R) {
                    mediaStoreStatusProvider(listOf(uri))[uri]
                } else {
                    null
                }
                if (status == MediaStoreTrashHelper.MediaStoreUriStatus.MISSING ||
                    status == MediaStoreTrashHelper.MediaStoreUriStatus.ACTIVE_NOT_TRASHED
                ) {
                    SinglePurgeResult.ORPHAN_REMOVED
                } else {
                    SinglePurgeResult.SKIPPED_TRANSIENT
                }
            }
        }
    }

    suspend fun syncManifestsAcrossVolumes(
        roots: List<File> = volumeRootsProvider(),
    ) = withContext(Dispatchers.IO) {
        val allTrashed = voidTrashDao.getTrashedSnapshot()
        val groupedByRoot = LinkedHashMap<String, Pair<File, MutableList<VoidTrashEntity>>>()

        for (root in roots) {
            val canonicalRoot = WhitelistMatcher.toCanonicalPath(root)
            groupedByRoot[canonicalRoot] = root to mutableListOf()
        }

        for (entity in allTrashed) {
            val targetRoot = TrashManifestJournalManager.resolveVolumeRootForPath(
                rawPath = entity.originalPath,
                availableVolumeRoots = roots,
            ) ?: continue
            val key = WhitelistMatcher.toCanonicalPath(targetRoot)
            val bucket = groupedByRoot.getOrPut(key) { targetRoot to mutableListOf() }
            bucket.second += entity
        }

        val nowMs = nowMsProvider()
        for ((_, pair) in groupedByRoot) {
            val (rootDir, items) = pair
            val trashDir = TrashManifestJournalManager.getTrashDirectoryForVolume(rootDir)
            if (items.isNotEmpty() || trashDir.exists()) {
                val _ = TrashManifestJournalManager.writeManifestAtomically(
                    trashDir = trashDir,
                    entities = items,
                    generatedAtEpochMs = nowMs,
                )
            }
        }
    }

    private suspend fun recordCleanupHistoryAndNotify(
        categoryLabel: String,
        itemsCount: Int,
        reclaimedBytes: Long,
        trashMode: String,
        durationMs: Long,
    ) {
        val nowMs = nowMsProvider()
        val _ = cleanupHistoryDao.insert(
            CleanupHistoryEntity(
                sessionTimestampMs = nowMs,
                category = categoryLabel.uppercase(Locale.ROOT),
                itemsDeletedCount = itemsCount,
                reclaimedBytes = reclaimedBytes,
                trashMode = trashMode.uppercase(Locale.ROOT),
                durationMs = durationMs.coerceAtLeast(1L),
            ),
        )
        postCleanupNotificationSafely(itemsCount, reclaimedBytes, trashMode)
    }

    private fun postCleanupNotificationSafely(
        itemsCount: Int,
        reclaimedBytes: Long,
        trashMode: String,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                manager.getNotificationChannel(CLEANUP_CHANNEL_ID) == null
            ) {
                val channel = NotificationChannel(
                    CLEANUP_CHANNEL_ID,
                    appContext.getString(R.string.trash_notif_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = appContext.getString(R.string.trash_notif_channel_desc)
                }
                manager.createNotificationChannel(channel)
            }

            val sizeText = LocaleFormatters.formatFileSizeDisplay(appContext, reclaimedBytes)
            val bodyRes = if (trashMode == CleanupMode.PERMANENT_DELETE.historyModeKey) {
                R.string.trash_notif_body_permanent
            } else {
                R.string.trash_notif_body_trashed
            }
            val notification = NotificationCompat.Builder(appContext, CLEANUP_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(appContext.getString(R.string.trash_notif_title))
                .setContentText(appContext.getString(bodyRes, itemsCount, sizeText))
                .setAutoCancel(true)
                .setSilent(true)
                .build()

            manager.notify(CLEANUP_NOTIFICATION_ID, notification)
        } catch (_: Exception) {
            // Abaikan jika sistem menolak pembuatan channel atau pengiriman notifikasi
        }
    }

    companion object {
        private const val TAG: String = "HybridTrashEngine"
        private const val CLEANUP_CHANNEL_ID: String = "massvoid_cleanup_summary"
        private const val CLEANUP_NOTIFICATION_ID: Int = 3006

        fun defaultVolumeRoots(context: Context): List<File> {
            val detected = runCatching {
                StorageVolumeDetector.detectVolumes(context).mapNotNull { it.rootDirectory }
            }.getOrDefault(emptyList())
            if (detected.isNotEmpty()) return detected
            @Suppress("DEPRECATION")
            return listOf(Environment.getExternalStorageDirectory())
        }
    }
}
