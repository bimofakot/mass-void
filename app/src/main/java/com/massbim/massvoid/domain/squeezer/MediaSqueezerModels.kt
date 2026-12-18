package com.massbim.massvoid.domain.squeezer

enum class CompressionPreset(
    val id: String,
    val jpegQuality: Int,
    val maxLongEdgePx: Int?,
) {
    HIGH_QUALITY("high_quality", jpegQuality = 90, maxLongEdgePx = null),
    BALANCED("balanced", jpegQuality = 82, maxLongEdgePx = 2048),
    MAX_SAVING("max_saving", jpegQuality = 70, maxLongEdgePx = 1600),
}

enum class SqueezeProtectionStatus {
    READY,
    ULTRA_HDR_PRESERVABLE,
    PROTECTED_MOTION_PHOTO,
    PROTECTED_ULTRA_HDR_LEGACY_API,
}

enum class SqueezerFilterMode {
    ALL,
    READY_ONLY,
    PROTECTED_ONLY,
}

data class ExifSummary(
    val hasExif: Boolean = false,
    val dateTimeOriginal: String? = null,
    val cameraModel: String? = null,
    val hasGps: Boolean = false,
    val orientation: Int = 1,
)

data class MediaSqueezeCandidate(
    val id: String,
    val name: String,
    val canonicalPath: String,
    val parentFolderPath: String,
    val diskBytes: Long,
    val logicalBytes: Long,
    val lastModifiedEpochMs: Long,
    val extensionLower: String,
    val width: Int,
    val height: Int,
    val isMotionPhoto: Boolean,
    val hasUltraHdrGainmap: Boolean,
    val protectionStatus: SqueezeProtectionStatus,
    val exifSummary: ExifSummary,
) {
    val isAlwaysLocked: Boolean
        get() = protectionStatus == SqueezeProtectionStatus.PROTECTED_MOTION_PHOTO ||
            protectionStatus == SqueezeProtectionStatus.PROTECTED_ULTRA_HDR_LEGACY_API

    val resolutionLabel: String
        get() = if (width > 0 && height > 0) "$width × $height" else "-"
}

data class MediaSqueezerUiSession(
    val volumeLabel: String,
    val candidates: List<MediaSqueezeCandidate>,
    val selectedIds: Set<String>,
    val preset: CompressionPreset = CompressionPreset.BALANCED,
    val protectMotionAndHdr: Boolean = true,
    val backupOriginalToTrash: Boolean = true,
    val filterMode: SqueezerFilterMode = SqueezerFilterMode.ALL,
    val isCompressing: Boolean = false,
    val progress: SqueezerExecutionProgress? = null,
    val lastSummary: SqueezerExecutionSummary? = null,
) {
    fun isCandidateSelectable(candidate: MediaSqueezeCandidate): Boolean {
        if (candidate.isAlwaysLocked) return false
        if (protectMotionAndHdr && candidate.hasUltraHdrGainmap) return false
        return true
    }

    val filteredCandidates: List<MediaSqueezeCandidate>
        get() = when (filterMode) {
            SqueezerFilterMode.ALL -> candidates
            SqueezerFilterMode.READY_ONLY -> candidates.filter { isCandidateSelectable(it) }
            SqueezerFilterMode.PROTECTED_ONLY -> candidates.filter { !isCandidateSelectable(it) }
        }

    val activeSelectedCandidates: List<MediaSqueezeCandidate>
        get() = candidates.filter { it.id in selectedIds && isCandidateSelectable(it) }

    val selectedTotalDiskBytes: Long
        get() = activeSelectedCandidates.sumOf { it.diskBytes }
}

data class SqueezerExecutionProgress(
    val currentIndex: Int,
    val totalCount: Int,
    val activeFileName: String,
)

data class SqueezerExecutionSummary(
    val compressedCount: Int,
    val skippedOptimalCount: Int,
    val skippedProtectedCount: Int,
    val failedCount: Int,
    val originalDiskBytes: Long,
    val finalDiskBytes: Long,
    val backedUpToTrashCount: Int,
) {
    val savedDiskBytes: Long
        get() = (originalDiskBytes - finalDiskBytes).coerceAtLeast(0L)
}
