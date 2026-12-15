package com.massvoid.massbim.domain.scanner

import com.massvoid.massbim.core.util.DiskBlockMeasurement
import com.massvoid.massbim.domain.WhitelistMatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Pemindai Screenshot lintas merk HP:
 * - DCIM/Screenshots (One UI, Pixel/AOSP)
 * - Pictures/Screenshots (HyperOS/MIUI, ColorOS, FuntouchOS, AOSP)
 * - ScreenShots / Screenshots (folder akar atau variasi kapitalisasi OEM)
 *
 * Seluruh temuan masuk ScanZone.REVIEW dengan pratinjau grid Coil 3.7.0 dan filter usia.
 */
object ScreenshotManagerAnalyzer {

    private val SCREENSHOT_FOLDER_PREFIXES = setOf(
        "dcim/screenshots",
        "pictures/screenshots",
        "screenshots",
        "dcim/screen shots",
        "pictures/screen shots",
        "screen shots",
    )

    suspend fun analyze(
        rootDirectory: File,
        volumeLabel: String,
        whitelistedPaths: Set<String>,
        throttlePolicyProvider: () -> ThrottlePolicySnapshot = {
            ThrottlePolicySnapshot(ThermalLevel.NORMAL, isPowerSaveMode = false, recommendedBatchDelayMs = 0L)
        },
        nowMsProvider: () -> Long = { System.currentTimeMillis() },
    ): ExploreScanResult = withContext(Dispatchers.IO) {
        val startMs = nowMsProvider()
        val rootCanonical = WhitelistMatcher.toCanonicalPath(rootDirectory)
        val findings = ArrayList<ScanFindingItem>()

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
                    if (MediaTypeClassifier.classifyPreviewType(file.name, isDirectory = false) != PreviewMediaType.IMAGE) {
                        return
                    }

                    val folderTag = matchCrossBrandScreenshotFolder(
                        parentDirCanonical = parentDirCanonical,
                        rootCanonical = rootCanonical,
                    ) ?: return

                    val lastModified = file.lastModified()
                    val ageDays = if (lastModified > 0L && startMs > lastModified) {
                        ((startMs - lastModified) / 86_400_000L).toInt()
                    } else {
                        0
                    }

                    findings.add(
                        ScanFindingItem(
                            id = canonicalPath,
                            name = file.name,
                            canonicalPath = canonicalPath,
                            parentFolderPath = parentDirCanonical,
                            diskBytes = measured.allocatedBlockBytes,
                            logicalBytes = measured.logicalBytes,
                            lastModifiedEpochMs = lastModified,
                            isDirectory = false,
                            zone = ScanZone.REVIEW,
                            toolCategory = ExploreToolCategory.SCREENSHOT_MANAGER,
                            kind = JunkFindingKind.SCREENSHOT_IMAGE,
                            previewType = PreviewMediaType.IMAGE,
                            extensionLower = MediaTypeClassifier.extractExtensionLower(file.name),
                            warningReason = if (ageDays > 0) {
                                "Tangkapan layar berumur $ageDays hari di $folderTag."
                            } else {
                                "Tangkapan layar di $folderTag."
                            },
                            isDefaultChecked = false,
                            groupBadgeLabel = folderTag,
                            secondaryDetail = WhitelistMatcher.formatConcisePath(parentDirCanonical),
                        ),
                    )
                }
            },
        )

        val sorted = findings.sortedWith(
            compareByDescending<ScanFindingItem> { it.lastModifiedEpochMs }
                .thenByDescending { it.diskBytes },
        )

        val endMs = nowMsProvider()
        ExploreScanResult(
            toolCategory = ExploreToolCategory.SCREENSHOT_MANAGER,
            volumeLabel = volumeLabel,
            items = sorted,
            scannedFilesCount = walkStats.scannedFilesCount,
            skippedProtectedCount = walkStats.skippedProtectedCount,
            durationMs = (endMs - startMs).coerceAtLeast(0L),
            completedAtEpochMs = endMs,
        )
    }

    internal fun matchCrossBrandScreenshotFolder(
        parentDirCanonical: String,
        rootCanonical: String,
    ): String? {
        val unifiedDir = parentDirCanonical.replace('\\', '/')
        val unifiedRoot = rootCanonical.replace('\\', '/')
        val relativeRaw = if (unifiedDir == unifiedRoot) {
            ""
        } else if (unifiedDir.startsWith("$unifiedRoot/")) {
            unifiedDir.removePrefix("$unifiedRoot/")
        } else {
            unifiedDir.trimStart('/')
        }
        val relativeLower = relativeRaw.lowercase(Locale.ROOT)
        if (relativeLower.isEmpty()) return null

        val matchedPrefix = SCREENSHOT_FOLDER_PREFIXES.firstOrNull { prefix ->
            relativeLower == prefix || relativeLower.startsWith("$prefix/")
        } ?: return null

        return when (matchedPrefix) {
            "dcim/screenshots", "dcim/screen shots" -> "DCIM/Screenshots"
            "pictures/screenshots", "pictures/screen shots" -> "Pictures/Screenshots"
            else -> "ScreenShots"
        }
    }
}
