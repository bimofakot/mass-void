package com.massbim.massvoid.domain.scanner

import com.massbim.massvoid.core.util.DiskBlockMeasurement
import com.massbim.massvoid.core.util.DiskBlockStat
import com.massbim.massvoid.data.local.dao.FileHashCacheDao
import com.massbim.massvoid.data.local.entity.FileHashCacheEntity
import com.massbim.massvoid.domain.WhitelistMatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.Locale
import kotlin.coroutines.coroutineContext

data class HashCandidateFile(
    val file: File,
    val canonicalPath: String,
    val parentDirCanonical: String,
    val logicalBytes: Long,
    val diskBytes: Long,
    val lastModifiedMs: Long,
)

data class HashedFileRecord(
    val candidate: HashCandidateFile,
    val sparseHash48k: String,
    val fullSha256: String,
)

data class ProgressiveHashResult(
    val duplicateGroupsBySha256: Map<String, List<HashedFileRecord>>,
    val totalInputCandidates: Int,
    val stage1EliminatedCount: Int,
    val stage2EliminatedCount: Int,
    val stage2ComputedCount: Int,
    val stage3ComputedCount: Int,
    val sparseCacheHitCount: Int,
    val fullCacheHitCount: Int,
    val skippedProtectedCount: Int,
)

/**
 * Mesin 3-Stage Progressive Hashing terhubung ke FileHashCacheEntity (Room 3 WAL):
 * - Stage 1: Kelompokkan kandidat berdasarkan ukuran eksak (file.length() > 0L). Ukuran unik gugur tanpa I/O baca.
 * - Stage 2: Sparse sampling 48 KB (16 KB awal + 16 KB tengah + 16 KB akhir; <= 48 KB hash seluruh isi).
 * - Stage 3: Full SHA-256 hanya untuk grup dengan sparseHash48k yang bentrok.
 */
class ProgressiveFileHasher(
    private val fileHashCacheDao: FileHashCacheDao,
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() },
) {
    companion object {
        const val SPARSE_CHUNK_BYTES: Int = 16_384 // 16 KB
        const val SPARSE_FULL_THRESHOLD_BYTES: Long = 49_152L // 48 KB (3 x 16 KB)
        private const val FULL_STREAM_BUFFER_BYTES: Int = 65_536 // 64 KB
        private const val DB_UPSERT_BATCH_SIZE: Int = 64
    }

    suspend fun findExactDuplicatesFromDirectory(
        rootDirectory: File,
        whitelistedPaths: Set<String>,
        throttlePolicyProvider: () -> ThrottlePolicySnapshot = {
            ThrottlePolicySnapshot(ThermalLevel.NORMAL, isPowerSaveMode = false, recommendedBatchDelayMs = 0L)
        },
    ): ProgressiveHashResult {
        val candidates = ArrayList<HashCandidateFile>()
        val stats = NonRecursiveFileWalker.traverseVolume(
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
                    if (measured.logicalBytes > 0L) {
                        candidates.add(
                            HashCandidateFile(
                                file = file,
                                canonicalPath = canonicalPath,
                                parentDirCanonical = parentDirCanonical,
                                logicalBytes = measured.logicalBytes,
                                diskBytes = measured.allocatedBlockBytes,
                                lastModifiedMs = file.lastModified(),
                            ),
                        )
                    }
                }
            },
        )
        val result = hashCandidates(
            candidates = candidates,
            whitelistedPaths = whitelistedPaths,
            throttlePolicyProvider = throttlePolicyProvider,
        )
        return result.copy(
            skippedProtectedCount = result.skippedProtectedCount + stats.skippedProtectedCount,
        )
    }

    suspend fun hashFiles(
        files: List<File>,
        whitelistedPaths: Set<String> = emptySet(),
        throttlePolicyProvider: () -> ThrottlePolicySnapshot = {
            ThrottlePolicySnapshot(ThermalLevel.NORMAL, isPowerSaveMode = false, recommendedBatchDelayMs = 0L)
        },
    ): ProgressiveHashResult = withContext(Dispatchers.IO) {
        val candidates = ArrayList<HashCandidateFile>(files.size)
        var skipped = 0
        for (file in files) {
            coroutineContext.ensureActive()
            if (!file.exists() || !file.isFile || NonRecursiveFileWalker.isSymbolicLink(file)) {
                skipped++
                continue
            }
            val canonical = WhitelistMatcher.toCanonicalPath(file)
            if (canonical.isEmpty() || WhitelistMatcher.isWhitelisted(canonical, whitelistedPaths)) {
                skipped++
                continue
            }
            val length = file.length()
            if (length <= 0L) {
                continue
            }
            val measured = DiskBlockStat.measureFile(file)
            val parentCanonical = file.parentFile?.let { WhitelistMatcher.toCanonicalPath(it) } ?: ""
            candidates.add(
                HashCandidateFile(
                    file = file,
                    canonicalPath = canonical,
                    parentDirCanonical = parentCanonical,
                    logicalBytes = measured.logicalBytes,
                    diskBytes = measured.allocatedBlockBytes,
                    lastModifiedMs = file.lastModified(),
                ),
            )
        }
        val result = hashCandidates(
            candidates = candidates,
            whitelistedPaths = whitelistedPaths,
            throttlePolicyProvider = throttlePolicyProvider,
        )
        result.copy(skippedProtectedCount = result.skippedProtectedCount + skipped)
    }

    suspend fun hashCandidates(
        candidates: List<HashCandidateFile>,
        whitelistedPaths: Set<String> = emptySet(),
        throttlePolicyProvider: () -> ThrottlePolicySnapshot = {
            ThrottlePolicySnapshot(ThermalLevel.NORMAL, isPowerSaveMode = false, recommendedBatchDelayMs = 0L)
        },
    ): ProgressiveHashResult = withContext(Dispatchers.IO) {
        val seenPaths = HashSet<String>(candidates.size)
        val eligible = ArrayList<HashCandidateFile>(candidates.size)
        var skippedProtected = 0

        for (candidate in candidates) {
            coroutineContext.ensureActive()
            if (candidate.logicalBytes <= 0L) continue
            val normalizedCanonical = WhitelistMatcher.normalizePath(candidate.canonicalPath)
            if (normalizedCanonical.isEmpty() || !seenPaths.add(normalizedCanonical)) continue
            if (WhitelistMatcher.isWhitelisted(normalizedCanonical, whitelistedPaths)) {
                skippedProtected++
                continue
            }
            if (NonRecursiveFileWalker.isSymbolicLink(candidate.file)) {
                skippedProtected++
                continue
            }
            eligible.add(candidate.copy(canonicalPath = normalizedCanonical))
        }

        // Stage 1: Kelompokkan kandidat berdasarkan ukuran eksak (tanpa I/O baca)
        val byExactSize = eligible.groupBy { it.logicalBytes }
        var stage1Eliminated = 0
        val stage2Queue = ArrayList<HashCandidateFile>()
        for ((_, group) in byExactSize) {
            if (group.size < 2) {
                stage1Eliminated += group.size
            } else {
                stage2Queue.addAll(group)
            }
        }

        // Stage 2: Sparse sampling 48 KB (16 KB awal + 16 KB tengah + 16 KB akhir)
        var stage2Computed = 0
        var sparseCacheHits = 0
        var ioBatchCount = 0

        val cachedByPath = HashMap<String, FileHashCacheEntity?>()
        val sparseRecords = ArrayList<Pair<HashCandidateFile, String>>(stage2Queue.size)
        val pendingStage2Upserts = ArrayList<FileHashCacheEntity>(DB_UPSERT_BATCH_SIZE)

        for (candidate in stage2Queue) {
            coroutineContext.ensureActive()
            val cached = fileHashCacheDao.getByPath(candidate.canonicalPath)
            cachedByPath[candidate.canonicalPath] = cached

            val sparseHash: String? = if (
                cached != null &&
                cached.fileSize == candidate.logicalBytes &&
                cached.lastModifiedMs == candidate.lastModifiedMs &&
                cached.sparseHash48k.isNotEmpty()
            ) {
                sparseCacheHits++
                cached.sparseHash48k
            } else {
                val computed = runCatching { computeSparseHash48k(candidate.file) }.getOrNull()
                if (computed != null) {
                    stage2Computed++
                    ioBatchCount++
                    val preservedDHash = if (
                        cached != null &&
                        cached.fileSize == candidate.logicalBytes &&
                        cached.lastModifiedMs == candidate.lastModifiedMs
                    ) {
                        cached.dHash64
                    } else {
                        null
                    }
                    val preservedHdr = if (
                        cached != null &&
                        cached.fileSize == candidate.logicalBytes &&
                        cached.lastModifiedMs == candidate.lastModifiedMs
                    ) {
                        cached.isMotionOrHdr
                    } else {
                        false
                    }
                    val updatedEntry = FileHashCacheEntity(
                        canonicalPath = candidate.canonicalPath,
                        fileSize = candidate.logicalBytes,
                        lastModifiedMs = candidate.lastModifiedMs,
                        sparseHash48k = computed,
                        fullSha256 = null,
                        dHash64 = preservedDHash,
                        isMotionOrHdr = preservedHdr,
                        updatedAtEpochMs = nowMsProvider(),
                    )
                    pendingStage2Upserts.add(updatedEntry)
                    if (pendingStage2Upserts.size >= DB_UPSERT_BATCH_SIZE) {
                        fileHashCacheDao.upsertAll(pendingStage2Upserts)
                        pendingStage2Upserts.clear()
                    }
                    cachedByPath[candidate.canonicalPath] = updatedEntry
                }
                computed
            }

            if (sparseHash != null) {
                sparseRecords.add(candidate to sparseHash)
            }

            if (ioBatchCount >= ThermalThrottleMonitor.DEFAULT_BATCH_SIZE) {
                ioBatchCount = 0
                val delayMs = throttlePolicyProvider().recommendedBatchDelayMs
                if (delayMs > 0L) delay(delayMs)
            }
        }
        if (pendingStage2Upserts.isNotEmpty()) {
            fileHashCacheDao.upsertAll(pendingStage2Upserts)
            pendingStage2Upserts.clear()
        }

        val bySizeAndSparse = sparseRecords.groupBy { (candidate, sparse) ->
            candidate.logicalBytes to sparse
        }

        var stage2Eliminated = 0
        val stage3Queue = ArrayList<Pair<HashCandidateFile, String>>()
        for ((_, group) in bySizeAndSparse) {
            if (group.size < 2) {
                stage2Eliminated += group.size
            } else {
                stage3Queue.addAll(group)
            }
        }

        // Stage 3: Full SHA-256 hanya jika sparseHash48k bentrok
        var stage3Computed = 0
        var fullCacheHits = 0
        val fullRecords = ArrayList<HashedFileRecord>(stage3Queue.size)
        val pendingStage3Upserts = ArrayList<FileHashCacheEntity>(DB_UPSERT_BATCH_SIZE)

        for ((candidate, sparseHash) in stage3Queue) {
            coroutineContext.ensureActive()
            val cached = cachedByPath[candidate.canonicalPath] ?: fileHashCacheDao.getByPath(candidate.canonicalPath)
            val fullHash: String? = if (
                cached != null &&
                cached.fileSize == candidate.logicalBytes &&
                cached.lastModifiedMs == candidate.lastModifiedMs &&
                !cached.fullSha256.isNullOrEmpty()
            ) {
                fullCacheHits++
                cached.fullSha256
            } else {
                val computed = runCatching { computeFullSha256(candidate.file) }.getOrNull()
                if (computed != null) {
                    stage3Computed++
                    ioBatchCount++
                    val updatedEntry = FileHashCacheEntity(
                        canonicalPath = candidate.canonicalPath,
                        fileSize = candidate.logicalBytes,
                        lastModifiedMs = candidate.lastModifiedMs,
                        sparseHash48k = sparseHash,
                        fullSha256 = computed,
                        dHash64 = cached?.dHash64,
                        isMotionOrHdr = cached?.isMotionOrHdr ?: false,
                        updatedAtEpochMs = nowMsProvider(),
                    )
                    pendingStage3Upserts.add(updatedEntry)
                    if (pendingStage3Upserts.size >= DB_UPSERT_BATCH_SIZE) {
                        fileHashCacheDao.upsertAll(pendingStage3Upserts)
                        pendingStage3Upserts.clear()
                    }
                }
                computed
            }

            if (fullHash != null) {
                fullRecords.add(
                    HashedFileRecord(
                        candidate = candidate,
                        sparseHash48k = sparseHash,
                        fullSha256 = fullHash,
                    ),
                )
            }

            if (ioBatchCount >= ThermalThrottleMonitor.DEFAULT_BATCH_SIZE) {
                ioBatchCount = 0
                val delayMs = throttlePolicyProvider().recommendedBatchDelayMs
                if (delayMs > 0L) delay(delayMs)
            }
        }
        if (pendingStage3Upserts.isNotEmpty()) {
            fileHashCacheDao.upsertAll(pendingStage3Upserts)
            pendingStage3Upserts.clear()
        }

        val duplicateGroups = fullRecords
            .groupBy { it.fullSha256 }
            .filterValues { it.size >= 2 }

        ProgressiveHashResult(
            duplicateGroupsBySha256 = duplicateGroups,
            totalInputCandidates = eligible.size,
            stage1EliminatedCount = stage1Eliminated,
            stage2EliminatedCount = stage2Eliminated,
            stage2ComputedCount = stage2Computed,
            stage3ComputedCount = stage3Computed,
            sparseCacheHitCount = sparseCacheHits,
            fullCacheHitCount = fullCacheHits,
            skippedProtectedCount = skippedProtected,
        )
    }

    fun computeSparseHash48k(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val length = file.length()
        RandomAccessFile(file, "r").use { raf ->
            if (length <= SPARSE_FULL_THRESHOLD_BYTES) {
                val buffer = ByteArray(SPARSE_CHUNK_BYTES)
                while (true) {
                    val read = raf.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            } else {
                val buffer = ByteArray(SPARSE_CHUNK_BYTES)

                // 16 KB awal
                raf.seek(0L)
                readExactOrUpTo(raf, buffer, SPARSE_CHUNK_BYTES)?.let { count ->
                    digest.update(buffer, 0, count)
                }

                // 16 KB tengah
                val middleOffset = ((length - SPARSE_CHUNK_BYTES) / 2L).coerceAtLeast(0L)
                raf.seek(middleOffset)
                readExactOrUpTo(raf, buffer, SPARSE_CHUNK_BYTES)?.let { count ->
                    digest.update(buffer, 0, count)
                }

                // 16 KB akhir
                val tailOffset = (length - SPARSE_CHUNK_BYTES).coerceAtLeast(0L)
                raf.seek(tailOffset)
                readExactOrUpTo(raf, buffer, SPARSE_CHUNK_BYTES)?.let { count ->
                    digest.update(buffer, 0, count)
                }
            }
        }
        return digest.digest().toHexRoot()
    }

    fun computeFullSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(FULL_STREAM_BUFFER_BYTES)
        FileInputStream(file).use { stream ->
            while (true) {
                val read = stream.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toHexRoot()
    }

    private fun readExactOrUpTo(raf: RandomAccessFile, buffer: ByteArray, maxBytes: Int): Int? {
        var totalRead = 0
        while (totalRead < maxBytes) {
            val read = raf.read(buffer, totalRead, maxBytes - totalRead)
            if (read <= 0) break
            totalRead += read
        }
        return if (totalRead > 0) totalRead else null
    }

    private fun ByteArray.toHexRoot(): String {
        val sb = StringBuilder(size * 2)
        for (byte in this) {
            sb.append(String.format(Locale.ROOT, "%02x", byte.toInt() and 0xFF))
        }
        return sb.toString()
    }
}
