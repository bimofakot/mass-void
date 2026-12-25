package com.massbim.massvoid.domain.squeezer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import com.massbim.massvoid.core.util.DiskBlockMeasurement
import com.massbim.massvoid.core.util.DiskBlockStat
import com.massbim.massvoid.core.util.FileSafeguards
import com.massbim.massvoid.data.local.dao.CleanupHistoryDao
import com.massbim.massvoid.data.local.dao.VoidTrashDao
import com.massbim.massvoid.data.local.entity.CleanupHistoryEntity
import com.massbim.massvoid.data.local.entity.VoidTrashEntity
import com.massbim.massvoid.data.preferences.MassVoidPreferencesRepository
import com.massbim.massvoid.domain.PathSecurityGuards
import com.massbim.massvoid.domain.WhitelistMatcher
import com.massbim.massvoid.domain.scanner.MediaTypeClassifier
import com.massbim.massvoid.domain.scanner.NonRecursiveFileWalker
import com.massbim.massvoid.domain.scanner.ThermalLevel
import com.massbim.massvoid.domain.scanner.ThrottlePolicySnapshot
import com.massbim.massvoid.domain.trash.MediaStoreTrashHelper
import com.massbim.massvoid.domain.trash.TrashItemState
import com.massbim.massvoid.domain.trash.TrashManifestJournalManager
import com.massbim.massvoid.domain.trash.TrashRetentionPolicy
import com.massbim.massvoid.domain.trash.TrashTierType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Mesin Media Squeezer (v0.7.0):
 * - Memindai foto yang layak dikompresi (>= 150 KB, menghormati Whitelist).
 * - Mengunci Motion Photo agar video tersemat tidak hilang.
 * - Menjaga EXIF & Ultra HDR Gainmap (API 34+).
 * - Opsi aman mencadangkan foto asli ke Hybrid Safe Trash (.massvoid_trash/) sebelum menimpa.
 */
class MediaSqueezerEngine(
    private val appContext: Context,
    private val voidTrashDao: VoidTrashDao,
    private val cleanupHistoryDao: CleanupHistoryDao,
    private val preferencesRepository: MassVoidPreferencesRepository,
    private val volumeRootsProvider: () -> List<File> = {
        com.massbim.massvoid.domain.scanner.StorageVolumeDetector
            .detectVolumes(appContext)
            .mapNotNull { it.rootDirectory }
    },
    private val mediaScannerNotifier: (List<String>) -> Unit = { paths ->
        MediaStoreTrashHelper.scanMediaPaths(appContext, paths)
    },
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() },
    private val sdkIntProvider: () -> Int = { Build.VERSION.SDK_INT },
    private val directWriteChecker: (File) -> Boolean = ::defaultCanWriteDirectly,
) {

    companion object {
        const val MIN_CANDIDATE_BYTES: Long = 150_000L
        internal const val SQUEEZER_TEMP_DIR_NAME: String = "squeezer_tmp"
        private const val STREAM_BUFFER_SIZE: Int = 64 * 1024
        private val COMPRESSIBLE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")

        internal fun defaultCanWriteDirectly(sourceFile: File): Boolean {
            if (FileSafeguards.isSymbolicLink(sourceFile)) return false
            if (!sourceFile.isFile || !sourceFile.canWrite()) return false
            val parent = sourceFile.parentFile ?: return false
            if (FileSafeguards.isSymbolicLink(parent)) return false
            return parent.isDirectory && parent.canWrite()
        }

        fun computeTargetDimensions(
            width: Int,
            height: Int,
            maxLongEdgePx: Int?,
        ): Pair<Int, Int> {
            if (width <= 0 || height <= 0) return width to height
            if (maxLongEdgePx == null || maxLongEdgePx <= 0) return width to height
            val longEdge = max(width, height)
            if (longEdge <= maxLongEdgePx) return width to height
            val scale = maxLongEdgePx.toFloat() / longEdge.toFloat()
            val targetW = (width * scale).roundToInt().coerceAtLeast(1)
            val targetH = (height * scale).roundToInt().coerceAtLeast(1)
            return targetW to targetH
        }

        fun computeDecodeSampleSize(
            origWidth: Int,
            origHeight: Int,
            targetWidth: Int,
            targetHeight: Int,
        ): Int {
            if (origWidth <= 0 || origHeight <= 0 || targetWidth <= 0 || targetHeight <= 0) return 1
            var inSampleSize = 1
            while ((origWidth / (inSampleSize * 2)) >= targetWidth &&
                (origHeight / (inSampleSize * 2)) >= targetHeight
            ) {
                inSampleSize *= 2
            }
            return inSampleSize
        }

        internal fun resolveExactVolumeRootForPath(
            rawPath: String,
            availableVolumeRoots: List<File>,
        ): File? {
            val normalizedTarget = WhitelistMatcher.normalizePath(rawPath)
            if (normalizedTarget.isEmpty()) return null
            val normalizedRoots = availableVolumeRoots
                .distinctBy { WhitelistMatcher.toCanonicalPath(it) }
                .sortedByDescending { WhitelistMatcher.toCanonicalPath(it).length }

            for (root in normalizedRoots) {
                val rootCanonical = WhitelistMatcher.toCanonicalPath(root)
                if (rootCanonical.isEmpty()) continue
                if (PathSecurityGuards.isWithinRoot(normalizedTarget, rootCanonical)) {
                    return root
                }
            }
            return null
        }

        internal fun isHiddenDotEntry(
            fileName: String,
            canonicalPath: String,
            rootCanonical: String,
        ): Boolean {
            if (fileName.startsWith(".")) return true
            val unifiedFile = canonicalPath.replace('\\', '/')
            val unifiedRoot = rootCanonical.replace('\\', '/').trimEnd('/')
            val relative = if (unifiedRoot.isNotEmpty() && unifiedFile.startsWith("$unifiedRoot/")) {
                unifiedFile.removePrefix("$unifiedRoot/")
            } else {
                unifiedFile.trimStart('/')
            }
            return relative.split('/').any { segment -> segment.startsWith(".") }
        }
    }

    suspend fun scanCandidates(
        rootDirectory: File,
        volumeLabel: String,
        whitelistedPaths: Set<String>,
        throttlePolicyProvider: () -> ThrottlePolicySnapshot = {
            ThrottlePolicySnapshot(ThermalLevel.NORMAL, isPowerSaveMode = false, recommendedBatchDelayMs = 0L)
        },
    ): MediaSqueezerUiSession = withContext(Dispatchers.IO) {
        cleanupOrphanTempDirectory(File(appContext.cacheDir, SQUEEZER_TEMP_DIR_NAME))
        val candidates = ArrayList<MediaSqueezeCandidate>()
        val sdkInt = sdkIntProvider()
        val rootCanonical = WhitelistMatcher.toCanonicalPath(rootDirectory)

        NonRecursiveFileWalker.traverseVolume(
            rootDirectory = rootDirectory,
            whitelistedPaths = whitelistedPaths,
            throttlePolicyProvider = throttlePolicyProvider,
            nowMsProvider = nowMsProvider,
            visitor = object : NonRecursiveFileWalker.WalkVisitor {
                override suspend fun onFileVisited(
                    file: File,
                    canonicalPath: String,
                    parentDirCanonical: String,
                    measured: DiskBlockMeasurement,
                ) {
                    if (measured.logicalBytes < MIN_CANDIDATE_BYTES) return
                    val extLower = MediaTypeClassifier.extractExtensionLower(file.name)
                    if (extLower !in COMPRESSIBLE_EXTENSIONS) return
                    if (isHiddenDotEntry(file.name, canonicalPath, rootCanonical)) return
                    val lowerPath = canonicalPath.lowercase(Locale.ROOT).replace('\\', '/')
                    if (lowerPath.contains("/.thumbnails/") || lowerPath.contains("/.trash")) return

                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(canonicalPath, bounds)
                    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return

                    val isMotion = PhotoMetadataProtector.detectMotionPhoto(file)
                    val hasGainmapXmp = PhotoMetadataProtector.detectUltraHdrGainmapXmp(file)
                    val protection = PhotoMetadataProtector.classifyProtectionStatus(
                        isMotionPhoto = isMotion,
                        hasUltraHdrGainmap = hasGainmapXmp,
                        sdkInt = sdkInt,
                    )
                    val exifSummary = PhotoMetadataProtector.readExifSummary(file)

                    candidates.add(
                        MediaSqueezeCandidate(
                            id = canonicalPath,
                            name = file.name,
                            canonicalPath = canonicalPath,
                            parentFolderPath = parentDirCanonical,
                            diskBytes = effectiveDiskBytes(measured),
                            logicalBytes = measured.logicalBytes,
                            lastModifiedEpochMs = file.lastModified(),
                            extensionLower = extLower,
                            width = bounds.outWidth,
                            height = bounds.outHeight,
                            isMotionPhoto = isMotion,
                            hasUltraHdrGainmap = hasGainmapXmp,
                            protectionStatus = protection,
                            exifSummary = exifSummary,
                        ),
                    )
                }
            },
        )

        val sorted = candidates.sortedByDescending { it.diskBytes }
        MediaSqueezerUiSession(
            volumeLabel = volumeLabel,
            candidates = sorted,
            selectedIds = emptySet(),
        )
    }

    suspend fun compressCandidates(
        candidates: List<MediaSqueezeCandidate>,
        preset: CompressionPreset,
        protectMotionAndHdr: Boolean,
        backupOriginalToTrash: Boolean,
        onProgress: suspend (SqueezerExecutionProgress) -> Unit = {},
    ): SqueezerExecutionSummary = withContext(Dispatchers.IO) {
        val startedAtMs = nowMsProvider()
        val retentionDays = preferencesRepository.readTrashRetentionDays()
        val roots = volumeRootsProvider()
        val tempDir = File(appContext.cacheDir, SQUEEZER_TEMP_DIR_NAME)
        val _ = FileSafeguards.ensureDirectoryExists(tempDir)

        var compressedCount = 0
        var skippedOptimalCount = 0
        var skippedProtectedCount = 0
        var failedCount = 0
        var originalDiskTotal = 0L
        var finalDiskTotal = 0L
        var backedUpCount = 0
        val updatedPaths = mutableListOf<String>()

        candidates.forEachIndexed { index, candidate ->
            coroutineContext.ensureActive()
            onProgress(
                SqueezerExecutionProgress(
                    currentIndex = index + 1,
                    totalCount = candidates.size,
                    activeFileName = candidate.name,
                ),
            )

            if (candidate.isAlwaysLocked || (protectMotionAndHdr && candidate.hasUltraHdrGainmap)) {
                skippedProtectedCount++
                return@forEachIndexed
            }

            val sourceFile = File(candidate.canonicalPath)
            if (FileSafeguards.isSymbolicLink(sourceFile) || !sourceFile.isFile) {
                failedCount++
                return@forEachIndexed
            }

            val outcome = compressSinglePhoto(
                candidate = candidate,
                sourceFile = sourceFile,
                tempDir = tempDir,
                preset = preset,
                backupOriginalToTrash = backupOriginalToTrash,
                volumeRoots = roots,
                retentionDays = retentionDays,
            )

            when (outcome) {
                is SingleCompressResult.Compressed -> {
                    compressedCount++
                    originalDiskTotal += outcome.originalDiskBytes
                    finalDiskTotal += outcome.finalDiskBytes
                    if (outcome.backedUpToTrash) backedUpCount++
                    updatedPaths += WhitelistMatcher.toCanonicalPath(sourceFile)
                }
                is SingleCompressResult.SkippedAlreadyOptimal -> {
                    skippedOptimalCount++
                }
                is SingleCompressResult.Failed -> {
                    failedCount++
                }
            }
        }

        if (backedUpCount > 0) {
            syncTrashManifests(roots)
        }
        if (updatedPaths.isNotEmpty()) {
            mediaScannerNotifier(updatedPaths)
        }

        val savedBytes = (originalDiskTotal - finalDiskTotal).coerceAtLeast(0L)
        if (compressedCount > 0 && savedBytes > 0L) {
            val _ = cleanupHistoryDao.insert(
                CleanupHistoryEntity(
                    sessionTimestampMs = nowMsProvider(),
                    category = "MEDIA_SQUEEZER",
                    itemsDeletedCount = compressedCount,
                    reclaimedBytes = savedBytes,
                    trashMode = if (backupOriginalToTrash) "SQUEEZE_TRASH_BACKUP" else "SQUEEZE_REPLACE",
                    durationMs = (nowMsProvider() - startedAtMs).coerceAtLeast(1L),
                ),
            )
        }

        SqueezerExecutionSummary(
            compressedCount = compressedCount,
            skippedOptimalCount = skippedOptimalCount,
            skippedProtectedCount = skippedProtectedCount,
            failedCount = failedCount,
            originalDiskBytes = originalDiskTotal,
            finalDiskBytes = finalDiskTotal,
            backedUpToTrashCount = backedUpCount,
        )
    }

    private sealed interface SingleCompressResult {
        data class Compressed(
            val originalDiskBytes: Long,
            val finalDiskBytes: Long,
            val backedUpToTrash: Boolean,
        ) : SingleCompressResult
        data object SkippedAlreadyOptimal : SingleCompressResult
        data object Failed : SingleCompressResult
    }

    private suspend fun compressSinglePhoto(
        candidate: MediaSqueezeCandidate,
        sourceFile: File,
        tempDir: File,
        preset: CompressionPreset,
        backupOriginalToTrash: Boolean,
        volumeRoots: List<File>,
        retentionDays: Int,
    ): SingleCompressResult {
        val extLower = candidate.extensionLower.lowercase(Locale.ROOT)
        val compressFormat = resolveCompressFormat(extLower, sdkIntProvider())
            ?: return SingleCompressResult.Failed

        val originalMeasurement = DiskBlockStat.measureFile(sourceFile)
        val tempOutFile = File(tempDir, "sq_${UUID.randomUUID()}.$extLower")
        val tempBackupFile = File(tempDir, "bak_${UUID.randomUUID()}.$extLower")

        try {
            coroutineContext.ensureActive()
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(sourceFile.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return SingleCompressResult.Failed

            val (targetW, targetH) = computeTargetDimensions(
                width = bounds.outWidth,
                height = bounds.outHeight,
                maxLongEdgePx = preset.maxLongEdgePx,
            )
            val sampleSize = computeDecodeSampleSize(bounds.outWidth, bounds.outHeight, targetW, targetH)
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decodedBitmap = BitmapFactory.decodeFile(sourceFile.absolutePath, decodeOpts)
                ?: return SingleCompressResult.Failed

            val orientation = candidate.exifSummary.orientation
            val orientedBitmap = PhotoMetadataProtector.applyExifOrientation(
                bitmap = decodedBitmap,
                orientation = orientation,
                recycleSource = false,
            )

            val (orientedTargetW, orientedTargetH) = computeTargetDimensions(
                width = orientedBitmap.width,
                height = orientedBitmap.height,
                maxLongEdgePx = preset.maxLongEdgePx,
            )
            val needsResize = orientedBitmap.width > orientedTargetW || orientedBitmap.height > orientedTargetH
            val finalBitmap = if (needsResize) {
                Bitmap.createScaledBitmap(orientedBitmap, orientedTargetW, orientedTargetH, true)
            } else {
                orientedBitmap
            }

            // Preservasi Ultra HDR Gainmap bila didukung (API 34+) sebelum bitmap perantara di-recycle
            val _ = PhotoMetadataProtector.preserveGainmapIfSupported(
                sourceBitmap = decodedBitmap,
                targetBitmap = finalBitmap,
                orientation = orientation,
                sdkInt = sdkIntProvider(),
            )
            if (orientedBitmap !== finalBitmap && orientedBitmap !== decodedBitmap) {
                orientedBitmap.recycle()
            }
            if (decodedBitmap !== finalBitmap) {
                decodedBitmap.recycle()
            }

            val writeOk = runCatching {
                FileOutputStream(tempOutFile, false).use { out ->
                    val ok = finalBitmap.compress(compressFormat, preset.jpegQuality, out)
                    out.fd.sync()
                    ok
                }
            }.getOrDefault(false)

            finalBitmap.recycle()
            if (!writeOk || !tempOutFile.isFile || tempOutFile.length() <= 0L) {
                val _ = FileSafeguards.safeDelete(tempOutFile)
                return SingleCompressResult.Failed
            }

            // Salin EXIF ke berkas hasil kompresi (JPG/WEBP) sebelum mengecek penghematan ukuran
            if (extLower == "jpg" || extLower == "jpeg" || extLower == "webp") {
                val _ = PhotoMetadataProtector.copyExifMetadata(
                    sourcePath = sourceFile.absolutePath,
                    destinationPath = tempOutFile.absolutePath,
                    resetOrientationToNormal = true,
                )
            }

            val compressedLength = tempOutFile.length()
            // Lewati bila ukuran tidak berkurang minimal 5% agar kualitas atau PNG lossless tidak membengkak
            if (compressedLength >= (originalMeasurement.logicalBytes * 0.95).toLong()) {
                val _ = FileSafeguards.safeDelete(tempOutFile)
                return SingleCompressResult.SkippedAlreadyOptimal
            }

            coroutineContext.ensureActive()
            return if (backupOriginalToTrash) {
                replaceWithTrashBackup(
                    candidate = candidate,
                    sourceFile = sourceFile,
                    tempOutFile = tempOutFile,
                    originalMeasurement = originalMeasurement,
                    volumeRoots = volumeRoots,
                    retentionDays = retentionDays,
                )
            } else {
                replaceWithoutTrashBackup(
                    candidate = candidate,
                    sourceFile = sourceFile,
                    tempOutFile = tempOutFile,
                    tempBackupFile = tempBackupFile,
                    originalMeasurement = originalMeasurement,
                )
            }
        } catch (ce: CancellationException) {
            cleanupOnAbort(sourceFile, tempOutFile, tempBackupFile)
            throw ce
        } catch (_: Throwable) {
            cleanupOnAbort(sourceFile, tempOutFile, tempBackupFile)
            return SingleCompressResult.Failed
        }
    }

    private suspend fun replaceWithTrashBackup(
        candidate: MediaSqueezeCandidate,
        sourceFile: File,
        tempOutFile: File,
        originalMeasurement: DiskBlockMeasurement,
        volumeRoots: List<File>,
        retentionDays: Int,
    ): SingleCompressResult {
        val trashBackupResult = moveOriginalToPrivateTrash(
            candidate = candidate,
            sourceFile = sourceFile,
            originalMeasurement = originalMeasurement,
            volumeRoots = volumeRoots,
            retentionDays = retentionDays,
        )
        if (trashBackupResult == null) {
            val _ = FileSafeguards.safeDelete(tempOutFile)
            return SingleCompressResult.Failed
        }

        val placedOk = FileSafeguards.safeMoveFileOrDirectory(tempOutFile, sourceFile)
        if (!placedOk) {
            // Rollback: kembalikan file asli dari Trash jika gagal menempatkan file kompresi
            val _ = FileSafeguards.safeMoveFileOrDirectory(trashBackupResult.trashFile, sourceFile)
            val _ = voidTrashDao.deleteById(trashBackupResult.entityId)
            val _ = FileSafeguards.safeDelete(tempOutFile)
            return SingleCompressResult.Failed
        }

        val newDisk = effectiveDiskBytes(DiskBlockStat.measureFile(sourceFile))
        return SingleCompressResult.Compressed(
            originalDiskBytes = effectiveDiskBytes(originalMeasurement),
            finalDiskBytes = newDisk,
            backedUpToTrash = true,
        )
    }

    private fun replaceWithoutTrashBackup(
        candidate: MediaSqueezeCandidate,
        sourceFile: File,
        tempOutFile: File,
        tempBackupFile: File,
        originalMeasurement: DiskBlockMeasurement,
    ): SingleCompressResult {
        if (!directWriteChecker(sourceFile)) {
            val mediaStoreReplaced = overwriteViaMediaStore(candidate, tempOutFile)
            val _ = FileSafeguards.safeDelete(tempOutFile)
            if (!mediaStoreReplaced) {
                return SingleCompressResult.Failed
            }
            val newDisk = effectiveDiskBytes(DiskBlockStat.measureFile(sourceFile))
            return SingleCompressResult.Compressed(
                originalDiskBytes = effectiveDiskBytes(originalMeasurement),
                finalDiskBytes = newDisk,
                backedUpToTrash = false,
            )
        }

        val backedUpTmp = FileSafeguards.safeMoveFileOrDirectory(sourceFile, tempBackupFile)
        if (!backedUpTmp) {
            val _ = FileSafeguards.safeDelete(tempOutFile)
            return SingleCompressResult.Failed
        }
        val placedOk = FileSafeguards.safeMoveFileOrDirectory(tempOutFile, sourceFile)
        if (!placedOk) {
            val restored = FileSafeguards.safeMoveFileOrDirectory(tempBackupFile, sourceFile)
            if (restored) {
                val _ = FileSafeguards.safeDelete(tempBackupFile)
            }
            val _ = FileSafeguards.safeDelete(tempOutFile)
            return SingleCompressResult.Failed
        }
        val _ = FileSafeguards.safeDelete(tempBackupFile)
        val newDisk = effectiveDiskBytes(DiskBlockStat.measureFile(sourceFile))
        return SingleCompressResult.Compressed(
            originalDiskBytes = effectiveDiskBytes(originalMeasurement),
            finalDiskBytes = newDisk,
            backedUpToTrash = false,
        )
    }

    private fun overwriteViaMediaStore(
        candidate: MediaSqueezeCandidate,
        compressedTempFile: File,
    ): Boolean {
        val mime = MediaStoreTrashHelper.resolveMimeType(candidate.name, isDirectory = false)
        val uri = MediaStoreTrashHelper.resolveMediaStoreUri(
            context = appContext,
            canonicalPath = candidate.canonicalPath,
            mimeType = mime,
            includeTrashed = false,
        ) ?: return false
        val expectedBytes = compressedTempFile.length()
        if (expectedBytes <= 0L) return false

        return runCatching {
            val outStream = appContext.contentResolver.openOutputStream(uri, "wt")
                ?: return@runCatching false
            var writtenBytes = 0L
            outStream.use { output ->
                FileInputStream(compressedTempFile).use { input ->
                    val buffer = ByteArray(STREAM_BUFFER_SIZE)
                    var read = input.read(buffer)
                    while (read >= 0) {
                        if (read > 0) {
                            output.write(buffer, 0, read)
                            writtenBytes += read
                        }
                        read = input.read(buffer)
                    }
                }
                output.flush()
            }
            writtenBytes == expectedBytes
        }.getOrDefault(false)
    }

    private fun cleanupOnAbort(sourceFile: File, tempOutFile: File, tempBackupFile: File) {
        val _ = FileSafeguards.safeDelete(tempOutFile)
        if (!sourceFile.exists() && tempBackupFile.isFile) {
            val restored = FileSafeguards.safeMoveFileOrDirectory(tempBackupFile, sourceFile)
            if (restored) {
                val _ = FileSafeguards.safeDelete(tempBackupFile)
            }
        } else {
            val _ = FileSafeguards.safeDelete(tempBackupFile)
        }
    }

    private fun cleanupOrphanTempDirectory(tempDir: File) {
        if (FileSafeguards.isSymbolicLink(tempDir) || !tempDir.isDirectory) return
        val children = tempDir.listFiles() ?: return
        for (child in children) {
            val _ = FileSafeguards.safeDeleteRecursively(child)
        }
    }

    private data class PrivateTrashBackupRef(
        val entityId: Long,
        val trashFile: File,
    )

    private suspend fun moveOriginalToPrivateTrash(
        candidate: MediaSqueezeCandidate,
        sourceFile: File,
        originalMeasurement: DiskBlockMeasurement,
        volumeRoots: List<File>,
        retentionDays: Int,
    ): PrivateTrashBackupRef? {
        // Wajib cocok persis dengan salah satu root volume aktif — jangan pernah jatuh ke internal/parent
        val resolvedRoot = resolveExactVolumeRootForPath(
            rawPath = candidate.canonicalPath,
            availableVolumeRoots = volumeRoots,
        ) ?: return null
        val trashDir = TrashManifestJournalManager.ensureTrashDirectoryReady(resolvedRoot) ?: return null
        val uuidName = UUID.randomUUID().toString()
        val destFile = File(trashDir, uuidName)
        val nowMs = nowMsProvider()
        val expiresAt = TrashRetentionPolicy.computeExpiresAtEpochMs(nowMs, retentionDays)
        val mime = MediaStoreTrashHelper.resolveMimeType(candidate.name, false)

        val entity = VoidTrashEntity(
            uuidName = uuidName,
            originalPath = candidate.canonicalPath,
            trashPath = WhitelistMatcher.toCanonicalPath(destFile),
            fileSize = originalMeasurement.logicalBytes,
            diskBlocksBytes = effectiveDiskBytes(originalMeasurement),
            mimeType = mime,
            tierType = TrashTierType.PRIVATE_TRASH,
            state = TrashItemState.PENDING_TRASH,
            trashedAtEpochMs = nowMs,
            expiresAtEpochMs = expiresAt,
        )
        val id = voidTrashDao.upsert(entity)
        if (id <= 0L) return null

        val moved = FileSafeguards.safeMoveFileOrDirectory(sourceFile, destFile)
        if (!moved) {
            val _ = voidTrashDao.deleteById(id)
            return null
        }
        val _ = voidTrashDao.updateState(id, TrashItemState.TRASHED)
        return PrivateTrashBackupRef(entityId = id, trashFile = destFile)
    }

    private suspend fun syncTrashManifests(roots: List<File>) {
        val allTrashed = voidTrashDao.getTrashedSnapshot()
        val nowMs = nowMsProvider()
        for (root in roots) {
            val canonicalRoot = WhitelistMatcher.toCanonicalPath(root)
            val itemsForRoot = allTrashed.filter { entity ->
                val resolved = resolveExactVolumeRootForPath(entity.originalPath, roots)
                resolved != null && WhitelistMatcher.toCanonicalPath(resolved) == canonicalRoot
            }
            val trashDir = TrashManifestJournalManager.getTrashDirectoryForVolume(root)
            if (itemsForRoot.isNotEmpty() || trashDir.exists()) {
                val _ = TrashManifestJournalManager.writeManifestAtomically(
                    trashDir = trashDir,
                    entities = itemsForRoot,
                    generatedAtEpochMs = nowMs,
                )
            }
        }
    }

    private fun resolveCompressFormat(extLower: String, sdkInt: Int): Bitmap.CompressFormat? {
        return when (extLower) {
            "webp" -> if (sdkInt >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            "png" -> Bitmap.CompressFormat.PNG
            "jpg", "jpeg" -> Bitmap.CompressFormat.JPEG
            else -> null
        }
    }

    private fun effectiveDiskBytes(measured: DiskBlockMeasurement): Long {
        return if (measured.allocatedBlockBytes > 0L) measured.allocatedBlockBytes else measured.logicalBytes
    }
}
