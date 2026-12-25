package com.massbim.massvoid.domain.scanner

import com.massbim.massvoid.core.util.DiskBlockMeasurement
import com.massbim.massvoid.domain.WhitelistMatcher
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

    private val STATUS_FOLDERS = setOf(".statuses")
    private val THUMB_CACHE_FOLDERS = setOf(".thumbs")
    private val TEMP_CACHE_FOLDERS = setOf("cache", ".shared")
    private val STICKER_FOLDERS = setOf(
        "whatsapp stickers",
        "whatsapp business stickers",
        "telegram stickers",
        "stickers",
    )
    private val VOICE_NOTE_FOLDERS = setOf(
        "whatsapp voice notes",
        "whatsapp business voice notes",
        "telegram voice",
        "voice notes",
    )
    private val TELEGRAM_AUDIO_FOLDERS = setOf(
        "telegram audio",
        "audio",
    )
    private val RECEIVED_MEDIA_FOLDERS = setOf(
        "whatsapp images",
        "whatsapp business images",
        "telegram images",
        "whatsapp video",
        "whatsapp business video",
        "telegram video",
        "whatsapp documents",
        "whatsapp business documents",
        "telegram documents",
        "whatsapp animated gifs",
        "whatsapp business animated gifs",
        "whatsapp audio",
        "whatsapp business audio",
        "telegram audio",
        "whatsapp profile photos",
        "whatsapp business profile photos",
        "telegram files",
        "images",
        "video",
        "documents",
        "audio",
        "animated gifs",
    )

    private data class SubcategoryClassification(
        val kind: JunkFindingKind,
        val zone: ScanZone,
        val isDefaultChecked: Boolean,
        val reason: String,
    )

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

    internal class SinglePassCollector(
        storageRoot: File,
    ) {
        private val candidateRoots: List<MessengerRootSpec> = discoverMessengerRoots(storageRoot)
        private val findings = ArrayList<ScanFindingItem>()
        private val datedBackupsByFolder = LinkedHashMap<String, MutableList<BackupCandidate>>()

        fun onFileVisited(
            file: File,
            canonicalPath: String,
            parentDirCanonical: String,
            measured: DiskBlockMeasurement,
            lastModified: Long,
        ): Boolean {
            val matchedSpec = matchRootSpec(canonicalPath, candidateRoots) ?: return false
            classifyVisitedFile(
                spec = matchedSpec,
                file = file,
                canonicalPath = canonicalPath,
                parentDirCanonical = parentDirCanonical,
                measured = measured,
                lastModified = lastModified,
                findings = findings,
                datedBackupsByFolder = datedBackupsByFolder,
            )
            return true
        }

        fun buildFindings(): List<ScanFindingItem> {
            appendOlderDatedBackups(datedBackupsByFolder, findings)
            return findings.toList()
        }
    }

    internal fun createSinglePassCollector(storageRoot: File): SinglePassCollector =
        SinglePassCollector(storageRoot)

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
                        classifyVisitedFile(
                            spec = spec,
                            file = file,
                            canonicalPath = canonicalPath,
                            parentDirCanonical = parentDirCanonical,
                            measured = measured,
                            lastModified = file.lastModified(),
                            findings = findings,
                            datedBackupsByFolder = datedBackupsByFolder,
                        )
                    }
                },
            )

            totalFilesScanned += stats.scannedFilesCount
            totalSkippedProtected += stats.skippedProtectedCount
        }

        appendOlderDatedBackups(datedBackupsByFolder, findings)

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

    private fun matchRootSpec(
        canonicalPath: String,
        specs: List<MessengerRootSpec>,
    ): MessengerRootSpec? {
        val normalized = WhitelistMatcher.normalizePath(canonicalPath)
        for (spec in specs) {
            val root = spec.canonicalPath
            if (normalized.startsWith("$root/")) {
                return spec
            }
        }
        return null
    }

    private fun classifyVisitedFile(
        spec: MessengerRootSpec,
        file: File,
        canonicalPath: String,
        parentDirCanonical: String,
        measured: DiskBlockMeasurement,
        lastModified: Long,
        findings: MutableList<ScanFindingItem>,
        datedBackupsByFolder: MutableMap<String, MutableList<BackupCandidate>>,
    ) {
        val name = file.name
        val nameLower = name.lowercase(Locale.ROOT)
        if (nameLower == ".nomedia") return

        val extLower = MediaTypeClassifier.extractExtensionLower(name)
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

        // 3. Klasifikasi sub-kategori Messenger (Cache/Status aman vs Media & Voice Note pribadi)
        val classification = classifyMessengerSubcategory(
            app = spec.app,
            segmentsLower = relFromMessengerRoot,
            extLower = extLower,
        ) ?: return

        val previewType = if (classification.kind == JunkFindingKind.MESSENGER_VOICE_NOTE) {
            PreviewMediaType.AUDIO
        } else {
            MediaTypeClassifier.classifyPreviewType(name, isDirectory = false)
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
                zone = classification.zone,
                toolCategory = ExploreToolCategory.MESSENGER_CLEANER,
                kind = classification.kind,
                messengerApp = spec.app,
                previewType = previewType,
                extensionLower = extLower,
                warningReason = classification.reason,
                isDefaultChecked = classification.isDefaultChecked,
            ),
        )
    }

    private fun appendOlderDatedBackups(
        datedBackupsByFolder: Map<String, MutableList<BackupCandidate>>,
        findings: MutableList<ScanFindingItem>,
    ) {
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
    ): SubcategoryClassification? {
        val parentSegments = segmentsLower.dropLast(1)
        if (parentSegments.any { it in STATUS_FOLDERS }) {
            return SubcategoryClassification(
                kind = JunkFindingKind.MESSENGER_STATUS,
                zone = ScanZone.SAFE,
                isDefaultChecked = true,
                reason = "Cache status ${app.label} (.Statuses) yang diunduh otomatis.",
            )
        }
        if (parentSegments.any { it in THUMB_CACHE_FOLDERS }) {
            return SubcategoryClassification(
                kind = JunkFindingKind.THUMBNAIL_CACHE,
                zone = ScanZone.SAFE,
                isDefaultChecked = true,
                reason = "Cache thumbnail ${app.label} (.thumbs) yang aman dibersihkan.",
            )
        }
        if (parentSegments.any { it in TEMP_CACHE_FOLDERS }) {
            return SubcategoryClassification(
                kind = JunkFindingKind.TEMP_FILE,
                zone = ScanZone.SAFE,
                isDefaultChecked = true,
                reason = "Berkas cache/sementara ${app.label} yang aman dibersihkan.",
            )
        }
        if (parentSegments.any { it in STICKER_FOLDERS }) {
            return SubcategoryClassification(
                kind = JunkFindingKind.MESSENGER_STICKER,
                zone = ScanZone.REVIEW,
                isDefaultChecked = false,
                reason = "Stiker ${app.label} yang tersimpan lokal; tinjau sebelum menghapus.",
            )
        }
        if (parentSegments.any { it in VOICE_NOTE_FOLDERS }) {
            return SubcategoryClassification(
                kind = JunkFindingKind.MESSENGER_VOICE_NOTE,
                zone = ScanZone.REVIEW,
                isDefaultChecked = false,
                reason = "Pesan suara (${app.label}) perlu ditinjau agar rekaman penting tidak terhapus otomatis.",
            )
        }
        if (app == MessengerApp.TELEGRAM &&
            parentSegments.any { it in TELEGRAM_AUDIO_FOLDERS } &&
            (extLower == "ogg" || extLower == "opus")
        ) {
            return SubcategoryClassification(
                kind = JunkFindingKind.MESSENGER_VOICE_NOTE,
                zone = ScanZone.REVIEW,
                isDefaultChecked = false,
                reason = "Pesan suara (${app.label}) perlu ditinjau agar rekaman penting tidak terhapus otomatis.",
            )
        }
        if (parentSegments.any { it in RECEIVED_MEDIA_FOLDERS }) {
            return SubcategoryClassification(
                kind = JunkFindingKind.MESSENGER_MEDIA,
                zone = ScanZone.REVIEW,
                isDefaultChecked = false,
                reason = "Media/dokumen pribadi ${app.label} perlu ditinjau agar file penting tidak terhapus otomatis.",
            )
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
