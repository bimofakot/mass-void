package com.massvoid.massbim.domain.scanner

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import com.massvoid.massbim.core.util.DiskBlockMeasurement
import com.massvoid.massbim.domain.WhitelistMatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class ApkArchiveMetadata(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val appLabel: String? = null,
)

data class InstalledPackageVersion(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
)

data class InstalledPackagesSnapshot(
    val packagesByName: Map<String, InstalledPackageVersion>,
    val isRestrictedByOem: Boolean,
)

interface ApkPackageInspector {
    fun readArchiveInfo(apkCanonicalPath: String): ApkArchiveMetadata?
    fun readInstalledPackages(): InstalledPackagesSnapshot
}

class AndroidApkPackageInspector(
    private val context: Context,
) : ApkPackageInspector {

    private val packageManager: PackageManager = context.packageManager

    override fun readArchiveInfo(apkCanonicalPath: String): ApkArchiveMetadata? {
        val pkgInfo: PackageInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageArchiveInfo(
                    apkCanonicalPath,
                    PackageManager.PackageInfoFlags.of(0L),
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageArchiveInfo(apkCanonicalPath, 0)
            }
        }.getOrNull() ?: return null

        val packageName = pkgInfo.packageName?.trim().orEmpty()
        if (packageName.isEmpty()) return null

        val versionCode = PackageInfoCompat.getLongVersionCode(pkgInfo)
        val versionName = pkgInfo.versionName?.trim().orEmpty().ifEmpty { versionCode.toString() }
        val appLabel = pkgInfo.applicationInfo?.let { appInfo ->
            appInfo.sourceDir = apkCanonicalPath
            appInfo.publicSourceDir = apkCanonicalPath
            runCatching { packageManager.getApplicationLabel(appInfo).toString().trim() }
                .getOrNull()
                ?.takeIf { it.isNotEmpty() }
        }

        return ApkArchiveMetadata(
            packageName = packageName,
            versionName = versionName,
            versionCode = versionCode,
            appLabel = appLabel,
        )
    }

    override fun readInstalledPackages(): InstalledPackagesSnapshot {
        var threwSecurity = false
        val installedList: List<PackageInfo> = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getInstalledPackages(0)
            }
        } catch (_: SecurityException) {
            threwSecurity = true
            emptyList()
        } catch (_: Throwable) {
            emptyList()
        }

        val map = HashMap<String, InstalledPackageVersion>(installedList.size)
        for (info in installedList) {
            val pkg = info.packageName ?: continue
            val vCode = PackageInfoCompat.getLongVersionCode(info)
            val vName = info.versionName?.trim().orEmpty().ifEmpty { vCode.toString() }
            map[pkg] = InstalledPackageVersion(
                packageName = pkg,
                versionName = vName,
                versionCode = vCode,
            )
        }

        val hasSystemCore = map.containsKey("android")
        val isRestricted = isOemQueryRestricted(
            installedCount = map.size,
            hasSystemCorePackage = hasSystemCore,
            threwSecurityException = threwSecurity,
            isRobolectricRuntime = isRobolectricRuntime(),
        )
        return InstalledPackagesSnapshot(
            packagesByName = map,
            isRestrictedByOem = isRestricted,
        )
    }

    companion object {
        internal fun isOemQueryRestricted(
            installedCount: Int,
            hasSystemCorePackage: Boolean,
            threwSecurityException: Boolean,
            isRobolectricRuntime: Boolean,
        ): Boolean {
            if (threwSecurityException) return true
            if (installedCount == 0) return true
            if (!isRobolectricRuntime && installedCount <= 8 && !hasSystemCorePackage) {
                return true
            }
            return false
        }

        private fun isRobolectricRuntime(): Boolean {
            return Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
        }
    }
}

/**
 * Smart APK Manager:
 * - Memindai berkas .apk pada penyimpanan.
 * - Membaca packageName, versionName, & versionCode via getPackageArchiveInfo().
 * - Mendeteksi pembatasan OEM terhadap QUERY_ALL_PACKAGES secara jujur.
 * - Klasifikasi:
 *   - Sudah Terpasang (Versi Sama / Lebih Lama) -> ScanZone.SAFE
 *   - Belum Terpasang / Versi Lebih Baru -> ScanZone.REVIEW
 */
class SmartApkAnalyzer(
    private val packageInspector: ApkPackageInspector,
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() },
) {
    constructor(
        context: Context,
        nowMsProvider: () -> Long = { System.currentTimeMillis() },
    ) : this(
        packageInspector = AndroidApkPackageInspector(context),
        nowMsProvider = nowMsProvider,
    )

    suspend fun analyze(
        rootDirectory: File,
        volumeLabel: String,
        whitelistedPaths: Set<String>,
        throttlePolicyProvider: () -> ThrottlePolicySnapshot = {
            ThrottlePolicySnapshot(ThermalLevel.NORMAL, isPowerSaveMode = false, recommendedBatchDelayMs = 0L)
        },
    ): ExploreScanResult = withContext(Dispatchers.IO) {
        val startMs = nowMsProvider()
        val installedSnapshot = packageInspector.readInstalledPackages()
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
                    val extLower = MediaTypeClassifier.extractExtensionLower(file.name)
                    if (extLower != "apk") return

                    val archive = packageInspector.readArchiveInfo(canonicalPath)
                    val lastModified = file.lastModified()
                    findings.add(
                        classifyApkFinding(
                            file = file,
                            canonicalPath = canonicalPath,
                            parentDirCanonical = parentDirCanonical,
                            measured = measured,
                            lastModified = lastModified,
                            archive = archive,
                            installedSnapshot = installedSnapshot,
                        ),
                    )
                }
            },
        )

        val sorted = findings.sortedWith(
            compareBy<ScanFindingItem> { it.zone.ordinal }
                .thenByDescending { it.diskBytes }
                .thenBy { it.name.lowercase(Locale.ROOT) },
        )

        val oemNotice = if (installedSnapshot.isRestrictedByOem) {
            "Pembatasan OEM terdeteksi: ROM perangkat membatasi daftar aplikasi terpasang (QUERY_ALL_PACKAGES). Status beberapa APK mungkin tidak terlihat dan otomatis ditandai ke Zona Tinjau Dulu."
        } else {
            null
        }

        val endMs = nowMsProvider()
        ExploreScanResult(
            toolCategory = ExploreToolCategory.SMART_APK_MANAGER,
            volumeLabel = volumeLabel,
            items = sorted,
            scannedFilesCount = walkStats.scannedFilesCount,
            skippedProtectedCount = walkStats.skippedProtectedCount,
            durationMs = (endMs - startMs).coerceAtLeast(0L),
            completedAtEpochMs = endMs,
            oemNotice = oemNotice,
        )
    }

    internal fun classifyApkFinding(
        file: File,
        canonicalPath: String,
        parentDirCanonical: String,
        measured: DiskBlockMeasurement,
        lastModified: Long,
        archive: ApkArchiveMetadata?,
        installedSnapshot: InstalledPackagesSnapshot,
    ): ScanFindingItem {
        if (archive == null) {
            return ScanFindingItem(
                id = canonicalPath,
                name = file.name,
                canonicalPath = canonicalPath,
                parentFolderPath = parentDirCanonical,
                diskBytes = measured.allocatedBlockBytes,
                logicalBytes = measured.logicalBytes,
                lastModifiedEpochMs = lastModified,
                isDirectory = false,
                zone = ScanZone.REVIEW,
                toolCategory = ExploreToolCategory.SMART_APK_MANAGER,
                kind = JunkFindingKind.APK_REVIEW,
                previewType = PreviewMediaType.OTHER,
                extensionLower = "apk",
                warningReason = "Metadata APK tidak terbaca atau berkas korup. Periksa manual sebelum menghapus.",
                isDefaultChecked = false,
                groupBadgeLabel = "APK Tidak Terbaca",
            )
        }

        val installed = installedSnapshot.packagesByName[archive.packageName]
        val apkHeader = "${archive.appLabel ?: archive.packageName} • v${archive.versionName} (${archive.versionCode})"

        return if (installed != null && installed.versionCode >= archive.versionCode) {
            val relationLabel = if (installed.versionCode == archive.versionCode) {
                "Versi Sama"
            } else {
                "Versi Lebih Lama"
            }
            ScanFindingItem(
                id = canonicalPath,
                name = file.name,
                canonicalPath = canonicalPath,
                parentFolderPath = parentDirCanonical,
                diskBytes = measured.allocatedBlockBytes,
                logicalBytes = measured.logicalBytes,
                lastModifiedEpochMs = lastModified,
                isDirectory = false,
                zone = ScanZone.SAFE,
                toolCategory = ExploreToolCategory.SMART_APK_MANAGER,
                kind = JunkFindingKind.APK_INSTALLED_OBSOLETE,
                previewType = PreviewMediaType.OTHER,
                extensionLower = "apk",
                warningReason = "Sudah terpasang di perangkat (v${installed.versionName} • kode ${installed.versionCode}). Berkas instalasi ini aman dibersihkan.",
                isDefaultChecked = true,
                groupBadgeLabel = "Sudah Terpasang ($relationLabel)",
                secondaryDetail = apkHeader,
            )
        } else if (installed != null) {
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
                toolCategory = ExploreToolCategory.SMART_APK_MANAGER,
                kind = JunkFindingKind.APK_REVIEW,
                previewType = PreviewMediaType.OTHER,
                extensionLower = "apk",
                warningReason = "Versi lebih baru (kode ${archive.versionCode}) daripada yang terpasang (v${installed.versionName} • kode ${installed.versionCode}).",
                isDefaultChecked = false,
                groupBadgeLabel = "Versi Lebih Baru",
                secondaryDetail = apkHeader,
            )
        } else {
            val extraNotice = if (installedSnapshot.isRestrictedByOem) {
                " (Status terpasang mungkin tersembunyi oleh pembatasan OEM)."
            } else {
                ""
            }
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
                toolCategory = ExploreToolCategory.SMART_APK_MANAGER,
                kind = JunkFindingKind.APK_REVIEW,
                previewType = PreviewMediaType.OTHER,
                extensionLower = "apk",
                warningReason = "Aplikasi (${archive.packageName}) belum terpasang di perangkat.$extraNotice",
                isDefaultChecked = false,
                groupBadgeLabel = "Belum Terpasang",
                secondaryDetail = apkHeader,
            )
        }
    }
}
