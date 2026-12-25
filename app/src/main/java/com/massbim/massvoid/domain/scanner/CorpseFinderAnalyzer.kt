package com.massbim.massvoid.domain.scanner

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.massbim.massvoid.core.util.DiskBlockStat
import com.massbim.massvoid.domain.WhitelistMatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.coroutines.coroutineContext

data class InstalledAppIdentity(
    val packageName: String,
    val normalizedLabel: String,
)

data class RestrictedSubdirMeasurement(
    val name: String,
    val canonicalPath: String,
    val diskBytes: Long,
    val logicalBytes: Long,
    val lastModifiedEpochMs: Long,
)

interface CorpsePackageCatalog {
    fun loadInstalledIdentities(): List<InstalledAppIdentity>
    fun isQueryRestricted(): Boolean = false
}

interface CorpseRestrictedStorageProvider {
    fun isShizukuActive(): Boolean
    fun listRestrictedSubdirs(directory: File): List<RestrictedSubdirMeasurement>
}

class AndroidCorpsePackageCatalog(
    private val context: Context,
) : CorpsePackageCatalog {

    @Volatile
    private var lastQueryRestricted: Boolean = false

    override fun isQueryRestricted(): Boolean = lastQueryRestricted

    override fun loadInstalledIdentities(): List<InstalledAppIdentity> {
        val pm = context.packageManager
        var threwSecurity = false
        val apps = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledApplications(0)
            }
        } catch (_: SecurityException) {
            threwSecurity = true
            emptyList()
        } catch (_: Throwable) {
            emptyList()
        }

        val hasSystemCore = apps.any { it.packageName == "android" }
        lastQueryRestricted = AndroidApkPackageInspector.isOemQueryRestricted(
            installedCount = apps.size,
            hasSystemCorePackage = hasSystemCore,
            threwSecurityException = threwSecurity,
            isRobolectricRuntime = Build.FINGERPRINT.equals("robolectric", ignoreCase = true),
        )

        return apps.mapNotNull { info ->
            val pkg = info.packageName?.trim().orEmpty()
            if (pkg.isEmpty()) return@mapNotNull null
            val rawLabel = runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault("")
            InstalledAppIdentity(
                packageName = pkg.lowercase(Locale.ROOT),
                normalizedLabel = normalizeAppNameKey(rawLabel),
            )
        }
    }

    companion object {
        fun normalizeAppNameKey(name: String): String {
            return name
                .trim()
                .lowercase(Locale.ROOT)
                .replace(Regex("[^a-z0-9]"), "")
        }
    }
}

class AndroidCorpseRestrictedStorageProvider : CorpseRestrictedStorageProvider {
    override fun isShizukuActive(): Boolean = ShizukuBridge.isPermissionGranted()

    override fun listRestrictedSubdirs(directory: File): List<RestrictedSubdirMeasurement> {
        if (!isShizukuActive()) return emptyList()
        val directChildren = runCatching { directory.listFiles() }.getOrNull()
        if (directChildren != null && directChildren.isNotEmpty()) {
            return directChildren
                .filter { it.isDirectory && !NonRecursiveFileWalker.isSymbolicLink(it) }
                .map { child ->
                    val canonical = WhitelistMatcher.toCanonicalPath(child)
                    val (diskBytes, logicalBytes) = CorpseFinderAnalyzer.measureDirectorySizeNonRecursive(child)
                    RestrictedSubdirMeasurement(
                        name = child.name,
                        canonicalPath = canonical,
                        diskBytes = diskBytes,
                        logicalBytes = logicalBytes,
                        lastModifiedEpochMs = child.lastModified(),
                    )
                }
        }

        val shizukuEntries = ShizukuBridge.listRestrictedSubdirectoriesViaShizuku(directory).orEmpty()
        return shizukuEntries.map { (rawPath, bytes) ->
            val file = File(rawPath)
            val canonical = WhitelistMatcher.normalizePath(rawPath)
            RestrictedSubdirMeasurement(
                name = file.name,
                canonicalPath = canonical,
                diskBytes = bytes,
                logicalBytes = bytes,
                lastModifiedEpochMs = file.lastModified(),
            )
        }
    }
}

/**
 * CorpseFinderAnalyzer:
 * Memindai sisa folder aplikasi yang sudah dihapus pada penyimpanan publik:
 * - /sdcard/<NamaApp>
 * - Android/media/<pkg>
 * serta mengecualikan folder sistem standar dan daftar WhitelistMatcher.
 *
 * Jika Shizuku aktif & diizinkan, pemindaian diperluas secara aman ke:
 * - Android/data/<pkg>
 * - Android/obb/<pkg>
 */
class CorpseFinderAnalyzer(
    private val packageCatalog: CorpsePackageCatalog,
    private val restrictedStorageProvider: CorpseRestrictedStorageProvider = AndroidCorpseRestrictedStorageProvider(),
    private val ownPackageName: String = "com.massbim.massvoid",
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() },
) {
    constructor(
        context: Context,
        nowMsProvider: () -> Long = { System.currentTimeMillis() },
    ) : this(
        packageCatalog = AndroidCorpsePackageCatalog(context),
        restrictedStorageProvider = AndroidCorpseRestrictedStorageProvider(),
        ownPackageName = context.packageName,
        nowMsProvider = nowMsProvider,
    )

    companion object {
        val STANDARD_SYSTEM_FOLDERS_LOWER: Set<String> = setOf(
            "dcim",
            "download",
            "downloads",
            "documents",
            "pictures",
            "photos",
            "videos",
            "music",
            "movies",
            "notifications",
            "ringtones",
            "alarms",
            "podcasts",
            "audiobooks",
            "recordings",
            "callrecordings",
            "voicerecorder",
            "screenshots",
            "bluetooth",
            "android",
            "lost.dir",
            "system volume information",
            "twrp",
            "recovery",
            "backup",
            "backups",
            "wallpapers",
            "fonts",
            "ebooks",
            "subtitles",
            "roms",
            "temp",
            "tmp",
            "miui",
            "hyperos",
            "samsung",
            "coloros",
            "oplus",
            "vivo",
            "funtouch",
            "huawei",
            "honor",
            ".massvoid_trash",
            ".trash",
            ".thumbnails",
            ".android_secure",
        )

        private val PACKAGE_NAME_REGEX = Regex("^[a-zA-Z0-9_]+(\\.[a-zA-Z0-9_]+)+$")

        fun isStandardSystemFolder(folderName: String): Boolean {
            return folderName.trim().lowercase(Locale.ROOT) in STANDARD_SYSTEM_FOLDERS_LOWER
        }

        fun looksLikePackageName(folderName: String): Boolean {
            return PACKAGE_NAME_REGEX.matches(folderName.trim())
        }

        fun measureDirectorySizeNonRecursive(directory: File): Pair<Long, Long> {
            if (!directory.exists() || !directory.isDirectory) return 0L to 0L
            val queue = ArrayDeque<Pair<File, Int>>()
            val visitedDirs = HashSet<String>()
            val rootCanonical = WhitelistMatcher.toCanonicalPath(directory)
            visitedDirs.add(rootCanonical)
            queue.addLast(directory to 0)

            var totalDisk = 0L
            var totalLogical = 0L

            while (queue.isNotEmpty()) {
                val (currentDir, depth) = queue.removeFirst()
                val children = runCatching { currentDir.listFiles() }.getOrNull() ?: continue
                for (child in children) {
                    if (NonRecursiveFileWalker.isSymbolicLink(child)) continue
                    if (child.isFile) {
                        val measured = DiskBlockStat.measureFile(child)
                        totalDisk += measured.allocatedBlockBytes
                        totalLogical += measured.logicalBytes
                    } else if (child.isDirectory && depth < NonRecursiveFileWalker.MAX_DEPTH) {
                        val childCanonical = WhitelistMatcher.toCanonicalPath(child)
                        if (visitedDirs.add(childCanonical)) {
                            queue.addLast(child to (depth + 1))
                        }
                    }
                }
            }
            return totalDisk to totalLogical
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
        val rootCanonical = WhitelistMatcher.toCanonicalPath(rootDirectory)
        if (!rootDirectory.exists() || !rootDirectory.isDirectory) {
            val endMs = nowMsProvider()
            return@withContext ExploreScanResult(
                toolCategory = ExploreToolCategory.CORPSE_FINDER,
                volumeLabel = volumeLabel,
                items = emptyList(),
                scannedFilesCount = 0,
                skippedProtectedCount = 0,
                durationMs = (endMs - startMs).coerceAtLeast(0L),
                completedAtEpochMs = endMs,
                shizukuBannerVisible = !restrictedStorageProvider.isShizukuActive(),
                shizukuActive = restrictedStorageProvider.isShizukuActive(),
            )
        }

        val installedIdentities = packageCatalog.loadInstalledIdentities()
        if (packageCatalog.isQueryRestricted() || installedIdentities.isEmpty()) {
            val endMs = nowMsProvider()
            return@withContext ExploreScanResult(
                toolCategory = ExploreToolCategory.CORPSE_FINDER,
                volumeLabel = volumeLabel,
                items = emptyList(),
                scannedFilesCount = 0,
                skippedProtectedCount = 0,
                durationMs = (endMs - startMs).coerceAtLeast(0L),
                completedAtEpochMs = endMs,
                shizukuBannerVisible = !restrictedStorageProvider.isShizukuActive(),
                shizukuActive = restrictedStorageProvider.isShizukuActive(),
                oemNotice = if (packageCatalog.isQueryRestricted()) {
                    "Daftar aplikasi dibatasi oleh sistem ROM. Pemindaian sisa aplikasi dihentikan agar aplikasi terpasang tidak salah ditandai."
                } else {
                    null
                },
            )
        }
        val installedPackagesLower = installedIdentities.map { it.packageName }.toMutableSet().apply {
            add(ownPackageName.lowercase(Locale.ROOT))
        }
        val installedLabelKeys = installedIdentities
            .map { it.normalizedLabel }
            .filter { it.isNotEmpty() }
            .toSet()

        val findings = ArrayList<ScanFindingItem>()
        val seenPaths = HashSet<String>()
        var skippedProtected = 0
        var scannedEntries = 0
        var batchCounter = 0

        // 1. Pindai folder tingkat atas /sdcard/<NamaApp>
        val topChildren = runCatching { rootDirectory.listFiles() }.getOrNull().orEmpty()
        for (child in topChildren) {
            coroutineContext.ensureActive()
            if (!child.isDirectory || NonRecursiveFileWalker.isSymbolicLink(child)) continue

            val canonical = WhitelistMatcher.toCanonicalPath(child)
            if (canonical.isEmpty() || !seenPaths.add(canonical)) continue
            scannedEntries++

            if (WhitelistMatcher.isWhitelisted(canonical, whitelistedPaths)) {
                skippedProtected++
                continue
            }
            if (isStandardSystemFolder(child.name)) {
                skippedProtected++
                continue
            }

            if (!matchesInstalledApp(child.name, installedPackagesLower, installedLabelKeys)) {
                val (diskBytes, logicalBytes) = measureDirectorySizeNonRecursive(child)
                if (diskBytes <= 0L && logicalBytes <= 0L) {
                    continue
                }
                findings.add(
                    ScanFindingItem(
                        id = canonical,
                        name = child.name,
                        canonicalPath = canonical,
                        parentFolderPath = rootCanonical,
                        diskBytes = diskBytes,
                        logicalBytes = logicalBytes,
                        lastModifiedEpochMs = child.lastModified(),
                        isDirectory = true,
                        zone = ScanZone.REVIEW,
                        toolCategory = ExploreToolCategory.CORPSE_FINDER,
                        kind = JunkFindingKind.CORPSE_FOLDER,
                        previewType = PreviewMediaType.OTHER,
                        warningReason = "Folder publik ini tidak cocok dengan aplikasi yang terpasang. Periksa isi folder sebelum menghapus.",
                        isDefaultChecked = false,
                        groupBadgeLabel = "Sisa Folder Publik",
                        secondaryDetail = "/${child.name}",
                    ),
                )
            }

            batchCounter++
            if (batchCounter >= ThermalThrottleMonitor.DEFAULT_BATCH_SIZE) {
                batchCounter = 0
                val delayMs = throttlePolicyProvider().recommendedBatchDelayMs
                if (delayMs > 0L) delay(delayMs)
            }
        }

        // 2. Pindai Android/media/<pkg>
        val androidDir = File(rootDirectory, "Android")
        val mediaDir = File(androidDir, "media")
        if (mediaDir.exists() && mediaDir.isDirectory && !NonRecursiveFileWalker.isSymbolicLink(mediaDir)) {
            val mediaCanonical = WhitelistMatcher.toCanonicalPath(mediaDir)
            if (!WhitelistMatcher.isWhitelisted(mediaCanonical, whitelistedPaths)) {
                val mediaChildren = runCatching { mediaDir.listFiles() }.getOrNull().orEmpty()
                for (child in mediaChildren) {
                    coroutineContext.ensureActive()
                    if (!child.isDirectory || NonRecursiveFileWalker.isSymbolicLink(child)) continue
                    val canonical = WhitelistMatcher.toCanonicalPath(child)
                    if (canonical.isEmpty() || !seenPaths.add(canonical)) continue
                    scannedEntries++

                    if (WhitelistMatcher.isWhitelisted(canonical, whitelistedPaths)) {
                        skippedProtected++
                        continue
                    }

                    if (!looksLikePackageName(child.name)) {
                        skippedProtected++
                        continue
                    }

                    if (!matchesInstalledPackage(child.name, installedPackagesLower)) {
                        val (diskBytes, logicalBytes) = measureDirectorySizeNonRecursive(child)
                        if (diskBytes <= 0L && logicalBytes <= 0L) {
                            continue
                        }
                        findings.add(
                            ScanFindingItem(
                                id = canonical,
                                name = child.name,
                                canonicalPath = canonical,
                                parentFolderPath = mediaCanonical,
                                diskBytes = diskBytes,
                                logicalBytes = logicalBytes,
                                lastModifiedEpochMs = child.lastModified(),
                                isDirectory = true,
                                zone = ScanZone.REVIEW,
                                toolCategory = ExploreToolCategory.CORPSE_FINDER,
                                kind = JunkFindingKind.CORPSE_FOLDER,
                                previewType = PreviewMediaType.OTHER,
                                warningReason = "Sisa folder Android/media untuk paket \"${child.name}\" yang sudah dihapus.",
                                isDefaultChecked = false,
                                groupBadgeLabel = "Sisa Android/media",
                                secondaryDetail = "Android/media/${child.name}",
                            ),
                        )
                    }
                }
            } else {
                skippedProtected++
            }
        }

        // 3. Jika Shizuku aktif & diizinkan, perluas ke Android/data/<pkg> & Android/obb/<pkg>
        val shizukuActive = restrictedStorageProvider.isShizukuActive()
        if (shizukuActive) {
            val restrictedFolders = listOf(
                File(androidDir, "data") to "Android/data",
                File(androidDir, "obb") to "Android/obb",
            )
            for ((restrictedParent, areaLabel) in restrictedFolders) {
                coroutineContext.ensureActive()
                val parentCanonical = WhitelistMatcher.toCanonicalPath(restrictedParent)
                if (WhitelistMatcher.isWhitelisted(parentCanonical, whitelistedPaths)) {
                    skippedProtected++
                    continue
                }
                val entries = restrictedStorageProvider.listRestrictedSubdirs(restrictedParent)
                for (entry in entries) {
                    coroutineContext.ensureActive()
                    if (entry.canonicalPath.isEmpty() || !seenPaths.add(entry.canonicalPath)) continue
                    scannedEntries++

                    if (WhitelistMatcher.isWhitelisted(entry.canonicalPath, whitelistedPaths)) {
                        skippedProtected++
                        continue
                    }

                    if (!looksLikePackageName(entry.name)) {
                        skippedProtected++
                        continue
                    }

                    if (!matchesInstalledPackage(entry.name, installedPackagesLower)) {
                        if (entry.diskBytes <= 0L && entry.logicalBytes <= 0L) {
                            continue
                        }
                        findings.add(
                            ScanFindingItem(
                                id = entry.canonicalPath,
                                name = entry.name,
                                canonicalPath = entry.canonicalPath,
                                parentFolderPath = parentCanonical,
                                diskBytes = entry.diskBytes,
                                logicalBytes = entry.logicalBytes,
                                lastModifiedEpochMs = entry.lastModifiedEpochMs,
                                isDirectory = true,
                                zone = ScanZone.REVIEW,
                                toolCategory = ExploreToolCategory.CORPSE_FINDER,
                                kind = JunkFindingKind.CORPSE_FOLDER,
                                previewType = PreviewMediaType.OTHER,
                                warningReason = "Sisa folder $areaLabel untuk paket \"${entry.name}\" yang tidak lagi terpasang (via Shizuku).",
                                isDefaultChecked = false,
                                groupBadgeLabel = "Sisa $areaLabel (Shizuku)",
                                secondaryDetail = "$areaLabel/${entry.name}",
                            ),
                        )
                    }
                }
            }
        }

        val sorted = findings.sortedWith(
            compareByDescending<ScanFindingItem> { it.diskBytes }
                .thenBy { it.name.lowercase(Locale.ROOT) },
        )

        val endMs = nowMsProvider()
        ExploreScanResult(
            toolCategory = ExploreToolCategory.CORPSE_FINDER,
            volumeLabel = volumeLabel,
            items = sorted,
            scannedFilesCount = scannedEntries,
            skippedProtectedCount = skippedProtected,
            durationMs = (endMs - startMs).coerceAtLeast(0L),
            completedAtEpochMs = endMs,
            shizukuBannerVisible = !shizukuActive,
            shizukuActive = shizukuActive,
        )
    }

    private fun matchesInstalledPackage(
        folderName: String,
        installedPackagesLower: Set<String>,
    ): Boolean {
        val normalizedFolder = folderName.trim().lowercase(Locale.ROOT)
        if (normalizedFolder in installedPackagesLower) return true
        return false
    }

    private fun matchesInstalledApp(
        folderName: String,
        installedPackagesLower: Set<String>,
        installedLabelKeys: Set<String>,
    ): Boolean {
        val folderLower = folderName.trim().lowercase(Locale.ROOT)
        if (folderLower in installedPackagesLower) return true

        val normalizedKey = AndroidCorpsePackageCatalog.normalizeAppNameKey(folderName)
        if (normalizedKey.isNotEmpty() && normalizedKey in installedLabelKeys) {
            return true
        }

        // Cocokkan segmen akhir nama paket bila folder tidak memakai format titik (misal: "WhatsApp" -> "com.whatsapp")
        if (normalizedKey.length >= 4 && !looksLikePackageName(folderName)) {
            val suffixMatch = installedPackagesLower.any { pkg ->
                val lastSegment = pkg.substringAfterLast('.')
                lastSegment == normalizedKey
            }
            if (suffixMatch) return true
        }

        return false
    }
}
