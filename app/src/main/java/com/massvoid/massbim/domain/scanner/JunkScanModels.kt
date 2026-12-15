package com.massvoid.massbim.domain.scanner

import java.util.Locale

enum class ScanZone {
    SAFE,
    REVIEW,
}

enum class ExploreToolCategory(val id: String) {
    SAFE_JUNK("safe_junk"),
    MESSENGER_CLEANER("messenger_cleaner"),
    LARGE_OLD_FILES("large_old_files"),
    NOMEDIA_AUDITOR("nomedia_auditor"),
    ALL("all_tools"),
}

enum class JunkFindingKind {
    THUMBNAIL_CACHE,
    TEMP_FILE,
    ZERO_BYTE_FILE,
    EMPTY_FOLDER,
    ORPHAN_TRASHED,
    NOMEDIA_MARKER,
    LARGE_OR_OLD_FILE,
    MESSENGER_VOICE_NOTE,
    MESSENGER_STICKER,
    MESSENGER_STATUS,
    MESSENGER_OLD_BACKUP,
    MESSENGER_MEDIA,
    MESSENGER_SENT_MEDIA,
}

enum class MessengerApp(
    val id: String,
    val label: String,
    val packageName: String,
) {
    WHATSAPP_PERSONAL("wa_personal", "WA Pribadi", "com.whatsapp"),
    WHATSAPP_BUSINESS("wa_business", "WA Business", "com.whatsapp.w4b"),
    TELEGRAM("telegram", "Telegram", "org.telegram.messenger"),
}

enum class PreviewMediaType {
    IMAGE,
    AUDIO,
    OTHER,
}

data class LargeOldFilterConfig(
    val minLargeSizeBytes: Long = DEFAULT_LARGE_SIZE_BYTES,
    val minOldAgeDays: Int = DEFAULT_OLD_AGE_DAYS,
) {
    companion object {
        const val DEFAULT_LARGE_SIZE_BYTES: Long = 50_000_000L
        const val DEFAULT_OLD_AGE_DAYS: Int = 180
    }
}

data class ScanFindingItem(
    val id: String,
    val name: String,
    val canonicalPath: String,
    val parentFolderPath: String,
    val diskBytes: Long,
    val logicalBytes: Long,
    val lastModifiedEpochMs: Long,
    val isDirectory: Boolean,
    val zone: ScanZone,
    val toolCategory: ExploreToolCategory,
    val kind: JunkFindingKind,
    val messengerApp: MessengerApp? = null,
    val previewType: PreviewMediaType = PreviewMediaType.OTHER,
    val extensionLower: String = "",
    val warningReason: String? = null,
    val isDefaultChecked: Boolean = (zone == ScanZone.SAFE),
)

data class ExploreScanResult(
    val toolCategory: ExploreToolCategory,
    val volumeLabel: String,
    val items: List<ScanFindingItem>,
    val scannedFilesCount: Int,
    val skippedProtectedCount: Int,
    val durationMs: Long,
    val completedAtEpochMs: Long,
) {
    val safeItemsCount: Int
        get() = items.count { it.zone == ScanZone.SAFE }

    val reviewItemsCount: Int
        get() = items.count { it.zone == ScanZone.REVIEW }

    val safeTotalDiskBytes: Long
        get() = items.filter { it.zone == ScanZone.SAFE }.sumOf { it.diskBytes }

    val reviewTotalDiskBytes: Long
        get() = items.filter { it.zone == ScanZone.REVIEW }.sumOf { it.diskBytes }
}

enum class ZoneFilter {
    ALL,
    SAFE,
    REVIEW,
}

enum class ScanResultSortOrder {
    SIZE_DESC,
    OLDEST_FIRST,
    NAME_ASC,
}

enum class FindingTypeFilter {
    ALL,
    WA_PERSONAL,
    WA_BUSINESS,
    TELEGRAM,
    VOICE_NOTES,
    STICKERS,
    STATUSES,
    SENT_PROTECTED,
    OLD_BACKUPS,
    THUMBNAILS,
    TEMP_FILES,
    ZERO_BYTE,
    EMPTY_FOLDERS,
    ORPHAN_TRASHED,
    NOMEDIA,
    LARGE_OLD,
}

data class ScanFilterSortState(
    val searchQuery: String = "",
    val zoneFilter: ZoneFilter = ZoneFilter.ALL,
    val typeFilter: FindingTypeFilter = FindingTypeFilter.ALL,
    val sortOrder: ScanResultSortOrder = ScanResultSortOrder.SIZE_DESC,
)

object MediaTypeClassifier {
    private val IMAGE_EXTENSIONS = setOf(
        "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif",
    )
    private val AUDIO_EXTENSIONS = setOf(
        "opus", "ogg", "oga", "m4a", "aac", "mp3", "wav", "amr", "3ga",
    )

    fun extractExtensionLower(fileName: String): String {
        val dotIndex = fileName.lastIndexOf('.')
        if (dotIndex < 0 || dotIndex == fileName.length - 1) return ""
        return fileName.substring(dotIndex + 1).lowercase(Locale.ROOT)
    }

    fun classifyPreviewType(fileName: String, isDirectory: Boolean): PreviewMediaType {
        if (isDirectory) return PreviewMediaType.OTHER
        val ext = extractExtensionLower(fileName)
        return when {
            ext in IMAGE_EXTENSIONS -> PreviewMediaType.IMAGE
            ext in AUDIO_EXTENSIONS -> PreviewMediaType.AUDIO
            else -> PreviewMediaType.OTHER
        }
    }
}
