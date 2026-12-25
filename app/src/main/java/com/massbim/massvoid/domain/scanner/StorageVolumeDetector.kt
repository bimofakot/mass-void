package com.massbim.massvoid.domain.scanner

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import com.massbim.massvoid.R
import com.massbim.massvoid.core.util.StorageStatsProvider
import com.massbim.massvoid.domain.WhitelistMatcher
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

    private val RAW_SYSTEM_VOLUME_NAMES = setOf(
        "android",
        "emulated",
        "primary",
        "self",
        "unknown",
        "null",
        "internal",
        "internal storage",
        "internal shared storage",
        "shared storage",
        "penyimpanan internal",
        "penyimpanan bersama internal",
    )

    private val RAW_CHIPSET_OR_MOUNT_REGEX = Regex(
        "^(?:caf|qcom|mtk|exynos|oem|vol|disk|blk|mtd|ubi|dm)[-_]?[0-9a-fA-F]+$",
        RegexOption.IGNORE_CASE,
    )

    private val HEX_VOLUME_ID_REGEX = Regex(
        "^(?:[0-9a-fA-F]{4}(?:-[0-9a-fA-F]{4})+|[0-9a-fA-F]{6,}|\\d+)$",
    )

    fun detectVolumes(context: Context): List<DetectedStorageVolume> {
        val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
        val volumes = storageManager?.storageVolumes.orEmpty()
        val detected = mutableListOf<DetectedStorageVolume>()
        val seenIds = mutableSetOf<String>()

        for (volume in volumes) {
            val state = runCatching { volume.state }.getOrNull()
            val isPrimary = volume.isPrimary
            val uuid = volume.uuid
            if (!isEligibleVolume(state = state, isPrimary = isPrimary, isRemovable = volume.isRemovable, uuid = uuid)) {
                continue
            }

            val volumeId = when {
                isPrimary -> "primary"
                !uuid.isNullOrBlank() -> uuid
                else -> "ext_${detected.size}"
            }

            if (!seenIds.add(volumeId.lowercase(Locale.ROOT))) {
                continue
            }

            val resolvedRoot = resolveVolumeRoot(context, volume, isPrimary)
            val canonical = resolvedRoot?.let { WhitelistMatcher.toCanonicalPath(it) }
            val (totalBytes, freeBytes) = readVolumeCapacity(context, resolvedRoot, isPrimary)
            val usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)
            val rawDescription = runCatching { volume.getDescription(context) }.getOrNull()
            val friendlyLabel = resolveFriendlyVolumeLabel(
                context = context,
                rawDescription = rawDescription,
                isPrimary = isPrimary,
                uuid = uuid,
            )

            val canReadDirectly = resolvedRoot != null && resolvedRoot.exists() && resolvedRoot.canRead()
            val hasPersistedSaf = !isPrimary && !canReadDirectly &&
                com.massbim.massvoid.domain.SafUriResolver.hasPersistedPermissionForVolume(context, volumeId)
            detected += DetectedStorageVolume(
                id = volumeId,
                label = friendlyLabel,
                isPrimary = isPrimary,
                isRemovable = volume.isRemovable,
                rootDirectory = resolvedRoot,
                canonicalPath = canonical,
                totalBytes = totalBytes,
                freeBytes = freeBytes,
                usedBytes = usedBytes,
                needsSafAccess = !isPrimary && !canReadDirectly && !hasPersistedSaf,
            )
        }

        if (detected.isEmpty()) {
            @Suppress("DEPRECATION")
            val primaryDir = Environment.getExternalStorageDirectory()
            val canonical = WhitelistMatcher.toCanonicalPath(primaryDir)
            val (totalBytes, freeBytes) = readVolumeCapacity(context, primaryDir, isPrimary = true)
            detected += DetectedStorageVolume(
                id = "primary",
                label = context.getString(R.string.home_volume_internal),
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

    internal fun isEligibleVolume(
        state: String?,
        isPrimary: Boolean,
        isRemovable: Boolean,
        uuid: String?,
    ): Boolean {
        if (state != null && state != Environment.MEDIA_MOUNTED) {
            return false
        }
        if (!isPrimary && !isRemovable && uuid.isNullOrBlank()) {
            return false
        }
        return true
    }

    internal fun resolveFriendlyVolumeLabel(
        context: Context,
        rawDescription: String?,
        isPrimary: Boolean,
        uuid: String?,
    ): String {
        if (isPrimary) {
            return context.getString(R.string.home_volume_internal)
        }
        return sanitizeRemovableDescription(rawDescription, uuid)
            ?: context.getString(R.string.home_volume_removable)
    }

    internal fun sanitizeRemovableDescription(
        rawDescription: String?,
        uuid: String?,
    ): String? {
        val trimmed = rawDescription?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val normalized = trimmed.lowercase(Locale.ROOT)
        if (normalized in RAW_SYSTEM_VOLUME_NAMES) return null
        if (!uuid.isNullOrBlank() && trimmed.equals(uuid.trim(), ignoreCase = true)) return null
        if (RAW_CHIPSET_OR_MOUNT_REGEX.matches(trimmed)) return null
        if (HEX_VOLUME_ID_REGEX.matches(trimmed)) return null
        return trimmed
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
            val (total, free, _) = StorageStatsProvider.readPrimaryCapacity(context)
            if (total > 0L) {
                return total to free
            }
        }

        val targetPath = when {
            rootDir != null && rootDir.exists() -> rootDir.path
            else -> return 0L to 0L
        }
        return StorageStatsProvider.readPathCapacity(targetPath)
    }
}
