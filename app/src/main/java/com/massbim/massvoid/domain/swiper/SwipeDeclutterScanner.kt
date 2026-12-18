package com.massbim.massvoid.domain.swiper

import android.graphics.BitmapFactory
import com.massbim.massvoid.core.util.DiskBlockMeasurement
import com.massbim.massvoid.domain.scanner.MediaTypeClassifier
import com.massbim.massvoid.domain.scanner.NonRecursiveFileWalker
import com.massbim.massvoid.domain.scanner.ThermalLevel
import com.massbim.massvoid.domain.scanner.ThrottlePolicySnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Pemindai foto & media lokal untuk Swipe Declutter ("Swiper").
 * Menghormati Whitelist, batas kedalaman NonRecursiveFileWalker, dan ukuran blok disk nyata.
 */
object SwipeDeclutterScanner {

    private const val MAX_DECK_ITEMS = 500

    suspend fun scanMediaDeck(
        rootDirectory: File,
        volumeLabel: String,
        whitelistedPaths: Set<String>,
        throttlePolicyProvider: () -> ThrottlePolicySnapshot = {
            ThrottlePolicySnapshot(ThermalLevel.NORMAL, isPowerSaveMode = false, recommendedBatchDelayMs = 0L)
        },
        nowMsProvider: () -> Long = { System.currentTimeMillis() },
    ): SwipeDeclutterSessionState = withContext(Dispatchers.IO) {
        val collected = ArrayList<SwipeDeckItem>()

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
                    if (measured.logicalBytes <= 0L) return
                    if (!SwipeMediaExtensions.isSupportedImage(file.name)) return
                    if (isHiddenOrCacheNoise(canonicalPath, file.name)) return

                    val extLower = MediaTypeClassifier.extractExtensionLower(file.name)
                    val resolution = readImageResolutionLabel(canonicalPath)
                    val bucket = SwipeDeckItem.classifySourceBucket(canonicalPath)

                    collected.add(
                        SwipeDeckItem(
                            id = canonicalPath,
                            name = file.name,
                            canonicalPath = canonicalPath,
                            parentFolderPath = parentDirCanonical,
                            diskBytes = measured.allocatedBlockBytes,
                            logicalBytes = measured.logicalBytes,
                            lastModifiedEpochMs = file.lastModified(),
                            extensionLower = extLower,
                            sourceBucket = bucket,
                            resolutionLabel = resolution,
                        ),
                    )
                }
            },
        )

        val prioritized = collected
            .sortedByDescending { it.lastModifiedEpochMs }
            .take(MAX_DECK_ITEMS)

        SwipeDeclutterEngine.createSession(
            volumeLabel = volumeLabel,
            items = prioritized,
        )
    }

    internal fun isHiddenOrCacheNoise(canonicalPath: String, fileName: String): Boolean {
        if (fileName.startsWith(".")) return true
        val lowerPath = canonicalPath.lowercase(Locale.ROOT).replace('\\', '/')
        if (lowerPath.contains("/.thumbnails/") ||
            lowerPath.contains("/.trash") ||
            lowerPath.contains("/android/data/") && !lowerPath.contains("/files/pictures")
        ) {
            return true
        }
        return false
    }

    private fun readImageResolutionLabel(path: String): String? {
        return runCatching {
            val opts = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeFile(path, opts)
            if (opts.outWidth > 0 && opts.outHeight > 0) {
                "${opts.outWidth} × ${opts.outHeight}"
            } else {
                null
            }
        }.getOrNull()
    }
}
