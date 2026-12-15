package com.massvoid.massbim.domain.scanner

import org.junit.Assert.assertEquals
import org.junit.Test

class ScanResultFilterSortTest {

    private val sampleItems = listOf(
        ScanFindingItem(
            id = "/storage/emulated/0/Download/alpha.tmp",
            name = "alpha.tmp",
            canonicalPath = "/storage/emulated/0/Download/alpha.tmp",
            parentFolderPath = "/storage/emulated/0/Download",
            diskBytes = 4_096L,
            logicalBytes = 1_200L,
            lastModifiedEpochMs = 300_000L,
            isDirectory = false,
            zone = ScanZone.SAFE,
            toolCategory = ExploreToolCategory.SAFE_JUNK,
            kind = JunkFindingKind.TEMP_FILE,
        ),
        ScanFindingItem(
            id = "/storage/emulated/0/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/Sent/zebra_cam.jpg",
            name = "zebra_cam.jpg",
            canonicalPath = "/storage/emulated/0/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/Sent/zebra_cam.jpg",
            parentFolderPath = "/storage/emulated/0/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/Sent",
            diskBytes = 2_048_000L,
            logicalBytes = 2_000_000L,
            lastModifiedEpochMs = 100_000L,
            isDirectory = false,
            zone = ScanZone.REVIEW,
            toolCategory = ExploreToolCategory.MESSENGER_CLEANER,
            kind = JunkFindingKind.MESSENGER_SENT_MEDIA,
            messengerApp = MessengerApp.WHATSAPP_PERSONAL,
            isDefaultChecked = false,
        ),
        ScanFindingItem(
            id = "/storage/emulated/0/Telegram/Telegram Audio/voice_02.ogg",
            name = "voice_02.ogg",
            canonicalPath = "/storage/emulated/0/Telegram/Telegram Audio/voice_02.ogg",
            parentFolderPath = "/storage/emulated/0/Telegram/Telegram Audio",
            diskBytes = 512_000L,
            logicalBytes = 510_000L,
            lastModifiedEpochMs = 200_000L,
            isDirectory = false,
            zone = ScanZone.SAFE,
            toolCategory = ExploreToolCategory.MESSENGER_CLEANER,
            kind = JunkFindingKind.MESSENGER_VOICE_NOTE,
            messengerApp = MessengerApp.TELEGRAM,
            previewType = PreviewMediaType.AUDIO,
        ),
    )

    @Test
    fun `filters by zone, messenger app, and search query case-insensitively`() {
        val safeOnly = ScanResultFilterSort.apply(
            items = sampleItems,
            state = ScanFilterSortState(zoneFilter = ZoneFilter.SAFE),
        )
        assertEquals(2, safeOnly.size)

        val reviewOnly = ScanResultFilterSort.apply(
            items = sampleItems,
            state = ScanFilterSortState(zoneFilter = ZoneFilter.REVIEW),
        )
        assertEquals(listOf("zebra_cam.jpg"), reviewOnly.map { it.name })

        val telegramQuery = ScanResultFilterSort.apply(
            items = sampleItems,
            state = ScanFilterSortState(searchQuery = "TELEGRAM"),
        )
        assertEquals(listOf("voice_02.ogg"), telegramQuery.map { it.name })

        val sentType = ScanResultFilterSort.apply(
            items = sampleItems,
            state = ScanFilterSortState(typeFilter = FindingTypeFilter.SENT_PROTECTED),
        )
        assertEquals(listOf("zebra_cam.jpg"), sentType.map { it.name })
    }

    @Test
    fun `sorts real-time by largest size, oldest timestamp, and alphabetical name`() {
        val bySize = ScanResultFilterSort.apply(
            items = sampleItems,
            state = ScanFilterSortState(sortOrder = ScanResultSortOrder.SIZE_DESC),
        )
        assertEquals(listOf("zebra_cam.jpg", "voice_02.ogg", "alpha.tmp"), bySize.map { it.name })

        val byOldest = ScanResultFilterSort.apply(
            items = sampleItems,
            state = ScanFilterSortState(sortOrder = ScanResultSortOrder.OLDEST_FIRST),
        )
        assertEquals(listOf("zebra_cam.jpg", "voice_02.ogg", "alpha.tmp"), byOldest.map { it.name })

        val byName = ScanResultFilterSort.apply(
            items = sampleItems,
            state = ScanFilterSortState(sortOrder = ScanResultSortOrder.NAME_ASC),
        )
        assertEquals(listOf("alpha.tmp", "voice_02.ogg", "zebra_cam.jpg"), byName.map { it.name })
    }
}
