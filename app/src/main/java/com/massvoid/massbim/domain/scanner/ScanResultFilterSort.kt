package com.massvoid.massbim.domain.scanner

import java.util.Locale

/**
 * Utilitas pemfilteran dan pengurutan real-time untuk hasil pemindaian Jelajah & Alat.
 * Seluruh pencocokan string internal memakai Locale.ROOT.
 */
object ScanResultFilterSort {

    private const val DAY_MS: Long = 86_400_000L

    fun apply(
        items: List<ScanFindingItem>,
        state: ScanFilterSortState,
        nowMs: Long = System.currentTimeMillis(),
    ): List<ScanFindingItem> {
        val normalizedQuery = state.searchQuery.trim().lowercase(Locale.ROOT)

        val filtered = items.filter { item ->
            val zoneMatches = when (state.zoneFilter) {
                ZoneFilter.ALL -> true
                ZoneFilter.SAFE -> item.zone == ScanZone.SAFE
                ZoneFilter.REVIEW -> item.zone == ScanZone.REVIEW
            }
            if (!zoneMatches) return@filter false

            val typeMatches = when (state.typeFilter) {
                FindingTypeFilter.ALL -> true
                FindingTypeFilter.WA_PERSONAL -> item.messengerApp == MessengerApp.WHATSAPP_PERSONAL
                FindingTypeFilter.WA_BUSINESS -> item.messengerApp == MessengerApp.WHATSAPP_BUSINESS
                FindingTypeFilter.TELEGRAM -> item.messengerApp == MessengerApp.TELEGRAM
                FindingTypeFilter.VOICE_NOTES -> item.kind == JunkFindingKind.MESSENGER_VOICE_NOTE
                FindingTypeFilter.STICKERS -> item.kind == JunkFindingKind.MESSENGER_STICKER
                FindingTypeFilter.STATUSES -> item.kind == JunkFindingKind.MESSENGER_STATUS
                FindingTypeFilter.SENT_PROTECTED -> item.kind == JunkFindingKind.MESSENGER_SENT_MEDIA
                FindingTypeFilter.OLD_BACKUPS -> item.kind == JunkFindingKind.MESSENGER_OLD_BACKUP
                FindingTypeFilter.THUMBNAILS -> item.kind == JunkFindingKind.THUMBNAIL_CACHE
                FindingTypeFilter.TEMP_FILES -> item.kind == JunkFindingKind.TEMP_FILE
                FindingTypeFilter.ZERO_BYTE -> item.kind == JunkFindingKind.ZERO_BYTE_FILE
                FindingTypeFilter.EMPTY_FOLDERS -> item.kind == JunkFindingKind.EMPTY_FOLDER
                FindingTypeFilter.ORPHAN_TRASHED -> item.kind == JunkFindingKind.ORPHAN_TRASHED
                FindingTypeFilter.NOMEDIA -> item.kind == JunkFindingKind.NOMEDIA_MARKER
                FindingTypeFilter.LARGE_OLD -> item.kind == JunkFindingKind.LARGE_OR_OLD_FILE
                FindingTypeFilter.DUPLICATE_ORIGINAL -> item.kind == JunkFindingKind.DUPLICATE_ORIGINAL
                FindingTypeFilter.DUPLICATE_COPIES -> item.kind == JunkFindingKind.DUPLICATE_COPY
                FindingTypeFilter.SIMILAR_PHOTOS -> item.kind == JunkFindingKind.SIMILAR_PHOTO
                FindingTypeFilter.BLURRY_PHOTOS -> item.kind == JunkFindingKind.BLURRY_PHOTO
                FindingTypeFilter.APK_OBSOLETE -> item.kind == JunkFindingKind.APK_INSTALLED_OBSOLETE
                FindingTypeFilter.APK_REVIEW -> item.kind == JunkFindingKind.APK_REVIEW
                FindingTypeFilter.CORPSE_FOLDERS -> item.kind == JunkFindingKind.CORPSE_FOLDER
            }
            if (!typeMatches) return@filter false

            if (item.kind == JunkFindingKind.SCREENSHOT_IMAGE &&
                state.screenshotAgeFilter != ScreenshotAgeFilter.ALL
            ) {
                val thresholdDays = when (state.screenshotAgeFilter) {
                    ScreenshotAgeFilter.OLDER_THAN_30_DAYS -> 30L
                    ScreenshotAgeFilter.OLDER_THAN_90_DAYS -> 90L
                    ScreenshotAgeFilter.ALL -> 0L
                }
                val ageMs = if (item.lastModifiedEpochMs > 0L) {
                    (nowMs - item.lastModifiedEpochMs).coerceAtLeast(0L)
                } else {
                    0L
                }
                if (item.lastModifiedEpochMs <= 0L || ageMs < thresholdDays * DAY_MS) {
                    return@filter false
                }
            }

            if (normalizedQuery.isNotEmpty()) {
                val nameMatches = item.name.lowercase(Locale.ROOT).contains(normalizedQuery)
                val pathMatches = item.canonicalPath.lowercase(Locale.ROOT).contains(normalizedQuery)
                val appMatches = item.messengerApp?.label?.lowercase(Locale.ROOT)?.contains(normalizedQuery) == true
                val detailMatches = item.secondaryDetail?.lowercase(Locale.ROOT)?.contains(normalizedQuery) == true
                val badgeMatches = item.groupBadgeLabel?.lowercase(Locale.ROOT)?.contains(normalizedQuery) == true
                if (!nameMatches && !pathMatches && !appMatches && !detailMatches && !badgeMatches) {
                    return@filter false
                }
            }

            true
        }

        return when (state.sortOrder) {
            ScanResultSortOrder.SIZE_DESC -> filtered.sortedWith(
                compareByDescending<ScanFindingItem> { it.diskBytes }
                    .thenByDescending { it.logicalBytes }
                    .thenBy { it.name.lowercase(Locale.ROOT) },
            )
            ScanResultSortOrder.OLDEST_FIRST -> filtered.sortedWith(
                compareBy<ScanFindingItem> { it.lastModifiedEpochMs }
                    .thenByDescending { it.diskBytes }
                    .thenBy { it.name.lowercase(Locale.ROOT) },
            )
            ScanResultSortOrder.NAME_ASC -> filtered.sortedWith(
                compareBy<ScanFindingItem> { it.name.lowercase(Locale.ROOT) }
                    .thenBy { it.canonicalPath.lowercase(Locale.ROOT) },
            )
        }
    }
}
