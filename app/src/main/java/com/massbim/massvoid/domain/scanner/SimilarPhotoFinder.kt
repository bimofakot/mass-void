package com.massbim.massvoid.domain.scanner

import com.massbim.massvoid.core.util.DiskBlockMeasurement
import com.massbim.massvoid.data.local.dao.FileHashCacheDao
import com.massbim.massvoid.data.local.entity.FileHashCacheEntity
import com.massbim.massvoid.domain.WhitelistMatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.coroutines.coroutineContext

/**
 * Pencari Foto Mirip / Burst (Hamming Distance <= 5 berbasis dHash64)
 * dan Foto Buram (varians tepi rendah).
 * Seluruh temuan wajib masuk ScanZone.REVIEW (tidak tercentang otomatis).
 */
class SimilarPhotoFinder(
    private val fileHashCacheDao: FileHashCacheDao,
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() },
    private val maxHammingDistance: Int = DHashCalculator.DEFAULT_MAX_SIMILAR_HAMMING_DISTANCE,
    private val blurVarianceThreshold: Double = DHashCalculator.DEFAULT_BLUR_VARIANCE_THRESHOLD,
) {
    private data class SharpnessCacheKey(
        val canonicalPath: String,
        val fileSize: Long,
        val lastModifiedMs: Long,
    )

    private data class AnalyzedPhoto(
        val file: File,
        val canonicalPath: String,
        val parentDirCanonical: String,
        val diskBytes: Long,
        val logicalBytes: Long,
        val lastModifiedMs: Long,
        val dHash64: Long,
        val sharpnessVariance: Double,
        val isBlurry: Boolean,
    )

    companion object {
        private const val DB_UPSERT_BATCH_SIZE = 64
        private const val DB_DELETE_BATCH_SIZE = 200
        private const val MAX_SHARPNESS_CACHE_ENTRIES = 4_000

        private val sharpnessCache = object : LinkedHashMap<SharpnessCacheKey, Double>(256, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<SharpnessCacheKey, Double>?): Boolean {
                return size > MAX_SHARPNESS_CACHE_ENTRIES
            }
        }

        private fun getCachedSharpness(key: SharpnessCacheKey): Double? = synchronized(sharpnessCache) {
            sharpnessCache[key]
        }

        private fun putCachedSharpness(key: SharpnessCacheKey, value: Double) {
            synchronized(sharpnessCache) {
                sharpnessCache[key] = value
            }
        }
    }

    suspend fun analyze(
        rootDirectory: File,
        volumeLabel: String,
        whitelistedPaths: Set<String>,
        throttlePolicyProvider: () -> ThrottlePolicySnapshot = {
            ThrottlePolicySnapshot(ThermalLevel.NORMAL, isPowerSaveMode = false, recommendedBatchDelayMs = 0L)
        },
    ): ExploreScanResult = withContext(Dispatchers.IO) {
        val startMs = nowMsProvider()
        val imageCandidates = ArrayList<Triple<File, String, Pair<String, DiskBlockMeasurement>>>()

        val walkStats = NonRecursiveFileWalker.traverseVolume(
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
                    if (measured.logicalBytes <= 0L) return
                    if (MediaTypeClassifier.classifyPreviewType(file.name, isDirectory = false) == PreviewMediaType.IMAGE) {
                        imageCandidates.add(Triple(file, canonicalPath, parentDirCanonical to measured))
                    }
                }
            },
        )

        val rootCanonical = WhitelistMatcher.toCanonicalPath(rootDirectory)
        val analyzedPhotos = ArrayList<AnalyzedPhoto>(imageCandidates.size)
        val seenImagePaths = HashSet<String>(imageCandidates.size)
        val pendingUpserts = ArrayList<FileHashCacheEntity>(DB_UPSERT_BATCH_SIZE)
        var batchCounter = 0

        for ((file, canonicalPath, meta) in imageCandidates) {
            coroutineContext.ensureActive()
            seenImagePaths.add(canonicalPath)
            val (parentDirCanonical, measured) = meta
            val lastModified = file.lastModified()
            val sharpnessKey = SharpnessCacheKey(
                canonicalPath = canonicalPath,
                fileSize = measured.logicalBytes,
                lastModifiedMs = lastModified,
            )

            val cached = fileHashCacheDao.getByPath(canonicalPath)
            val cachedDHash = cached?.dHash64
            val dHash: Long
            val sharpness: Double

            if (cached != null &&
                cached.fileSize == measured.logicalBytes &&
                cached.lastModifiedMs == lastModified &&
                cachedDHash != null
            ) {
                dHash = cachedDHash
                val cachedSharpness = getCachedSharpness(sharpnessKey)
                sharpness = if (cachedSharpness != null) {
                    cachedSharpness
                } else {
                    val computed = DHashCalculator.computeSharpnessVarianceOnly(file)
                    if (computed != null) {
                        putCachedSharpness(sharpnessKey, computed)
                        computed
                    } else {
                        blurVarianceThreshold
                    }
                }
            } else {
                val analysis = DHashCalculator.analyzeImage(file) ?: continue
                dHash = analysis.dHash64
                sharpness = analysis.sharpnessVariance
                putCachedSharpness(sharpnessKey, sharpness)

                val updatedCache = FileHashCacheEntity(
                    canonicalPath = canonicalPath,
                    fileSize = measured.logicalBytes,
                    lastModifiedMs = lastModified,
                    sparseHash48k = if (cached != null &&
                        cached.fileSize == measured.logicalBytes &&
                        cached.lastModifiedMs == lastModified
                    ) {
                        cached.sparseHash48k
                    } else {
                        ""
                    },
                    fullSha256 = if (cached != null &&
                        cached.fileSize == measured.logicalBytes &&
                        cached.lastModifiedMs == lastModified
                    ) {
                        cached.fullSha256
                    } else {
                        null
                    },
                    dHash64 = dHash,
                    isMotionOrHdr = cached?.isMotionOrHdr ?: false,
                    updatedAtEpochMs = nowMsProvider(),
                )
                pendingUpserts.add(updatedCache)
                if (pendingUpserts.size >= DB_UPSERT_BATCH_SIZE) {
                    fileHashCacheDao.upsertAll(pendingUpserts)
                    pendingUpserts.clear()
                }
            }

            analyzedPhotos.add(
                AnalyzedPhoto(
                    file = file,
                    canonicalPath = canonicalPath,
                    parentDirCanonical = parentDirCanonical,
                    diskBytes = measured.allocatedBlockBytes,
                    logicalBytes = measured.logicalBytes,
                    lastModifiedMs = lastModified,
                    dHash64 = dHash,
                    sharpnessVariance = sharpness,
                    isBlurry = sharpness < blurVarianceThreshold,
                ),
            )

            batchCounter++
            if (batchCounter >= ThermalThrottleMonitor.DEFAULT_BATCH_SIZE) {
                batchCounter = 0
                val delayMs = throttlePolicyProvider().recommendedBatchDelayMs
                if (delayMs > 0L) delay(delayMs)
            }
        }
        if (pendingUpserts.isNotEmpty()) {
            fileHashCacheDao.upsertAll(pendingUpserts)
            pendingUpserts.clear()
        }

        pruneMissingCacheEntries(rootCanonical, seenImagePaths)

        val findings = buildClusteredFindings(analyzedPhotos)
        val endMs = nowMsProvider()

        ExploreScanResult(
            toolCategory = ExploreToolCategory.SIMILAR_BLURRY_PHOTOS,
            volumeLabel = volumeLabel,
            items = findings,
            scannedFilesCount = walkStats.scannedFilesCount,
            skippedProtectedCount = walkStats.skippedProtectedCount,
            durationMs = (endMs - startMs).coerceAtLeast(0L),
            completedAtEpochMs = endMs,
        )
    }

    private suspend fun pruneMissingCacheEntries(
        rootCanonical: String,
        seenImagePaths: Set<String>,
    ) {
        if (rootCanonical.isEmpty()) return
        val cachedPaths = fileHashCacheDao.getAllCanonicalPaths()
        if (cachedPaths.isEmpty()) return

        val missingBatch = ArrayList<String>(DB_DELETE_BATCH_SIZE)
        for (path in cachedPaths) {
            coroutineContext.ensureActive()
            if (path in seenImagePaths) continue
            if (!com.massbim.massvoid.domain.PathSecurityGuards.isWithinRoot(path, rootCanonical)) continue
            if (!File(path).exists()) {
                missingBatch.add(path)
                if (missingBatch.size >= DB_DELETE_BATCH_SIZE) {
                    val _ = fileHashCacheDao.deleteByPaths(missingBatch)
                    missingBatch.clear()
                }
            }
        }
        if (missingBatch.isNotEmpty()) {
            val _ = fileHashCacheDao.deleteByPaths(missingBatch)
        }
    }

    private suspend fun buildClusteredFindings(photos: List<AnalyzedPhoto>): List<ScanFindingItem> {
        if (photos.isEmpty()) return emptyList()

        val n = photos.size
        val parent = IntArray(n) { it }

        fun find(x: Int): Int {
            var root = x
            while (parent[root] != root) {
                root = parent[root]
            }
            var cur = x
            while (cur != root) {
                val next = parent[cur]
                parent[cur] = root
                cur = next
            }
            return root
        }

        fun union(a: Int, b: Int) {
            val ra = find(a)
            val rb = find(b)
            if (ra != rb) {
                parent[rb] = ra
            }
        }

        for (i in 0 until n) {
            coroutineContext.ensureActive()
            val hashI = photos[i].dHash64
            for (j in (i + 1) until n) {
                if (DHashCalculator.hammingDistance(hashI, photos[j].dHash64) <= maxHammingDistance) {
                    union(i, j)
                }
            }
        }

        val clusters = HashMap<Int, MutableList<Int>>()
        for (i in 0 until n) {
            clusters.getOrPut(find(i)) { mutableListOf() }.add(i)
        }

        val similarIndices = HashSet<Int>()
        val groupLabelByIndex = HashMap<Int, String>()
        val groupSizeByIndex = HashMap<Int, Int>()
        val minDistanceByIndex = HashMap<Int, Int>()

        var similarGroupCounter = 0
        val sortedClusters = clusters.values
            .filter { it.size >= 2 }
            .sortedByDescending { indices -> indices.sumOf { photos[it].diskBytes } }

        for (cluster in sortedClusters) {
            coroutineContext.ensureActive()
            similarGroupCounter++
            val label = "Grup Mirip #$similarGroupCounter (${cluster.size} foto)"
            for (idx in cluster) {
                similarIndices.add(idx)
                groupLabelByIndex[idx] = label
                groupSizeByIndex[idx] = cluster.size
                var minDist = Int.MAX_VALUE
                for (other in cluster) {
                    if (other != idx) {
                        val d = DHashCalculator.hammingDistance(photos[idx].dHash64, photos[other].dHash64)
                        if (d < minDist) minDist = d
                    }
                }
                minDistanceByIndex[idx] = if (minDist == Int.MAX_VALUE) 0 else minDist
            }
        }

        val findings = ArrayList<ScanFindingItem>()
        for (i in 0 until n) {
            coroutineContext.ensureActive()
            val photo = photos[i]
            val isSimilar = i in similarIndices
            val isBlurry = photo.isBlurry
            if (!isSimilar && !isBlurry) continue

            val kind = if (isSimilar) JunkFindingKind.SIMILAR_PHOTO else JunkFindingKind.BLURRY_PHOTO
            val badge = when {
                isSimilar && isBlurry -> "${groupLabelByIndex[i]} • Buram"
                isSimilar -> groupLabelByIndex[i]
                else -> "Foto Buram"
            }
            val scoreFormatted = String.format(Locale.ROOT, "%.1f", photo.sharpnessVariance)
            val reason = when {
                isSimilar && isBlurry ->
                    "Mirip dengan ${groupSizeByIndex[i]?.minus(1) ?: 1} foto lain (jarak dHash ${minDistanceByIndex[i] ?: 0}) dan skor ketajaman rendah ($scoreFormatted)."
                isSimilar ->
                    "Mirip / foto beruntun (jarak dHash ${minDistanceByIndex[i] ?: 0} dari ${groupSizeByIndex[i] ?: 2} foto). Pilih manual yang ingin disimpan."
                else ->
                    "Terindikasi buram atau kurang fokus (varians tepi $scoreFormatted < $blurVarianceThreshold). Periksa sebelum menghapus."
            }

            findings.add(
                ScanFindingItem(
                    id = photo.canonicalPath,
                    name = photo.file.name,
                    canonicalPath = photo.canonicalPath,
                    parentFolderPath = photo.parentDirCanonical,
                    diskBytes = photo.diskBytes,
                    logicalBytes = photo.logicalBytes,
                    lastModifiedEpochMs = photo.lastModifiedMs,
                    isDirectory = false,
                    zone = ScanZone.REVIEW,
                    toolCategory = ExploreToolCategory.SIMILAR_BLURRY_PHOTOS,
                    kind = kind,
                    previewType = PreviewMediaType.IMAGE,
                    extensionLower = MediaTypeClassifier.extractExtensionLower(photo.file.name),
                    warningReason = reason,
                    isDefaultChecked = false,
                    isProtectedOriginal = false,
                    groupBadgeLabel = badge,
                    secondaryDetail = WhitelistMatcher.formatConcisePath(photo.parentDirCanonical),
                ),
            )
        }

        return findings.sortedWith(
            compareBy<ScanFindingItem> { it.groupBadgeLabel ?: "" }
                .thenByDescending { it.diskBytes },
        )
    }
}
