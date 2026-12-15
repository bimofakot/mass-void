package com.massvoid.massbim.domain.scanner

import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import com.massvoid.massbim.domain.WhitelistMatcher
import java.io.File
import java.util.Locale

data class DetectedStorageVolume(
    val id: String,
    val label: String,
    val isPrimary: Boolean,
    val isRemovable: Boolean,
    val rootDirectory: File?,
    val canonicalPath: String?,
    val totalBytes: Long,
    val freeBytes: Long,
    val usedBytes: Long,
    val needsSafAccess: Boolean,
)

object StorageVolumeDetector {

    fun detectVolumes(context: Context): List<DetectedStorageVolume> {
        val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
        val volumes = storageManager?.storageVolumes.orEmpty()
        val detected = mutableListOf<DetectedStorageVolume>()
        val seenIds = mutableSetOf<String>()

        for (volume in volumes) {
            val state = runCatching { volume.state }.getOrNull()
            if (state != null &&
                state != Environment.MEDIA_MOUNTED &&
                state != Environment.MEDIA_MOUNTED_READ_ONLY
            ) {
                continue
            }

            val isPrimary = volume.isPrimary
            val volumeId = when {
                isPrimary -> "primary"
                !volume.uuid.isNullOrBlank() -> volume.uuid!!
                else -> "ext_${detected.size}"
            }

            if (!seenIds.add(volumeId.lowercase(Locale.ROOT))) {
                continue
            }

            val resolvedRoot = resolveVolumeRoot(context, volume, isPrimary)
            val canonical = resolvedRoot?.let { WhitelistMatcher.toCanonicalPath(it) }
            val (totalBytes, freeBytes) = readVolumeCapacity(context, resolvedRoot, isPrimary)
            val usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)
            val description = runCatching { volume.getDescription(context) }.getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: if (isPrimary) "Penyimpanan Internal" else "MicroSD / USB OTG"

            val canReadDirectly = resolvedRoot != null && resolvedRoot.exists() && resolvedRoot.canRead()
            detected += DetectedStorageVolume(
                id = volumeId,
                label = description,
                isPrimary = isPrimary,
                isRemovable = volume.isRemovable,
                rootDirectory = resolvedRoot,
                canonicalPath = canonical,
                totalBytes = totalBytes,
                freeBytes = freeBytes,
                usedBytes = usedBytes,
                needsSafAccess = !isPrimary && !canReadDirectly,
            )
        }

        if (detected.isEmpty()) {
            @Suppress("DEPRECATION")
            val primaryDir = Environment.getExternalStorageDirectory()
            val canonical = WhitelistMatcher.toCanonicalPath(primaryDir)
            val (totalBytes, freeBytes) = readVolumeCapacity(context, primaryDir, isPrimary = true)
            detected += DetectedStorageVolume(
                id = "primary",
                label = "Penyimpanan Internal",
                isPrimary = true,
                isRemovable = false,
                rootDirectory = primaryDir,
                canonicalPath = canonical,
                totalBytes = totalBytes,
                freeBytes = freeBytes,
                usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L),
                needsSafAccess = false,
            )
        }

        return detected.sortedByDescending { it.isPrimary }
    }

    private fun resolveVolumeRoot(
        context: Context,
        volume: StorageVolume,
        isPrimary: Boolean,
    ): File? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val direct = volume.directory
            if (direct != null) {
                return direct
            }
        }

        if (isPrimary) {
            @Suppress("DEPRECATION")
            return Environment.getExternalStorageDirectory()
        }

        val uuid = volume.uuid
        if (!uuid.isNullOrBlank()) {
            val externalDirs = context.getExternalFilesDirs(null)
            for (appDir in externalDirs) {
                val path = appDir?.absolutePath ?: continue
                val marker = path.indexOf("${File.separator}Android${File.separator}")
                if (marker > 0) {
                    val candidate = File(path.substring(0, marker))
                    if (candidate.name.equals(uuid, ignoreCase = true)) {
                        return candidate
                    }
                }
            }
            val directStorage = File("/storage", uuid)
            if (directStorage.exists() && directStorage.isDirectory) {
                return directStorage
            }
        }
        return null
    }

    private fun readVolumeCapacity(
        context: Context,
        rootDir: File?,
        isPrimary: Boolean,
    ): Pair<Long, Long> {
        if (isPrimary) {
            val statsResult = runCatching {
                val statsMgr = context.getSystemService(Context.STORAGE_STATS_SERVICE) as? StorageStatsManager
                    ?: error("StorageStatsManager unavailable")
                val total = statsMgr.getTotalBytes(StorageManager.UUID_DEFAULT)
                val free = statsMgr.getFreeBytes(StorageManager.UUID_DEFAULT)
                if (total <= 0L) error("Invalid primary bytes")
                total to free.coerceIn(0L, total)
            }
            if (statsResult.isSuccess) {
                return statsResult.getOrThrow()
            }
        }

        val targetPath = when {
            rootDir != null && rootDir.exists() -> rootDir.path
            isPrimary -> Environment.getDataDirectory().path
            else -> return 0L to 0L
        }

        return runCatching {
            val statFs = StatFs(targetPath)
            val total = statFs.totalBytes.coerceAtLeast(0L)
            val free = statFs.availableBytes.coerceIn(0L, total)
            total to free
        }.getOrDefault(0L to 0L)
    }
}
