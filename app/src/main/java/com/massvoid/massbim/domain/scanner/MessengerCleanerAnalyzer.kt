package com.massvoid.massbim.domain.scanner

import com.massvoid.massbim.core.util.DiskBlockMeasurement
import com.massvoid.massbim.domain.WhitelistMatcher
import java.io.File
import java.util.Locale

/**
 * Analis pembersih khusus aplikasi pesan (Messenger Cleaner):
 * - WhatsApp Pribadi (com.whatsapp)
 * - WhatsApp Business (com.whatsapp.w4b)
 * - Telegram (org.telegram.messenger / Telegram/)
 *
 * Mendukung jalur Android/media/ (Android 11+) serta fallback folder klasik (Android 8–10),
 * melindungi seluruh file di subfolder Sent/ ke ScanZone.REVIEW, dan selalu melindungi
 * file backup msgstore.db.crypt* serta backup msgstore-*.crypt* terbaru.
 */
object MessengerCleanerAnalyzer {

    private val DATED_MSGSTORE_REGEX = Regex("^msgstore-.+\\.crypt\\d*$", RegexOption.IGNORE_CASE)
    private val PRIMARY_MSGSTORE_REGEX = Regex("^msgstore\\.db\\.crypt\\d*$", RegexOption.IGNORE_CASE)

    private data class MessengerRootSpec(
        val app: MessengerApp,
        val directory: File,
        val canonicalPath: String,
    )

    private data class BackupCandidate(
        val app: MessengerApp,
        val databasesFolderCanonical: String,
        val file: File,
        val canonicalPath: String,
        val parentDirCanonical: String,
        val measured: DiskBlockMeasurement,
        val lastModifiedEpochMs: Long,
        val extensionLower: String,
    )

    suspend fun analyze(
        rootDirectory: File,
        volumeLabel: String,
        whitelistedPaths: Set<String>,
        throttlePolicyProvider: () -> ThrottlePolicySnapshot = {
            ThrottlePolicySnapshot(ThermalLevel.NORMAL, isPowerSaveMode = false, recommendedBatchDelayMs = 0L)
        },
        nowMsProvider: () -> Long = { System.currentTimeMillis() },
    ): ExploreScanResult {
        val startMs = nowMsProvider()
        val rootCanonical = WhitelistMatcher.toCanonicalPath(rootDirectory)
        val candidateRoots = discoverMessengerRoots(rootDirectory)

        val visitedDirs = HashSet<String>()
        val visitedFiles = HashSet<String>()
        val findings = ArrayList<ScanFindingItem>()
        val datedBackupsByFolder = LinkedHashMap<String, MutableList<BackupCandidate>>()

        var totalFilesScanned = 0
        var totalSkippedProtected = 0

        for (spec in candidateRoots) {
            if (!spec.directory.exists() || !spec.directory.isDirectory) continue
            if (WhitelistMatcher.isWhitelisted(spec.canonicalPath, whitelistedPaths)) {
                totalSkippedProtected++
                continue
            }

            val stats = NonRecursiveFileWalker.traverseVolume(
                rootDirectory = spec.directory,
                whitelistedPaths = whitelistedPaths,
                visitedDirs = visitedDirs,
                visitedFiles = visitedFiles,
                throttlePolicyProvider = throttlePolicyProvider,
                nowMsProvider = nowMsProvider,
                visitor = object : NonRecursiveFileWalker.WalkVisitor {
                    override suspend fun onFileVisited(
                        file: File,
                        canonicalPath: String,
                        parentDirCanonical: String,
                        measured: DiskBlockMeasurement,
                    ) {
                        val name = file.name
                        val nameLower = name.lowercase(Locale.ROOT)
                        if (nameLower == ".nomedia") return

                        val extLower = MediaTypeClassifier.extractExtensionLower(name)
                        val lastModified = file.lastModified()
                        val relFromMessengerRoot = relativeSegmentsLower(canonicalPath, spec.canonicalPath)

                        // 1. Perlindungan Wajib Folder Sent/ -> SELALU ScanZone.REVIEW
                        if (isInsideSentSubfolder(relFromMessengerRoot)) {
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
                                    toolCategory = ExploreToolCategory.MESSENGER_CLEANER,
                                    kind = JunkFindingKind.MESSENGER_SENT_MEDIA,
                                    messengerApp = spec.app,
                                    previewType = MediaTypeClassifier.classifyPreviewType(name, isDirectory = false),
                                    extensionLower = extLower,
                                    warningReason = "File di folder Sent/ mungkin berasal dari kamera atau dokumen unik yang tidak ingin dihapus otomatis.",
                                    isDefaultChecked = false,
                                ),
                            )
                            return
                        }

                        // 2. Database Backup (msgstore*.crypt*): lindungi msgstore.db.crypt* & backup terbaru
                        if (isInDatabasesOrBackupFolder(relFromMessengerRoot) || nameLower.startsWith("msgstore")) {
                            if (PRIMARY_MSGSTORE_REGEX.matches(nameLower)) {
                                // Backup utama aktif — selalu lindungi
                                return
                            }
                            if (DATED_MSGSTORE_REGEX.matches(nameLower)) {
                                val groupKey = "${spec.app.id}|$parentDirCanonical"
                                val bucket = datedBackupsByFolder.getOrPut(groupKey) { mutableListOf() }
                                bucket.add(
                                    BackupCandidate(
                                        app = spec.app,
                                        databasesFolderCanonical = parentDirCanonical,
                                        file = file,
                                        canonicalPath = canonicalPath,
                                        parentDirCanonical = parentDirCanonical,
                                        measured = measured,
                                        lastModifiedEpochMs = lastModified,
                                        extensionLower = extLower,
                                    ),
                                )
                                return
                            }
                            // File database internal lain (wa.db.crypt*, stickers.db.crypt*, dll.) tetap dilindungi
                            if (nameLower.contains(".db") || nameLower.contains(".crypt")) {
                                return
                            }
                        }

                        // 3. Klasifikasi sub-kategori Messenger (Voice Notes, Stickers, .Statuses, Media & Dokumen)
                        val kind = classifyMessengerSubcategory(
                            app = spec.app,
                            segmentsLower = relFromMessengerRoot,
                            extLower = extLower,
                        ) ?: return

                        val previewType = if (kind == JunkFindingKind.MESSENGER_VOICE_NOTE) {
                            PreviewMediaType.AUDIO
                        } else {
                            MediaTypeClassifier.classifyPreviewType(name, isDirectory = false)
                        }

                        val reason = when (kind) {
                            JunkFindingKind.MESSENGER_STATUS ->
                                "Cache status ${spec.app.label} (.Statuses) yang diunduh otomatis."
                            JunkFindingKind.MESSENGER_STICKER ->
                                "Stiker ${spec.app.label} yang tersimpan lokal."
                            JunkFindingKind.MESSENGER_VOICE_NOTE ->
                                "Pesan suara (${spec.app.label}) yang dapat diputar ulang sebelum dibersihkan."
                            JunkFindingKind.MESSENGER_MEDIA ->
                                "Media/dokumen ${spec.app.label} yang diterima di penyimpanan lokal."
                            else -> null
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
                                zone = ScanZone.SAFE,
                                toolCategory = ExploreToolCategory.MESSENGER_CLEANER,
                                kind = kind,
                                messengerApp = spec.app,
                                previewType = previewType,
                                extensionLower = extLower,
                                warningReason = reason,
                                isDefaultChecked = true,
                            ),
                        )
                    }
                },
            )

            totalFilesScanned += stats.scannedFilesCount
            totalSkippedProtected += stats.skippedProtectedCount
        }

        // Lindungi file backup msgstore-*.crypt* terbaru di setiap folder Databases/
        for ((_, candidates) in datedBackupsByFolder) {
            if (candidates.size <= 1) {
                // Hanya ada 1 backup bertanggal: wajib dilindungi sebagai cadangan terbaru!
                continue
            }
            val orderedNewestFirst = candidates.sortedWith(
                compareByDescending<BackupCandidate> { it.lastModifiedEpochMs }
                    .thenByDescending { it.file.name.lowercase(Locale.ROOT) },
            )
            // Lewati indeks 0 (backup terbaru), masukkan sisanya ke Zona Aman
            for (older in orderedNewestFirst.drop(1)) {
                findings.add(
                    ScanFindingItem(
                        id = older.canonicalPath,
                        name = older.file.name,
                        canonicalPath = older.canonicalPath,
                        parentFolderPath = older.parentDirCanonical,
                        diskBytes = older.measured.allocatedBlockBytes,
                        logicalBytes = older.measured.logicalBytes,
                        lastModifiedEpochMs = older.lastModifiedEpochMs,
                        isDirectory = false,
                        zone = ScanZone.SAFE,
                        toolCategory = ExploreToolCategory.MESSENGER_CLEANER,
                        kind = JunkFindingKind.MESSENGER_OLD_BACKUP,
                        messengerApp = older.app,
                        previewType = PreviewMediaType.OTHER,
                        extensionLower = older.extensionLower,
                        warningReason = "Cadangan chat lama ${older.app.label}; backup terbaru tetap dilindungi.",
                        isDefaultChecked = true,
                    ),
                )
            }
        }

        val endMs = nowMsProvider()
        val sortedFindings = findings.sortedWith(
            compareBy<ScanFindingItem> { it.zone.ordinal }.thenByDescending { it.diskBytes },
        )

        return ExploreScanResult(
            toolCategory = ExploreToolCategory.MESSENGER_CLEANER,
            volumeLabel = volumeLabel,
            items = sortedFindings,
            scannedFilesCount = totalFilesScanned,
            skippedProtectedCount = totalSkippedProtected,
            durationMs = (endMs - startMs).coerceAtLeast(0L),
            completedAtEpochMs = endMs,
        )
    }

    private fun discoverMessengerRoots(storageRoot: File): List<MessengerRootSpec> {
        val candidates = listOf(
            // Android 11+ (Android/media/<package>)
            MessengerApp.WHATSAPP_PERSONAL to File(storageRoot, "Android/media/com.whatsapp"),
            MessengerApp.WHATSAPP_BUSINESS to File(storageRoot, "Android/media/com.whatsapp.w4b"),
            MessengerApp.TELEGRAM to File(storageRoot, "Android/media/org.telegram.messenger"),
            // Fallback Android 8–10 (folder klasik di root penyimpanan)
            MessengerApp.WHATSAPP_PERSONAL to File(storageRoot, "WhatsApp"),
            MessengerApp.WHATSAPP_BUSINESS to File(storageRoot, "WhatsApp Business"),
            MessengerApp.TELEGRAM to File(storageRoot, "Telegram"),
        )
        val seen = HashSet<String>()
        val result = ArrayList<MessengerRootSpec>()
        for ((app, dir) in candidates) {
            val canonical = WhitelistMatcher.toCanonicalPath(dir)
            if (canonical.isNotEmpty() && seen.add(canonical)) {
                result.add(MessengerRootSpec(app = app, directory = dir, canonicalPath = canonical))
            }
        }
        return result
    }

    internal fun isInsideSentSubfolder(segmentsLower: List<String>): Boolean {
        if (segmentsLower.size < 2) return false
        return segmentsLower.dropLast(1).any { it == "sent" }
    }

    private fun isInDatabasesOrBackupFolder(segmentsLower: List<String>): Boolean {
        return segmentsLower.dropLast(1).any { it == "databases" || it == "backups" }
    }

    private fun classifyMessengerSubcategory(
        app: MessengerApp,
        segmentsLower: List<String>,
        extLower: String,
    ): JunkFindingKind? {
        val parentSegments = segmentsLower.dropLast(1)
        if (parentSegments.any { it == ".statuses" }) {
            return JunkFindingKind.MESSENGER_STATUS
        }
        if (parentSegments.any { it.contains("sticker") }) {
            return JunkFindingKind.MESSENGER_STICKER
        }
        if (parentSegments.any { it.contains("voice note") || it == "telegram voice" }) {
            return JunkFindingKind.MESSENGER_VOICE_NOTE
        }
        if (app == MessengerApp.TELEGRAM &&
            parentSegments.any { it.contains("audio") } &&
            (extLower == "ogg" || extLower == "opus")
        ) {
            return JunkFindingKind.MESSENGER_VOICE_NOTE
        }
        if (parentSegments.any {
                it.contains("images") ||
                    it.contains("video") ||
                    it.contains("documents") ||
                    it.contains("animated gifs") ||
                    it.contains("audio") ||
                    it.contains("files") ||
                    it == "cache" ||
                    it == ".thumbs" ||
                    it == ".shared"
            }
        ) {
            return JunkFindingKind.MESSENGER_MEDIA
        }
        return null
    }

    private fun relativeSegmentsLower(fileCanonical: String, rootCanonical: String): List<String> {
        val unifiedFile = fileCanonical.replace('\\', '/')
        val unifiedRoot = rootCanonical.replace('\\', '/')
        val rel = if (unifiedFile.startsWith("$unifiedRoot/")) {
            unifiedFile.removePrefix("$unifiedRoot/")
        } else {
            unifiedFile.trimStart('/')
        }
        return rel.lowercase(Locale.ROOT)
            .split('/')
            .filter { it.isNotEmpty() }
    }
}
