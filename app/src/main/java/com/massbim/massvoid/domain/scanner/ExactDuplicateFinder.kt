package com.massbim.massvoid.domain.scanner

import com.massbim.massvoid.data.local.dao.FileHashCacheDao
import com.massbim.massvoid.domain.WhitelistMatcher
import java.io.File
import java.util.Locale

/**
 * Pencari berkas duplikat eksak menggunakan 3-Stage Progressive Hashing.
 *
 * Perlindungan Salinan Asli:
 * Di setiap grup duplikat, 1 berkas dikunci sebagai "Asli (Dilindungi)":
 * 1. Prioritaskan salinan yang berada di DCIM/Camera.
 * 2. Jika tidak ada di DCIM/Camera (atau ada lebih dari satu), pilih yang paling lama dimodifikasi.
 * File asli tidak bisa tercentang otomatis dan ditandai badge khusus; salinan lain masuk ScanZone.REVIEW.
 */
class ExactDuplicateFinder(
    private val fileHashCacheDao: FileHashCacheDao,
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() },
) {
    private val hasher = ProgressiveFileHasher(
        fileHashCacheDao = fileHashCacheDao,
        nowMsProvider = nowMsProvider,
    )

    suspend fun analyze(
        rootDirectory: File,
        volumeLabel: String,
        whitelistedPaths: Set<String>,
        throttlePolicyProvider: () -> ThrottlePolicySnapshot = {
            ThrottlePolicySnapshot(ThermalLevel.NORMAL, isPowerSaveMode = false, recommendedBatchDelayMs = 0L)
        },
    ): ExploreScanResult {
        val startMs = nowMsProvider()
        val rootCanonical = WhitelistMatcher.toCanonicalPath(rootDirectory)

        val hashResult = hasher.findExactDuplicatesFromDirectory(
            rootDirectory = rootDirectory,
            whitelistedPaths = whitelistedPaths,
            throttlePolicyProvider = throttlePolicyProvider,
        )

        val items = buildFindingsFromGroups(
            duplicateGroups = hashResult.duplicateGroupsBySha256,
            rootCanonical = rootCanonical,
        )

        val endMs = nowMsProvider()
        return ExploreScanResult(
            toolCategory = ExploreToolCategory.DUPLICATE_FILES,
            volumeLabel = volumeLabel,
            items = items,
            scannedFilesCount = hashResult.totalInputCandidates,
            skippedProtectedCount = hashResult.skippedProtectedCount,
            durationMs = (endMs - startMs).coerceAtLeast(0L),
            completedAtEpochMs = endMs,
        )
    }

    internal fun buildFindingsFromGroups(
        duplicateGroups: Map<String, List<HashedFileRecord>>,
        rootCanonical: String,
    ): List<ScanFindingItem> {
        if (duplicateGroups.isEmpty()) return emptyList()

        val sortedGroups = duplicateGroups.entries
            .sortedByDescending { (_, records) ->
                records.firstOrNull()?.candidate?.diskBytes?.times((records.size - 1).coerceAtLeast(1)) ?: 0L
            }

        val findings = ArrayList<ScanFindingItem>()
        sortedGroups.forEachIndexed { index, (sha256, records) ->
            if (records.size < 2) return@forEachIndexed
            val groupNumber = index + 1
            val original = selectOriginalCopy(records, rootCanonical)
            val shortHash = sha256.take(8).uppercase(Locale.ROOT)
            val originalFolderDisplay = WhitelistMatcher.formatConcisePath(original.candidate.parentDirCanonical)

            // Kunci file asli terlebih dahulu
            val origCandidate = original.candidate
            findings.add(
                ScanFindingItem(
                    id = origCandidate.canonicalPath,
                    name = origCandidate.file.name,
                    canonicalPath = origCandidate.canonicalPath,
                    parentFolderPath = origCandidate.parentDirCanonical,
                    diskBytes = origCandidate.diskBytes,
                    logicalBytes = origCandidate.logicalBytes,
                    lastModifiedEpochMs = origCandidate.lastModifiedMs,
                    isDirectory = false,
                    zone = ScanZone.REVIEW,
                    toolCategory = ExploreToolCategory.DUPLICATE_FILES,
                    kind = JunkFindingKind.DUPLICATE_ORIGINAL,
                    previewType = MediaTypeClassifier.classifyPreviewType(origCandidate.file.name, isDirectory = false),
                    extensionLower = MediaTypeClassifier.extractExtensionLower(origCandidate.file.name),
                    warningReason = if (isInsideDcimCamera(origCandidate.canonicalPath, rootCanonical)) {
                        "Asli (Dilindungi) • Prioritas kamera (DCIM/Camera). Tidak dapat dicentang untuk dihapus."
                    } else {
                        "Asli (Dilindungi) • Salinan tertua di grup ini. Tidak dapat dicentang untuk dihapus."
                    },
                    isDefaultChecked = false,
                    isProtectedOriginal = true,
                    groupBadgeLabel = "Asli (Dilindungi)",
                    secondaryDetail = "Grup #$groupNumber • ${records.size} salinan • SHA $shortHash",
                ),
            )

            // Salinan duplikat masuk ScanZone.REVIEW untuk ditinjau manual
            val duplicates = records
                .filter { it.candidate.canonicalPath != origCandidate.canonicalPath }
                .sortedBy { it.candidate.canonicalPath.lowercase(Locale.ROOT) }

            for (copy in duplicates) {
                val c = copy.candidate
                findings.add(
                    ScanFindingItem(
                        id = c.canonicalPath,
                        name = c.file.name,
                        canonicalPath = c.canonicalPath,
                        parentFolderPath = c.parentDirCanonical,
                        diskBytes = c.diskBytes,
                        logicalBytes = c.logicalBytes,
                        lastModifiedEpochMs = c.lastModifiedMs,
                        isDirectory = false,
                        zone = ScanZone.REVIEW,
                        toolCategory = ExploreToolCategory.DUPLICATE_FILES,
                        kind = JunkFindingKind.DUPLICATE_COPY,
                        previewType = MediaTypeClassifier.classifyPreviewType(c.file.name, isDirectory = false),
                        extensionLower = MediaTypeClassifier.extractExtensionLower(c.file.name),
                        warningReason = "Duplikat identik (SHA-256) dari berkas asli di $originalFolderDisplay.",
                        isDefaultChecked = false,
                        isProtectedOriginal = false,
                        groupBadgeLabel = "Salinan Duplikat",
                        secondaryDetail = "Grup #$groupNumber • SHA $shortHash",
                    ),
                )
            }
        }

        return findings
    }

    companion object {
        fun selectOriginalCopy(
            records: List<HashedFileRecord>,
            rootCanonical: String = "",
        ): HashedFileRecord {
            return records.minWith(
                compareByDescending<HashedFileRecord> {
                    isInsideDcimCamera(it.candidate.canonicalPath, rootCanonical)
                }
                    .thenBy { normalizeTimestampForSort(it.candidate.lastModifiedMs) }
                    .thenBy { it.candidate.canonicalPath.lowercase(Locale.ROOT) },
            )
        }

        fun isInsideDcimCamera(
            canonicalPath: String,
            rootCanonical: String = "",
        ): Boolean {
            val unified = canonicalPath.replace('\\', '/').lowercase(Locale.ROOT)
            val unifiedRoot = rootCanonical.replace('\\', '/').lowercase(Locale.ROOT)
            val relative = if (unifiedRoot.isNotEmpty() && unified.startsWith("$unifiedRoot/")) {
                unified.removePrefix("$unifiedRoot/")
            } else {
                unified.trimStart('/')
            }
            return relative.startsWith("dcim/camera/") || unified.contains("/dcim/camera/")
        }

        private fun normalizeTimestampForSort(epochMs: Long): Long {
            return if (epochMs > 0L) epochMs else Long.MAX_VALUE
        }
    }
}
