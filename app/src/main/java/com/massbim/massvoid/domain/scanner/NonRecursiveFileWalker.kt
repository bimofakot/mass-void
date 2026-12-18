package com.massbim.massvoid.domain.scanner

import android.system.Os
import android.system.OsConstants
import com.massbim.massvoid.core.util.DiskBlockStat
import com.massbim.massvoid.domain.WhitelistMatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.coroutines.coroutineContext

/**
 * Penjelajah berkas non-rekursif berbasis ArrayDeque dengan batas kedalaman 64,
 * anti-symlink loop (canonicalPath HashSet + Os.lstat), penghormatan WhitelistMatcher,
 * pengaman jalur lintas-profil terkunci, dan pengukuran blok disk POSIX Os.stat.
 */
object NonRecursiveFileWalker {

    const val MAX_DEPTH: Int = 64
    private const val PROGRESS_EMIT_INTERVAL_MS: Long = 120L

    private val SECONDARY_EMULATED_PROFILE_REGEX = Regex("^/storage/emulated/(?!0(?:/|$))\\d+(?:/|$)")
    private val SECONDARY_USER_DATA_REGEX = Regex("^/data/user/(?!0(?:/|$))\\d+(?:/|$)")

    private data class WalkFrame(
        val directory: File,
        val depth: Int,
    )

    private class MutableFolderAccumulator(
        val canonicalPath: String,
        val displayName: String,
        var diskBytes: Long = 0L,
        var logicalBytes: Long = 0L,
        var fileCount: Int = 0,
    )

    private class MutableCategoryAccumulator {
        var totalDiskBytes: Long = 0L
        var totalLogicalBytes: Long = 0L
        var fileCount: Int = 0
        val folders = HashMap<String, MutableFolderAccumulator>()
    }

    suspend fun walkVolume(
        rootDirectory: File,
        volumeId: String,
        volumeLabel: String,
        estimatedVolumeUsedBytes: Long,
        whitelistedPaths: Set<String>,
        throttlePolicyProvider: () -> ThrottlePolicySnapshot = {
            ThrottlePolicySnapshot(ThermalLevel.NORMAL, isPowerSaveMode = false, recommendedBatchDelayMs = 0L)
        },
        nowMsProvider: () -> Long = { System.currentTimeMillis() },
        onProgress: suspend (ScanProgressState) -> Unit = {},
    ): SpaceAuditResult = withContext(Dispatchers.IO) {
        val startMs = nowMsProvider()
        val rootCanonical = WhitelistMatcher.toCanonicalPath(rootDirectory)

        if (!rootDirectory.exists() || !rootDirectory.isDirectory || !rootDirectory.canRead()) {
            return@withContext SpaceAuditResult(
                volumeId = volumeId,
                volumeLabel = volumeLabel,
                totalFiles = 0,
                totalDiskBytes = 0L,
                totalLogicalBytes = 0L,
                skippedProtectedCount = if (rootDirectory.exists()) 1 else 0,
                durationMs = (nowMsProvider() - startMs).coerceAtLeast(0L),
                categories = emptyList(),
                completedAtEpochMs = nowMsProvider(),
            )
        }

        val queue = ArrayDeque<WalkFrame>()
        val visitedDirs = HashSet<String>()
        val visitedFiles = HashSet<String>()
        val categoryAccumulators = SpaceCategory.entries.associateWith { MutableCategoryAccumulator() }
        val emaCalculator = EmaEtaCalculator()

        var totalFiles = 0
        var totalDiskBytes = 0L
        var totalLogicalBytes = 0L
        var skippedProtectedCount = 0

        var batchFiles = 0
        var batchBytes = 0L
        var lastEmitMs = startMs
        var currentFolderDisplay = WhitelistMatcher.formatConcisePath(rootCanonical)

        if (!WhitelistMatcher.isWhitelisted(rootCanonical, whitelistedPaths)) {
            visitedDirs.add(rootCanonical)
            queue.addLast(WalkFrame(rootDirectory, depth = 0))
        } else {
            skippedProtectedCount++
        }

        onProgress(
            ScanProgressState(
                phase = ScanPhase.SCANNING,
                volumeId = volumeId,
                volumeLabel = volumeLabel,
                filesScanned = 0,
                totalDiskBytes = 0L,
                totalLogicalBytes = 0L,
                currentFolder = currentFolderDisplay,
                filesPerSecond = 0.0,
                estimatedRemainingSeconds = null,
                skippedProtectedCount = skippedProtectedCount,
                isThrottlingActive = false,
            ),
        )

        while (queue.isNotEmpty()) {
            coroutineContext.ensureActive()
            val frame = queue.removeFirst()
            val dir = frame.directory
            currentFolderDisplay = WhitelistMatcher.formatConcisePath(WhitelistMatcher.toCanonicalPath(dir))

            val children = runCatching { dir.listFiles() }.getOrNull()
            if (children == null) {
                skippedProtectedCount++
                continue
            }

            for (child in children) {
                coroutineContext.ensureActive()

                if (isSymbolicLink(child)) {
                    skippedProtectedCount++
                    continue
                }

                val childCanonical = WhitelistMatcher.toCanonicalPath(child)
                if (childCanonical.isEmpty()) continue

                if (WhitelistMatcher.isWhitelisted(childCanonical, whitelistedPaths)) {
                    skippedProtectedCount++
                    continue
                }

                if (isTrashVaultDirectory(childCanonical) || isLockedCrossProfilePath(childCanonical, rootCanonical)) {
                    skippedProtectedCount++
                    continue
                }

                if (child.isDirectory) {
                    if (!child.canRead()) {
                        skippedProtectedCount++
                        continue
                    }
                    if (frame.depth < MAX_DEPTH) {
                        if (visitedDirs.add(childCanonical)) {
                            queue.addLast(WalkFrame(child, frame.depth + 1))
                        } else {
                            skippedProtectedCount++
                        }
                    } else {
                        skippedProtectedCount++
                    }
                } else if (child.isFile) {
                    if (!visitedFiles.add(childCanonical)) {
                        continue
                    }

                    val measured = DiskBlockStat.measureFile(child)
                    totalFiles++
                    totalDiskBytes += measured.allocatedBlockBytes
                    totalLogicalBytes += measured.logicalBytes
                    batchFiles++
                    batchBytes += measured.allocatedBlockBytes

                    val category = classifyCategory(childCanonical, rootCanonical)
                    val accumulator = categoryAccumulators.getValue(category)
                    accumulator.totalDiskBytes += measured.allocatedBlockBytes
                    accumulator.totalLogicalBytes += measured.logicalBytes
                    accumulator.fileCount++

                    val folderGroup = resolveTopFolderBucket(
                        fileCanonical = childCanonical,
                        rootCanonical = rootCanonical,
                        category = category,
                    )
                    if (folderGroup != null) {
                        val existing = accumulator.folders[folderGroup.first]
                        if (existing != null) {
                            existing.diskBytes += measured.allocatedBlockBytes
                            existing.logicalBytes += measured.logicalBytes
                            existing.fileCount++
                        } else {
                            accumulator.folders[folderGroup.first] = MutableFolderAccumulator(
                                canonicalPath = folderGroup.first,
                                displayName = folderGroup.second,
                                diskBytes = measured.allocatedBlockBytes,
                                logicalBytes = measured.logicalBytes,
                                fileCount = 1,
                            )
                        }
                    }

                    if (batchFiles >= ThermalThrottleMonitor.DEFAULT_BATCH_SIZE) {
                        val nowMs = nowMsProvider()
                        val deltaMs = (nowMs - lastEmitMs).coerceAtLeast(1L)
                        val throttle = throttlePolicyProvider()
                        val ema = emaCalculator.update(
                            deltaFiles = batchFiles,
                            deltaBytes = batchBytes,
                            deltaMs = deltaMs,
                            totalBytesProcessed = totalDiskBytes,
                            estimatedTotalBytes = estimatedVolumeUsedBytes,
                            totalElapsedMs = (nowMs - startMs).coerceAtLeast(0L),
                        )

                        if (nowMs - lastEmitMs >= PROGRESS_EMIT_INTERVAL_MS || batchFiles >= ThermalThrottleMonitor.DEFAULT_BATCH_SIZE) {
                            onProgress(
                                ScanProgressState(
                                    phase = ScanPhase.SCANNING,
                                    volumeId = volumeId,
                                    volumeLabel = volumeLabel,
                                    filesScanned = totalFiles,
                                    totalDiskBytes = totalDiskBytes,
                                    totalLogicalBytes = totalLogicalBytes,
                                    currentFolder = currentFolderDisplay,
                                    filesPerSecond = ema.filesPerSecond,
                                    estimatedRemainingSeconds = ema.estimatedRemainingSeconds,
                                    skippedProtectedCount = skippedProtectedCount,
                                    isThrottlingActive = throttle.isThrottlingActive,
                                ),
                            )
                            lastEmitMs = nowMs
                        }

                        batchFiles = 0
                        batchBytes = 0L

                        if (throttle.recommendedBatchDelayMs > 0L) {
                            delay(throttle.recommendedBatchDelayMs)
                        }
                    }
                }
            }
        }

        val endMs = nowMsProvider()
        val finalBreakdown = categoryAccumulators.entries
            .mapNotNull { (category, acc) ->
                if (acc.fileCount == 0 && acc.totalDiskBytes == 0L) {
                    null
                } else {
                    val sortedFolders = acc.folders.values
                        .sortedByDescending { it.diskBytes }
                        .take(15)
                        .map {
                            FolderBreakdownItem(
                                canonicalPath = it.canonicalPath,
                                displayName = it.displayName,
                                diskBytes = it.diskBytes,
                                logicalBytes = it.logicalBytes,
                                fileCount = it.fileCount,
                            )
                        }
                    CategoryBreakdown(
                        category = category,
                        totalDiskBytes = acc.totalDiskBytes,
                        totalLogicalBytes = acc.totalLogicalBytes,
                        fileCount = acc.fileCount,
                        topFolders = sortedFolders,
                    )
                }
            }
            .sortedByDescending { it.totalDiskBytes }

        SpaceAuditResult(
            volumeId = volumeId,
            volumeLabel = volumeLabel,
            totalFiles = totalFiles,
            totalDiskBytes = totalDiskBytes,
            totalLogicalBytes = totalLogicalBytes,
            skippedProtectedCount = skippedProtectedCount,
            durationMs = (endMs - startMs).coerceAtLeast(0L),
            categories = finalBreakdown,
            completedAtEpochMs = endMs,
        )
    }

    data class TraversalStats(
        val scannedFilesCount: Int,
        val skippedProtectedCount: Int,
        val durationMs: Long,
        val completedAtEpochMs: Long,
    )

    interface WalkVisitor {
        suspend fun onDirectoryEntered(
            directory: File,
            canonicalPath: String,
            parentCanonical: String?,
            depth: Int,
        ) {}

        suspend fun onDirectoryHasProtectedChild(dirCanonical: String) {}

        suspend fun onFileVisited(
            file: File,
            canonicalPath: String,
            parentDirCanonical: String,
            measured: com.massbim.massvoid.core.util.DiskBlockMeasurement,
        )
    }

    suspend fun traverseVolume(
        rootDirectory: File,
        whitelistedPaths: Set<String>,
        visitedDirs: MutableSet<String> = HashSet(),
        visitedFiles: MutableSet<String> = HashSet(),
        throttlePolicyProvider: () -> ThrottlePolicySnapshot = {
            ThrottlePolicySnapshot(ThermalLevel.NORMAL, isPowerSaveMode = false, recommendedBatchDelayMs = 0L)
        },
        nowMsProvider: () -> Long = { System.currentTimeMillis() },
        visitor: WalkVisitor,
    ): TraversalStats = withContext(Dispatchers.IO) {
        val startMs = nowMsProvider()
        val rootCanonical = WhitelistMatcher.toCanonicalPath(rootDirectory)

        if (!rootDirectory.exists() || !rootDirectory.isDirectory || !rootDirectory.canRead()) {
            val endMs = nowMsProvider()
            return@withContext TraversalStats(
                scannedFilesCount = 0,
                skippedProtectedCount = if (rootDirectory.exists()) 1 else 0,
                durationMs = (endMs - startMs).coerceAtLeast(0L),
                completedAtEpochMs = endMs,
            )
        }

        val queue = ArrayDeque<WalkFrame>()
        var totalFiles = 0
        var skippedProtectedCount = 0
        var batchFiles = 0

        if (!WhitelistMatcher.isWhitelisted(rootCanonical, whitelistedPaths) &&
            !isTrashVaultDirectory(rootCanonical) &&
            !isSymbolicLink(rootDirectory)
        ) {
            if (visitedDirs.add(rootCanonical)) {
                queue.addLast(WalkFrame(rootDirectory, depth = 0))
                visitor.onDirectoryEntered(
                    directory = rootDirectory,
                    canonicalPath = rootCanonical,
                    parentCanonical = null,
                    depth = 0,
                )
            }
        } else {
            skippedProtectedCount++
        }

        while (queue.isNotEmpty()) {
            coroutineContext.ensureActive()
            val frame = queue.removeFirst()
            val dir = frame.directory
            val dirCanonical = WhitelistMatcher.toCanonicalPath(dir)

            val children = runCatching { dir.listFiles() }.getOrNull()
            if (children == null) {
                skippedProtectedCount++
                visitor.onDirectoryHasProtectedChild(dirCanonical)
                continue
            }

            for (child in children) {
                coroutineContext.ensureActive()

                if (isSymbolicLink(child)) {
                    skippedProtectedCount++
                    visitor.onDirectoryHasProtectedChild(dirCanonical)
                    continue
                }

                val childCanonical = WhitelistMatcher.toCanonicalPath(child)
                if (childCanonical.isEmpty()) continue

                if (WhitelistMatcher.isWhitelisted(childCanonical, whitelistedPaths) ||
                    isTrashVaultDirectory(childCanonical) ||
                    isLockedCrossProfilePath(childCanonical, rootCanonical)
                ) {
                    skippedProtectedCount++
                    visitor.onDirectoryHasProtectedChild(dirCanonical)
                    continue
                }

                if (child.isDirectory) {
                    if (!child.canRead()) {
                        skippedProtectedCount++
                        visitor.onDirectoryHasProtectedChild(dirCanonical)
                        continue
                    }
                    if (frame.depth < MAX_DEPTH) {
                        if (visitedDirs.add(childCanonical)) {
                            queue.addLast(WalkFrame(child, frame.depth + 1))
                            visitor.onDirectoryEntered(
                                directory = child,
                                canonicalPath = childCanonical,
                                parentCanonical = dirCanonical,
                                depth = frame.depth + 1,
                            )
                        } else {
                            skippedProtectedCount++
                            visitor.onDirectoryHasProtectedChild(dirCanonical)
                        }
                    } else {
                        skippedProtectedCount++
                        visitor.onDirectoryHasProtectedChild(dirCanonical)
                    }
                } else if (child.isFile) {
                    if (!visitedFiles.add(childCanonical)) {
                        continue
                    }

                    val measured = DiskBlockStat.measureFile(child)
                    totalFiles++
                    batchFiles++

                    visitor.onFileVisited(
                        file = child,
                        canonicalPath = childCanonical,
                        parentDirCanonical = dirCanonical,
                        measured = measured,
                    )

                    if (batchFiles >= ThermalThrottleMonitor.DEFAULT_BATCH_SIZE) {
                        batchFiles = 0
                        val throttle = throttlePolicyProvider()
                        if (throttle.recommendedBatchDelayMs > 0L) {
                            delay(throttle.recommendedBatchDelayMs)
                        }
                    }
                }
            }
        }

        val endMs = nowMsProvider()
        TraversalStats(
            scannedFilesCount = totalFiles,
            skippedProtectedCount = skippedProtectedCount,
            durationMs = (endMs - startMs).coerceAtLeast(0L),
            completedAtEpochMs = endMs,
        )
    }

    internal fun isSymbolicLink(file: File): Boolean {
        val osSymlink = runCatching {
            val lstat = Os.lstat(file.absolutePath)
            OsConstants.S_ISLNK(lstat.st_mode)
        }.getOrNull()
        if (osSymlink != null) {
            return osSymlink
        }
        return runCatching {
            java.nio.file.Files.isSymbolicLink(file.toPath())
        }.getOrDefault(false)
    }

    internal fun isLockedCrossProfilePath(candidateCanonical: String, rootCanonical: String): Boolean {
        if (candidateCanonical == rootCanonical) return false
        val lower = candidateCanonical.lowercase(Locale.ROOT)
        return SECONDARY_EMULATED_PROFILE_REGEX.containsMatchIn(lower) ||
            SECONDARY_USER_DATA_REGEX.containsMatchIn(lower)
    }

    private fun isTrashVaultDirectory(candidateCanonical: String): Boolean {
        val name = WhitelistMatcher.extractFolderDisplayName(candidateCanonical).lowercase(Locale.ROOT)
        return name == ".massvoid_trash"
    }

    internal fun classifyCategory(fileCanonical: String, rootCanonical: String): SpaceCategory {
        val relative = relativePathLowerRoot(fileCanonical, rootCanonical)
        return when {
            relative.startsWith("dcim/") || relative.startsWith("pictures/") -> SpaceCategory.DCIM
            relative.startsWith("download/") -> SpaceCategory.DOWNLOAD
            relative.startsWith("documents/") -> SpaceCategory.DOCUMENTS
            relative.startsWith("android/media/") ||
                relative.startsWith("whatsapp/") ||
                relative.startsWith("whatsapp business/") ||
                relative.startsWith("telegram/") -> SpaceCategory.MESSENGER_MEDIA
            else -> SpaceCategory.OTHER
        }
    }

    private fun resolveTopFolderBucket(
        fileCanonical: String,
        rootCanonical: String,
        category: SpaceCategory,
    ): Pair<String, String>? {
        val relativeRaw = fileCanonical.removePrefix(rootCanonical).trimStart(File.separatorChar)
        if (relativeRaw.isEmpty() || !relativeRaw.contains(File.separatorChar)) {
            return null
        }
        val segments = relativeRaw.split(File.separatorChar).filter { it.isNotEmpty() }
        if (segments.size < 2) return null

        val bucketSegmentsCount = when (category) {
            SpaceCategory.MESSENGER_MEDIA -> {
                if (segments[0].equals("Android", ignoreCase = true) &&
                    segments.size >= 3 &&
                    segments[1].equals("media", ignoreCase = true)
                ) {
                    3
                } else if (segments.size >= 3) {
                    2
                } else {
                    1
                }
            }
            SpaceCategory.DCIM,
            SpaceCategory.DOWNLOAD,
            SpaceCategory.DOCUMENTS -> {
                if (segments.size >= 3) 2 else 1
            }
            SpaceCategory.OTHER -> 1
        }

        val taken = segments.take(bucketSegmentsCount)
        val folderPath = "$rootCanonical${File.separator}${taken.joinToString(File.separator)}"
        val displayName = taken.last()
        return folderPath to displayName
    }

    private fun relativePathLowerRoot(fileCanonical: String, rootCanonical: String): String {
        val raw = if (fileCanonical.startsWith(rootCanonical)) {
            fileCanonical.removePrefix(rootCanonical).trimStart(File.separatorChar)
        } else {
            fileCanonical.trimStart(File.separatorChar)
        }
        return raw.lowercase(Locale.ROOT)
    }
}
