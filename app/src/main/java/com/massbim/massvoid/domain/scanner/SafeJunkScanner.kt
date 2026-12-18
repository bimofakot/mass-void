package com.massbim.massvoid.domain.scanner

import com.massbim.massvoid.core.util.DiskBlockMeasurement
import com.massbim.massvoid.core.util.DiskBlockStat
import com.massbim.massvoid.domain.WhitelistMatcher
import java.io.File
import java.util.Locale

/**
 * Mesin pemindai sampah aman & Zona Tinjau Dulu terintegrasi dengan NonRecursiveFileWalker.
 * Menjaga WhitelistMatcher, anti-double counting (canonicalPath unik), dan blok disk DiskBlockStat.
 */
object SafeJunkScanner {

    const val TEMP_FILE_GRACE_PERIOD_MS: Long = 600_000L // 10 menit
    private const val DAY_MS: Long = 86_400_000L

    private val TEMP_EXTENSIONS: Set<String> = setOf(
        "tmp", "temp", "log", "bak", "crdownload", "part",
    )

    private val MEDIA_AUDITOR_FOLDERS: Set<String> = setOf(
        "dcim", "pictures", "music", "download", "movies",
    )

    private val PROTECTED_SYSTEM_RELATIVE_PATHS: Set<String> = setOf(
        "",
        "android",
        "android/data",
        "android/media",
        "android/obb",
        "dcim",
        "dcim/camera",
        "pictures",
        "music",
        "movies",
        "download",
        "documents",
        "alarms",
        "notifications",
        "ringtones",
        "podcasts",
        "audiobooks",
        "recordings",
        "lost.dir",
        ".massvoid_trash",
        "whatsapp",
        "whatsapp business",
        "telegram",
    )

    private val TRASHED_EXPIRY_REGEX = Regex("^\\.trashed-(\\d+)-.+$")

    private class DirectoryNode(
        val file: File,
        val canonicalPath: String,
        val parentCanonical: String?,
        val depth: Int,
        var directFileCount: Int = 0,
        var hasProtectedOrSkippedChild: Boolean = false,
        val childDirs: MutableList<String> = mutableListOf(),
    )

    fun isTempExtension(extensionLower: String): Boolean {
        return extensionLower.lowercase(Locale.ROOT) in TEMP_EXTENSIONS
    }

    /**
     * Validasi ulang berkas/folder tepat sebelum eksekusi pembersihan agar file yang berubah
     * atau baru dimodifikasi tidak ikut terhapus.
     */
    fun isStillValidForCleanup(
        file: File,
        expectedSize: Long,
        expectedLastModified: Long,
        nowMs: Long = System.currentTimeMillis(),
        allowNonEmptyDirectory: Boolean = false,
    ): Boolean {
        if (!file.exists()) return false
        if (NonRecursiveFileWalker.isSymbolicLink(file)) return false

        if (file.isDirectory) {
            val currentModified = file.lastModified()
            if (currentModified != expectedLastModified) return false
            if (allowNonEmptyDirectory) return true
            val children = runCatching { file.listFiles() }.getOrNull() ?: return false
            return children.isEmpty()
        }

        if (!file.isFile) return false
        val currentSize = file.length()
        val currentModified = file.lastModified()
        if (currentSize != expectedSize || currentModified != expectedLastModified) {
            return false
        }

        val ext = MediaTypeClassifier.extractExtensionLower(file.name)
        if (isTempExtension(ext)) {
            val ageMs = nowMs - currentModified
            if (ageMs < TEMP_FILE_GRACE_PERIOD_MS) {
                return false
            }
        }
        return true
    }

    suspend fun scanSafeJunk(
        rootDirectory: File,
        volumeLabel: String,
        whitelistedPaths: Set<String>,
        throttlePolicyProvider: () -> ThrottlePolicySnapshot = {
            ThrottlePolicySnapshot(ThermalLevel.NORMAL, isPowerSaveMode = false, recommendedBatchDelayMs = 0L)
        },
        nowMsProvider: () -> Long = { System.currentTimeMillis() },
    ): ExploreScanResult {
        return scanInternal(
            rootDirectory = rootDirectory,
            volumeLabel = volumeLabel,
            whitelistedPaths = whitelistedPaths,
            targetCategory = ExploreToolCategory.SAFE_JUNK,
            largeOldConfig = LargeOldFilterConfig(),
            throttlePolicyProvider = throttlePolicyProvider,
            nowMsProvider = nowMsProvider,
        )
    }

    suspend fun scanLargeAndOldFiles(
        rootDirectory: File,
        volumeLabel: String,
        whitelistedPaths: Set<String>,
        config: LargeOldFilterConfig = LargeOldFilterConfig(),
        throttlePolicyProvider: () -> ThrottlePolicySnapshot = {
            ThrottlePolicySnapshot(ThermalLevel.NORMAL, isPowerSaveMode = false, recommendedBatchDelayMs = 0L)
        },
        nowMsProvider: () -> Long = { System.currentTimeMillis() },
    ): ExploreScanResult {
        return scanInternal(
            rootDirectory = rootDirectory,
            volumeLabel = volumeLabel,
            whitelistedPaths = whitelistedPaths,
            targetCategory = ExploreToolCategory.LARGE_OLD_FILES,
            largeOldConfig = config,
            throttlePolicyProvider = throttlePolicyProvider,
            nowMsProvider = nowMsProvider,
        )
    }

    suspend fun scanNomediaAuditor(
        rootDirectory: File,
        volumeLabel: String,
        whitelistedPaths: Set<String>,
        throttlePolicyProvider: () -> ThrottlePolicySnapshot = {
            ThrottlePolicySnapshot(ThermalLevel.NORMAL, isPowerSaveMode = false, recommendedBatchDelayMs = 0L)
        },
        nowMsProvider: () -> Long = { System.currentTimeMillis() },
    ): ExploreScanResult {
        return scanInternal(
            rootDirectory = rootDirectory,
            volumeLabel = volumeLabel,
            whitelistedPaths = whitelistedPaths,
            targetCategory = ExploreToolCategory.NOMEDIA_AUDITOR,
            largeOldConfig = LargeOldFilterConfig(),
            throttlePolicyProvider = throttlePolicyProvider,
            nowMsProvider = nowMsProvider,
        )
    }

    suspend fun scanCategory(
        category: ExploreToolCategory,
        rootDirectory: File,
        volumeLabel: String,
        whitelistedPaths: Set<String>,
        largeOldConfig: LargeOldFilterConfig = LargeOldFilterConfig(),
        throttlePolicyProvider: () -> ThrottlePolicySnapshot = {
            ThrottlePolicySnapshot(ThermalLevel.NORMAL, isPowerSaveMode = false, recommendedBatchDelayMs = 0L)
        },
        nowMsProvider: () -> Long = { System.currentTimeMillis() },
    ): ExploreScanResult {
        return when (category) {
            ExploreToolCategory.SAFE_JUNK -> scanSafeJunk(
                rootDirectory = rootDirectory,
                volumeLabel = volumeLabel,
                whitelistedPaths = whitelistedPaths,
                throttlePolicyProvider = throttlePolicyProvider,
                nowMsProvider = nowMsProvider,
            )
            ExploreToolCategory.LARGE_OLD_FILES -> scanLargeAndOldFiles(
                rootDirectory = rootDirectory,
                volumeLabel = volumeLabel,
                whitelistedPaths = whitelistedPaths,
                config = largeOldConfig,
                throttlePolicyProvider = throttlePolicyProvider,
                nowMsProvider = nowMsProvider,
            )
            ExploreToolCategory.NOMEDIA_AUDITOR -> scanNomediaAuditor(
                rootDirectory = rootDirectory,
                volumeLabel = volumeLabel,
                whitelistedPaths = whitelistedPaths,
                throttlePolicyProvider = throttlePolicyProvider,
                nowMsProvider = nowMsProvider,
            )
            ExploreToolCategory.MESSENGER_CLEANER -> MessengerCleanerAnalyzer.analyze(
                rootDirectory = rootDirectory,
                volumeLabel = volumeLabel,
                whitelistedPaths = whitelistedPaths,
                throttlePolicyProvider = throttlePolicyProvider,
                nowMsProvider = nowMsProvider,
            )
            ExploreToolCategory.ALL -> {
                val safeAndReview = scanInternal(
                    rootDirectory = rootDirectory,
                    volumeLabel = volumeLabel,
                    whitelistedPaths = whitelistedPaths,
                    targetCategory = ExploreToolCategory.ALL,
                    largeOldConfig = largeOldConfig,
                    throttlePolicyProvider = throttlePolicyProvider,
                    nowMsProvider = nowMsProvider,
                )
                val messenger = MessengerCleanerAnalyzer.analyze(
                    rootDirectory = rootDirectory,
                    volumeLabel = volumeLabel,
                    whitelistedPaths = whitelistedPaths,
                    throttlePolicyProvider = throttlePolicyProvider,
                    nowMsProvider = nowMsProvider,
                )
                val mergedByPath = LinkedHashMap<String, ScanFindingItem>()
                for (item in messenger.items) {
                    mergedByPath[item.canonicalPath] = item
                }
                for (item in safeAndReview.items) {
                    if (!mergedByPath.containsKey(item.canonicalPath)) {
                        mergedByPath[item.canonicalPath] = item
                    }
                }
                val combinedItems = mergedByPath.values.sortedWith(
                    compareBy<ScanFindingItem> { it.zone.ordinal }.thenByDescending { it.diskBytes },
                )
                ExploreScanResult(
                    toolCategory = ExploreToolCategory.ALL,
                    volumeLabel = volumeLabel,
                    items = combinedItems,
                    scannedFilesCount = safeAndReview.scannedFilesCount,
                    skippedProtectedCount = safeAndReview.skippedProtectedCount + messenger.skippedProtectedCount,
                    durationMs = safeAndReview.durationMs + messenger.durationMs,
                    completedAtEpochMs = messenger.completedAtEpochMs.coerceAtLeast(safeAndReview.completedAtEpochMs),
                )
            }
            ExploreToolCategory.DUPLICATE_FILES,
            ExploreToolCategory.SIMILAR_BLURRY_PHOTOS,
            ExploreToolCategory.SMART_APK_MANAGER,
            ExploreToolCategory.SCREENSHOT_MANAGER,
            ExploreToolCategory.CORPSE_FINDER,
            ExploreToolCategory.SWIPE_DECLUTTER,
            ExploreToolCategory.MEDIA_SQUEEZER,
            ExploreToolCategory.APP_CONTROL,
            ExploreToolCategory.APP_CACHE_CLEANER -> {
                if (category == ExploreToolCategory.SCREENSHOT_MANAGER) {
                    ScreenshotManagerAnalyzer.analyze(
                        rootDirectory = rootDirectory,
                        volumeLabel = volumeLabel,
                        whitelistedPaths = whitelistedPaths,
                        throttlePolicyProvider = throttlePolicyProvider,
                        nowMsProvider = nowMsProvider,
                    )
                } else {
                    ExploreScanResult(
                        toolCategory = category,
                        volumeLabel = volumeLabel,
                        items = emptyList(),
                        scannedFilesCount = 0,
                        skippedProtectedCount = 0,
                        durationMs = 0L,
                        completedAtEpochMs = nowMsProvider(),
                    )
                }
            }
        }
    }

    private suspend fun scanInternal(
        rootDirectory: File,
        volumeLabel: String,
        whitelistedPaths: Set<String>,
        targetCategory: ExploreToolCategory,
        largeOldConfig: LargeOldFilterConfig,
        throttlePolicyProvider: () -> ThrottlePolicySnapshot,
        nowMsProvider: () -> Long,
    ): ExploreScanResult {
        val rootCanonical = WhitelistMatcher.toCanonicalPath(rootDirectory)
        val findings = ArrayList<ScanFindingItem>()
        val directoryNodes = HashMap<String, DirectoryNode>()
        val scanNowMs = nowMsProvider()

        val includeSafeJunk = targetCategory == ExploreToolCategory.SAFE_JUNK || targetCategory == ExploreToolCategory.ALL
        val includeLargeOld = targetCategory == ExploreToolCategory.LARGE_OLD_FILES || targetCategory == ExploreToolCategory.ALL
        val includeNomedia = targetCategory == ExploreToolCategory.NOMEDIA_AUDITOR || targetCategory == ExploreToolCategory.ALL

        val stats = NonRecursiveFileWalker.traverseVolume(
            rootDirectory = rootDirectory,
            whitelistedPaths = whitelistedPaths,
            throttlePolicyProvider = throttlePolicyProvider,
            nowMsProvider = nowMsProvider,
            visitor = object : NonRecursiveFileWalker.WalkVisitor {
                override suspend fun onDirectoryEntered(
                    directory: File,
                    canonicalPath: String,
                    parentCanonical: String?,
                    depth: Int,
                ) {
                    val node = DirectoryNode(
                        file = directory,
                        canonicalPath = canonicalPath,
                        parentCanonical = parentCanonical,
                        depth = depth,
                    )
                    directoryNodes[canonicalPath] = node
                    if (parentCanonical != null) {
                        directoryNodes[parentCanonical]?.childDirs?.add(canonicalPath)
                    }
                }

                override suspend fun onDirectoryHasProtectedChild(dirCanonical: String) {
                    directoryNodes[dirCanonical]?.hasProtectedOrSkippedChild = true
                }

                override suspend fun onFileVisited(
                    file: File,
                    canonicalPath: String,
                    parentDirCanonical: String,
                    measured: DiskBlockMeasurement,
                ) {
                    directoryNodes[parentDirCanonical]?.let { parentNode ->
                        parentNode.directFileCount++
                    }

                    val name = file.name
                    val nameLower = name.lowercase(Locale.ROOT)
                    val extLower = MediaTypeClassifier.extractExtensionLower(name)
                    val lastModified = file.lastModified()
                    val relativePath = relativePathLowerRoot(canonicalPath, rootCanonical)
                    val isNomedia = nameLower == ".nomedia"

                    if (includeNomedia && isNomedia) {
                        val topMediaFolder = extractAuditedMediaFolderName(relativePath)
                        if (topMediaFolder != null) {
                            findings.add(
                                ScanFindingItem(
                                    id = canonicalPath,
                                    name = name,
                                    canonicalPath = canonicalPath,
                                    parentFolderPath = parentDirCanonical,
                                    diskBytes = measured.allocatedBlockBytes,
                                    logicalBytes = measured.logicalBytes,
                                    lastModifiedEpochMs = lastModified,
                                    isDirectory = false,
                                    zone = ScanZone.REVIEW,
                                    toolCategory = ExploreToolCategory.NOMEDIA_AUDITOR,
                                    kind = JunkFindingKind.NOMEDIA_MARKER,
                                    previewType = PreviewMediaType.OTHER,
                                    extensionLower = extLower,
                                    warningReason = "File .nomedia di folder $topMediaFolder menyembunyikan foto, video, atau audio dari Galeri.",
                                    isDefaultChecked = false,
                                ),
                            )
                        }
                    }

                    var matchedSafeJunk = false
                    if (includeSafeJunk && !isNomedia) {
                        val safeItem = classifySafeJunkFile(
                            file = file,
                            canonicalPath = canonicalPath,
                            parentDirCanonical = parentDirCanonical,
                            relativePathLower = relativePath,
                            nameLower = nameLower,
                            extLower = extLower,
                            lastModified = lastModified,
                            measured = measured,
                            nowMs = scanNowMs,
                        )
                        if (safeItem != null) {
                            findings.add(safeItem)
                            matchedSafeJunk = true
                        }
                    }

                    if (includeLargeOld && !matchedSafeJunk && !isNomedia) {
                        val minOldAgeMs = largeOldConfig.minOldAgeDays.coerceAtLeast(1).toLong() * DAY_MS
                        val isLarge = measured.logicalBytes >= largeOldConfig.minLargeSizeBytes
                        val isOld = lastModified > 0L && (scanNowMs - lastModified) >= minOldAgeMs
                        if (isLarge || isOld) {
                            val ageDays = if (lastModified > 0L && scanNowMs > lastModified) {
                                ((scanNowMs - lastModified) / DAY_MS).toInt()
                            } else {
                                0
                            }
                            val reason = when {
                                isLarge && isOld -> "Ukuran besar & tidak dimodifikasi selama $ageDays hari."
                                isLarge -> "File berukuran besar yang memakai banyak ruang penyimpanan."
                                else -> "File lama tidak dimodifikasi selama $ageDays hari."
                            }
                            findings.add(
                                ScanFindingItem(
                                    id = canonicalPath,
                                    name = name,
                                    canonicalPath = canonicalPath,
                                    parentFolderPath = parentDirCanonical,
                                    diskBytes = measured.allocatedBlockBytes,
                                    logicalBytes = measured.logicalBytes,
                                    lastModifiedEpochMs = lastModified,
                                    isDirectory = false,
                                    zone = ScanZone.REVIEW,
                                    toolCategory = ExploreToolCategory.LARGE_OLD_FILES,
                                    kind = JunkFindingKind.LARGE_OR_OLD_FILE,
                                    previewType = MediaTypeClassifier.classifyPreviewType(name, isDirectory = false),
                                    extensionLower = extLower,
                                    warningReason = reason,
                                    isDefaultChecked = false,
                                ),
                            )
                        }
                    }
                }
            },
        )

        if (includeSafeJunk) {
            val emptyFolderFindings = detectBottomUpEmptyFolders(
                directoryNodes = directoryNodes,
                rootCanonical = rootCanonical,
                whitelistedPaths = whitelistedPaths,
            )
            findings.addAll(emptyFolderFindings)
        }

        val sortedFindings = findings.sortedWith(
            compareBy<ScanFindingItem> { it.zone.ordinal }.thenByDescending { it.diskBytes },
        )

        return ExploreScanResult(
            toolCategory = targetCategory,
            volumeLabel = volumeLabel,
            items = sortedFindings,
            scannedFilesCount = stats.scannedFilesCount,
            skippedProtectedCount = stats.skippedProtectedCount,
            durationMs = stats.durationMs,
            completedAtEpochMs = stats.completedAtEpochMs,
        )
    }

    private fun classifySafeJunkFile(
        file: File,
        canonicalPath: String,
        parentDirCanonical: String,
        relativePathLower: String,
        nameLower: String,
        extLower: String,
        lastModified: Long,
        measured: DiskBlockMeasurement,
        nowMs: Long,
    ): ScanFindingItem? {
        val segments = relativePathLower.split('/').filter { it.isNotEmpty() }

        // 1. Residu .trashed-* yatim/usang di luar folder Trash aktif
        if (nameLower.startsWith(".trashed-") && !isInsideActiveTrashFolder(segments)) {
            if (!isActiveUnexpiredTrashedFile(nameLower, nowMs)) {
                return ScanFindingItem(
                    id = canonicalPath,
                    name = file.name,
                    canonicalPath = canonicalPath,
                    parentFolderPath = parentDirCanonical,
                    diskBytes = measured.allocatedBlockBytes,
                    logicalBytes = measured.logicalBytes,
                    lastModifiedEpochMs = lastModified,
                    isDirectory = false,
                    zone = ScanZone.SAFE,
                    toolCategory = ExploreToolCategory.SAFE_JUNK,
                    kind = JunkFindingKind.ORPHAN_TRASHED,
                    previewType = MediaTypeClassifier.classifyPreviewType(file.name, isDirectory = false),
                    extensionLower = extLower,
                    warningReason = "Sisa file .trashed-* yatim/usang di luar brankas Trash aktif.",
                    isDefaultChecked = true,
                )
            }
            return null
        }

        // 2. Thumbnails (.thumbnails)
        val inThumbnailsFolder = segments.dropLast(1).any { it == ".thumbnails" }
        if (inThumbnailsFolder) {
            return ScanFindingItem(
                id = canonicalPath,
                name = file.name,
                canonicalPath = canonicalPath,
                parentFolderPath = parentDirCanonical,
                diskBytes = measured.allocatedBlockBytes,
                logicalBytes = measured.logicalBytes,
                lastModifiedEpochMs = lastModified,
                isDirectory = false,
                zone = ScanZone.SAFE,
                toolCategory = ExploreToolCategory.SAFE_JUNK,
                kind = JunkFindingKind.THUMBNAIL_CACHE,
                previewType = MediaTypeClassifier.classifyPreviewType(file.name, isDirectory = false),
                extensionLower = extLower,
                warningReason = "Cache pratinjau gambar (.thumbnails) yang dapat dibuat ulang otomatis.",
                isDefaultChecked = true,
            )
        }

        // 3. File Sementara (.tmp, .temp, .log, .bak, .crdownload, .part) dengan masa tenggang 10 menit
        if (isTempExtension(extLower)) {
            val ageMs = nowMs - lastModified
            if (ageMs < TEMP_FILE_GRACE_PERIOD_MS) {
                // Masa tenggang wajib 10 menit: lewati agar proses unduhan/aplikasi aktif aman
                return null
            }
            return ScanFindingItem(
                id = canonicalPath,
                name = file.name,
                canonicalPath = canonicalPath,
                parentFolderPath = parentDirCanonical,
                diskBytes = measured.allocatedBlockBytes,
                logicalBytes = measured.logicalBytes,
                lastModifiedEpochMs = lastModified,
                isDirectory = false,
                zone = ScanZone.SAFE,
                toolCategory = ExploreToolCategory.SAFE_JUNK,
                kind = JunkFindingKind.TEMP_FILE,
                previewType = PreviewMediaType.OTHER,
                extensionLower = extLower,
                warningReason = "File sementara (.$extLower) yang sudah melewati masa tenggang aman 10 menit.",
                isDefaultChecked = true,
            )
        }

        // 4. File 0 Byte (kecuali .nomedia, sudah difilter sebelum masuk sini)
        if (measured.logicalBytes == 0L) {
            return ScanFindingItem(
                id = canonicalPath,
                name = file.name,
                canonicalPath = canonicalPath,
                parentFolderPath = parentDirCanonical,
                diskBytes = measured.allocatedBlockBytes,
                logicalBytes = 0L,
                lastModifiedEpochMs = lastModified,
                isDirectory = false,
                zone = ScanZone.SAFE,
                toolCategory = ExploreToolCategory.SAFE_JUNK,
                kind = JunkFindingKind.ZERO_BYTE_FILE,
                previewType = PreviewMediaType.OTHER,
                extensionLower = extLower,
                warningReason = "Berkas kosong berukuran 0 byte tanpa isi data.",
                isDefaultChecked = true,
            )
        }

        return null
    }

    /**
     * Detektor direktori kosong secara bottom-up.
     * Tidak pernah menandai root penyimpanan, folder Whitelist, atau folder sistem penting.
     */
    private fun detectBottomUpEmptyFolders(
        directoryNodes: Map<String, DirectoryNode>,
        rootCanonical: String,
        whitelistedPaths: Set<String>,
    ): List<ScanFindingItem> {
        if (directoryNodes.isEmpty()) return emptyList()

        val sortedBottomUp = directoryNodes.values.sortedByDescending { it.depth }
        val isEffectivelyEmpty = HashMap<String, Boolean>(directoryNodes.size)

        for (node in sortedBottomUp) {
            val allChildrenEmpty = node.childDirs.all { childPath ->
                isEffectivelyEmpty[childPath] == true
            }
            val emptyNow = node.directFileCount == 0 &&
                !node.hasProtectedOrSkippedChild &&
                allChildrenEmpty
            isEffectivelyEmpty[node.canonicalPath] = emptyNow
        }

        val isProtectedNode = HashMap<String, Boolean>(directoryNodes.size)
        for ((path, _) in directoryNodes) {
            isProtectedNode[path] = isProtectedEmptyCandidate(
                dirCanonical = path,
                rootCanonical = rootCanonical,
                whitelistedPaths = whitelistedPaths,
            )
        }

        val emptyItems = ArrayList<ScanFindingItem>()
        for (node in sortedBottomUp) {
            if (isEffectivelyEmpty[node.canonicalPath] != true) continue
            if (isProtectedNode[node.canonicalPath] == true) continue

            val parentPath = node.parentCanonical
            val parentIsDeletableEmpty = parentPath != null &&
                isEffectivelyEmpty[parentPath] == true &&
                isProtectedNode[parentPath] != true

            // Jika folder induk juga kosong dan bisa dihapus, cukup tandai folder induk teratas
            // agar struktur bertingkat tidak terhitung ganda.
            if (parentIsDeletableEmpty) continue

            val measured = DiskBlockStat.measureFile(node.file)
            val nestedCount = countNestedEmptySubdirs(node.canonicalPath, directoryNodes, isEffectivelyEmpty)
            val reason = if (nestedCount > 0) {
                "Folder kosong bertingkat (berisi $nestedCount subfolder kosong tanpa file)."
            } else {
                "Folder kosong tanpa berkas di dalamnya."
            }

            emptyItems.add(
                ScanFindingItem(
                    id = node.canonicalPath,
                    name = node.file.name.ifEmpty { WhitelistMatcher.extractFolderDisplayName(node.canonicalPath) },
                    canonicalPath = node.canonicalPath,
                    parentFolderPath = parentPath ?: rootCanonical,
                    diskBytes = measured.allocatedBlockBytes,
                    logicalBytes = 0L,
                    lastModifiedEpochMs = node.file.lastModified(),
                    isDirectory = true,
                    zone = ScanZone.SAFE,
                    toolCategory = ExploreToolCategory.SAFE_JUNK,
                    kind = JunkFindingKind.EMPTY_FOLDER,
                    previewType = PreviewMediaType.OTHER,
                    extensionLower = "",
                    warningReason = reason,
                    isDefaultChecked = true,
                ),
            )
        }

        return emptyItems
    }

    private fun countNestedEmptySubdirs(
        rootDirPath: String,
        directoryNodes: Map<String, DirectoryNode>,
        isEffectivelyEmpty: Map<String, Boolean>,
    ): Int {
        var count = 0
        val stack = ArrayDeque<String>()
        val rootChildren = directoryNodes[rootDirPath]?.childDirs.orEmpty()
        for (child in rootChildren) {
            stack.addLast(child)
        }
        while (stack.isNotEmpty()) {
            val nextPath = stack.removeLast()
            if (isEffectivelyEmpty[nextPath] == true) {
                count++
                val nested = directoryNodes[nextPath]?.childDirs.orEmpty()
                for (c in nested) {
                    stack.addLast(c)
                }
            }
        }
        return count
    }

    private fun isProtectedEmptyCandidate(
        dirCanonical: String,
        rootCanonical: String,
        whitelistedPaths: Set<String>,
    ): Boolean {
        if (dirCanonical == rootCanonical) return true
        if (WhitelistMatcher.isWhitelisted(dirCanonical, whitelistedPaths)) return true
        val rel = relativePathLowerRoot(dirCanonical, rootCanonical)
        return rel in PROTECTED_SYSTEM_RELATIVE_PATHS
    }

    private fun isInsideActiveTrashFolder(segmentsLower: List<String>): Boolean {
        return segmentsLower.dropLast(1).any { segment ->
            segment == ".massvoid_trash" || segment == ".trash" || segment == "trash"
        }
    }

    private fun isActiveUnexpiredTrashedFile(nameLower: String, nowMs: Long): Boolean {
        val match = TRASHED_EXPIRY_REGEX.matchEntire(nameLower) ?: return false
        val epochSeconds = match.groupValues.getOrNull(1)?.toLongOrNull() ?: return false
        // MediaStore Android menyimpan timestamp kedaluwarsa (detik) > 1_000_000_000L
        if (epochSeconds < 1_000_000_000L || epochSeconds > 9_999_999_999L) {
            return false
        }
        val expiryMs = epochSeconds * 1_000L
        return expiryMs > nowMs
    }

    private fun extractAuditedMediaFolderName(relativePathLower: String): String? {
        val segments = relativePathLower.split('/').filter { it.isNotEmpty() }
        if (segments.size < 2) return null
        val topFolder = segments.first()
        if (topFolder !in MEDIA_AUDITOR_FOLDERS) return null
        return when (topFolder) {
            "dcim" -> "DCIM"
            "pictures" -> "Pictures"
            "music" -> "Music"
            "download" -> "Download"
            "movies" -> "Movies"
            else -> null
        }
    }

    private fun relativePathLowerRoot(candidateCanonical: String, rootCanonical: String): String {
        val unified = candidateCanonical.replace('\\', '/')
        val unifiedRoot = rootCanonical.replace('\\', '/')
        val raw = if (unified == unifiedRoot) {
            ""
        } else if (unified.startsWith("$unifiedRoot/")) {
            unified.removePrefix("$unifiedRoot/")
        } else {
            unified.trimStart('/')
        }
        return raw.lowercase(Locale.ROOT)
    }
}
