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

    private const val POSIX_BLOCK_SIZE_BYTES = 512L

    private data class WalkFrame(
        val directory: File,
        val depth: Int,
        val canonicalPath: String,
    )

    private data class EntryStat(
        val isSymlink: Boolean,
        val isDirectory: Boolean,
        val isFile: Boolean,
        val logicalBytes: Long,
        val allocatedBlockBytes: Long,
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
        val rootStat = lstatEntry(rootDirectory)

        if (rootStat == null || !rootStat.isDirectory || rootStat.isSymlink) {
            return@withContext SpaceAuditResult(
                volumeId = volumeId,
                volumeLabel = volumeLabel,
                totalFiles = 0,
                totalDiskBytes = 0L,
                totalLogicalBytes = 0L,
                skippedProtectedCount = if (rootStat != null) 1 else 0,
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
            queue.addLast(WalkFrame(rootDirectory, depth = 0, canonicalPath = rootCanonical))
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
            val dirCanonical = frame.canonicalPath
            currentFolderDisplay = WhitelistMatcher.formatConcisePath(dirCanonical)

            val children = runCatching { dir.listFiles() }.getOrNull()
            if (children == null) {
                skippedProtectedCount++
                continue
            }

            for (child in children) {
                coroutineContext.ensureActive()

                val entryStat = lstatEntry(child) ?: continue
                if (entryStat.isSymlink) {
                    skippedProtectedCount++
                    continue
                }

                val childCanonical = if (entryStat.isDirectory) {
                    WhitelistMatcher.toCanonicalPath(child)
                } else {
                    composeChildCanonical(dirCanonical, child.name)
                }
                if (childCanonical.isEmpty()) continue

                if (WhitelistMatcher.isWhitelisted(childCanonical, whitelistedPaths)) {
                    skippedProtectedCount++
                    continue
                }

                if (isTrashVaultDirectory(childCanonical) || isLockedCrossProfilePath(childCanonical, rootCanonical)) {
                    skippedProtectedCount++
                    continue
                }

                if (entryStat.isDirectory) {
                    if (frame.depth < MAX_DEPTH) {
                        if (visitedDirs.add(childCanonical)) {
                            queue.addLast(WalkFrame(child, frame.depth + 1, childCanonical))
                        } else {
                            skippedProtectedCount++
                        }
                    } else {
                        skippedProtectedCount++
                    }
                } else if (entryStat.isFile) {
                    if (!visitedFiles.add(childCanonical)) {
                        continue
                    }

                    val measuredAllocated = entryStat.allocatedBlockBytes
                    val measuredLogical = entryStat.logicalBytes
                    totalFiles++
                    totalDiskBytes += measuredAllocated
                    totalLogicalBytes += measuredLogical
                    batchFiles++
                    batchBytes += measuredAllocated

                    val category = classifyCategory(childCanonical, rootCanonical)
                    val accumulator = categoryAccumulators.getValue(category)
                    accumulator.totalDiskBytes += measuredAllocated
                    accumulator.totalLogicalBytes += measuredLogical
                    accumulator.fileCount++

                    val folderGroup = resolveTopFolderBucket(
                        fileCanonical = childCanonical,
                        rootCanonical = rootCanonical,
                        category = category,
                    )
                    if (folderGroup != null) {
                        val existing = accumulator.folders[folderGroup.first]
                        if (existing != null) {
                            existing.diskBytes += measuredAllocated
                            existing.logicalBytes += measuredLogical
                            existing.fileCount++
                        } else {
                            accumulator.folders[folderGroup.first] = MutableFolderAccumulator(
                                canonicalPath = folderGroup.first,
                                displayName = folderGroup.second,
                                diskBytes = measuredAllocated,
                                logicalBytes = measuredLogical,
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

                        if (nowMs - lastEmitMs >= PROGRESS_EMIT_INTERVAL_MS || totalFiles == batchFiles) {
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
        val rootStat = lstatEntry(rootDirectory)

        if (rootStat == null || !rootStat.isDirectory) {
            val endMs = nowMsProvider()
            return@withContext TraversalStats(
                scannedFilesCount = 0,
                skippedProtectedCount = if (rootStat != null) 1 else 0,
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
            !rootStat.isSymlink
        ) {
            if (visitedDirs.add(rootCanonical)) {
                queue.addLast(WalkFrame(rootDirectory, depth = 0, canonicalPath = rootCanonical))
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
            val dirCanonical = frame.canonicalPath

            val children = runCatching { dir.listFiles() }.getOrNull()
            if (children == null) {
                skippedProtectedCount++
                visitor.onDirectoryHasProtectedChild(dirCanonical)
                continue
            }

            for (child in children) {
                coroutineContext.ensureActive()

                val entryStat = lstatEntry(child) ?: continue
                if (entryStat.isSymlink) {
                    skippedProtectedCount++
                    visitor.onDirectoryHasProtectedChild(dirCanonical)
                    continue
                }

                val childCanonical = if (entryStat.isDirectory) {
                    WhitelistMatcher.toCanonicalPath(child)
                } else {
                    composeChildCanonical(dirCanonical, child.name)
                }
                if (childCanonical.isEmpty()) continue

                if (WhitelistMatcher.isWhitelisted(childCanonical, whitelistedPaths) ||
                    isTrashVaultDirectory(childCanonical) ||
                    isLockedCrossProfilePath(childCanonical, rootCanonical)
                ) {
                    skippedProtectedCount++
                    visitor.onDirectoryHasProtectedChild(dirCanonical)
                    continue
                }

                if (entryStat.isDirectory) {
                    if (frame.depth < MAX_DEPTH) {
                        if (visitedDirs.add(childCanonical)) {
                            queue.addLast(WalkFrame(child, frame.depth + 1, childCanonical))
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
                } else if (entryStat.isFile) {
                    if (!visitedFiles.add(childCanonical)) {
                        continue
                    }

                    val measured = com.massbim.massvoid.core.util.DiskBlockMeasurement(
                        logicalBytes = entryStat.logicalBytes,
                        allocatedBlockBytes = entryStat.allocatedBlockBytes,
                        fileCount = 1,
                    )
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

    private fun lstatEntry(file: File): EntryStat? {
        val osStat = runCatching {
            val lstat = Os.lstat(file.absolutePath)
            val isSymlink = OsConstants.S_ISLNK(lstat.st_mode)
            val isDir = OsConstants.S_ISDIR(lstat.st_mode)
            val isReg = OsConstants.S_ISREG(lstat.st_mode)
            EntryStat(
                isSymlink = isSymlink,
                isDirectory = isDir,
                isFile = isReg,
                logicalBytes = if (isReg) lstat.st_size.coerceAtLeast(0L) else 0L,
                allocatedBlockBytes = if (isReg) (lstat.st_blocks * POSIX_BLOCK_SIZE_BYTES).coerceAtLeast(0L) else 0L,
            )
        }.getOrNull()
        if (osStat != null) {
            return osStat
        }

        val isSymlinkFallback = runCatching {
            java.nio.file.Files.isSymbolicLink(file.toPath())
        }.getOrDefault(false)
        if (isSymlinkFallback) {
            return EntryStat(
                isSymlink = true,
                isDirectory = false,
                isFile = false,
                logicalBytes = 0L,
                allocatedBlockBytes = 0L,
            )
        }
        if (!file.exists()) return null
        val isDir = file.isDirectory
        val isReg = !isDir && file.isFile
        val measured = if (isReg) DiskBlockStat.measureFile(file) else null
        return EntryStat(
            isSymlink = false,
            isDirectory = isDir,
            isFile = isReg,
            logicalBytes = measured?.logicalBytes ?: 0L,
            allocatedBlockBytes = measured?.allocatedBlockBytes ?: 0L,
        )
    }

    private fun composeChildCanonical(dirCanonical: String, childName: String): String {
        if (dirCanonical.isEmpty() || childName.isEmpty()) return ""
        return if (dirCanonical == "/") {
            WhitelistMatcher.normalizePath("/$childName")
        } else {
            WhitelistMatcher.normalizePath("$dirCanonical/$childName")
        }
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
