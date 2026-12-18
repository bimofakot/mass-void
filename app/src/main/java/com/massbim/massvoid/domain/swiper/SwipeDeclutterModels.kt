package com.massbim.massvoid.domain.swiper

import com.massbim.massvoid.domain.scanner.ExploreToolCategory
import com.massbim.massvoid.domain.scanner.JunkFindingKind
import com.massbim.massvoid.domain.scanner.MediaTypeClassifier
import com.massbim.massvoid.domain.scanner.PreviewMediaType
import com.massbim.massvoid.domain.scanner.ScanFindingItem
import com.massbim.massvoid.domain.scanner.ScanZone
import java.util.Locale

enum class SwipeSourceFilter(val id: String) {
    ALL_MEDIA("all_media"),
    CAMERA_PHOTOS("camera_photos"),
    SCREENSHOTS("screenshots"),
    MESSENGER_MEDIA("messenger_media"),
}

enum class SwipeDeckSortOrder(val id: String) {
    NEWEST_FIRST("newest"),
    LARGEST_FIRST("largest"),
    OLDEST_FIRST("oldest"),
}

enum class SwipeDecision {
    KEEP,
    TRASH,
    SKIP,
}

data class SwipeDeckItem(
    val id: String,
    val name: String,
    val canonicalPath: String,
    val parentFolderPath: String,
    val diskBytes: Long,
    val logicalBytes: Long,
    val lastModifiedEpochMs: Long,
    val extensionLower: String,
    val sourceBucket: SwipeSourceFilter,
    val resolutionLabel: String? = null,
) {
    fun toScanFindingItem(): ScanFindingItem {
        return ScanFindingItem(
            id = canonicalPath,
            name = name,
            canonicalPath = canonicalPath,
            parentFolderPath = parentFolderPath,
            diskBytes = diskBytes,
            logicalBytes = logicalBytes,
            lastModifiedEpochMs = lastModifiedEpochMs,
            isDirectory = false,
            zone = ScanZone.REVIEW,
            toolCategory = ExploreToolCategory.SWIPE_DECLUTTER,
            kind = JunkFindingKind.SWIPE_DECLUTTER_MEDIA,
            previewType = PreviewMediaType.IMAGE,
            extensionLower = extensionLower,
            warningReason = "Ditandai lewat Swipe Declutter untuk dipindahkan ke Hybrid Safe Trash.",
            isDefaultChecked = false,
            groupBadgeLabel = when (sourceBucket) {
                SwipeSourceFilter.CAMERA_PHOTOS -> "Kamera & DCIM"
                SwipeSourceFilter.SCREENSHOTS -> "Screenshot"
                SwipeSourceFilter.MESSENGER_MEDIA -> "Media Messenger"
                SwipeSourceFilter.ALL_MEDIA -> "Foto & Gambar"
            },
            secondaryDetail = resolutionLabel,
        )
    }

    companion object {
        fun classifySourceBucket(canonicalPath: String): SwipeSourceFilter {
            val normalized = canonicalPath.lowercase(Locale.ROOT).replace('\\', '/')
            return when {
                normalized.contains("/screenshot") ||
                    normalized.contains("/screen_shot") ||
                    normalized.contains("/tangkapan layar") -> SwipeSourceFilter.SCREENSHOTS
                normalized.contains("/whatsapp") ||
                    normalized.contains("/telegram") -> SwipeSourceFilter.MESSENGER_MEDIA
                normalized.contains("/dcim/") ||
                    normalized.contains("/camera") -> SwipeSourceFilter.CAMERA_PHOTOS
                else -> SwipeSourceFilter.ALL_MEDIA
            }
        }
    }
}

data class SwipeDecisionRecord(
    val item: SwipeDeckItem,
    val decision: SwipeDecision,
)

data class SwipeDeclutterSessionState(
    val volumeLabel: String,
    val allItems: List<SwipeDeckItem>,
    val activeFilter: SwipeSourceFilter = SwipeSourceFilter.ALL_MEDIA,
    val sortOrder: SwipeDeckSortOrder = SwipeDeckSortOrder.NEWEST_FIRST,
    val currentIndex: Int = 0,
    val historyStack: List<SwipeDecisionRecord> = emptyList(),
    val trashedQueueIds: Set<String> = emptySet(),
    val keptIds: Set<String> = emptySet(),
    val skippedIds: Set<String> = emptySet(),
    val isRefreshing: Boolean = false,
) {
    val filteredDeck: List<SwipeDeckItem>
        get() {
            val byFilter = if (activeFilter == SwipeSourceFilter.ALL_MEDIA) {
                allItems
            } else {
                allItems.filter { it.sourceBucket == activeFilter }
            }
            return when (sortOrder) {
                SwipeDeckSortOrder.NEWEST_FIRST -> byFilter.sortedWith(
                    compareByDescending<SwipeDeckItem> { it.lastModifiedEpochMs }
                        .thenByDescending { it.diskBytes },
                )
                SwipeDeckSortOrder.LARGEST_FIRST -> byFilter.sortedWith(
                    compareByDescending<SwipeDeckItem> { it.diskBytes }
                        .thenByDescending { it.lastModifiedEpochMs },
                )
                SwipeDeckSortOrder.OLDEST_FIRST -> byFilter.sortedWith(
                    compareBy<SwipeDeckItem> { it.lastModifiedEpochMs }
                        .thenByDescending { it.diskBytes },
                )
            }
        }

    val unreviewedDeck: List<SwipeDeckItem>
        get() {
            val decided = trashedQueueIds + keptIds + skippedIds
            return filteredDeck.filter { it.id !in decided }
        }

    val totalFilteredCount: Int
        get() = filteredDeck.size

    val currentItem: SwipeDeckItem?
        get() = unreviewedDeck.firstOrNull()

    val nextItem: SwipeDeckItem?
        get() = unreviewedDeck.getOrNull(1)

    val canUndo: Boolean
        get() = historyStack.isNotEmpty()

    val reviewedInFilteredCount: Int
        get() = (filteredDeck.size - unreviewedDeck.size).coerceAtLeast(0)

    val isSessionComplete: Boolean
        get() = filteredDeck.isNotEmpty() && unreviewedDeck.isEmpty()

    val markedForTrashItems: List<SwipeDeckItem>
        get() = allItems.filter { it.id in trashedQueueIds }

    val markedForTrashDiskBytes: Long
        get() = markedForTrashItems.sumOf { it.diskBytes }

    val keptCount: Int
        get() = keptIds.size
}

object SwipeMediaExtensions {
    val SUPPORTED_IMAGE_EXTENSIONS: Set<String> = setOf(
        "jpg", "jpeg", "png", "webp", "heic", "heif", "bmp", "gif",
    )

    fun isSupportedImage(fileName: String): Boolean {
        return MediaTypeClassifier.extractExtensionLower(fileName) in SUPPORTED_IMAGE_EXTENSIONS
    }
}
