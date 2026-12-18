package com.massbim.massvoid.domain.swiper

import com.massbim.massvoid.domain.WhitelistMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeDeclutterEngineTest {

    private fun sampleItem(
        id: String,
        path: String,
        diskBytes: Long,
        modifiedMs: Long,
        bucket: SwipeSourceFilter = SwipeDeckItem.classifySourceBucket(path),
    ): SwipeDeckItem {
        val lastSlash = path.lastIndexOf('/')
        val name = path.substring(lastSlash + 1)
        val parent = path.substring(0, lastSlash)
        return SwipeDeckItem(
            id = id,
            name = name,
            canonicalPath = path,
            parentFolderPath = parent,
            diskBytes = diskBytes,
            logicalBytes = diskBytes,
            lastModifiedEpochMs = modifiedMs,
            extensionLower = "jpg",
            sourceBucket = bucket,
            resolutionLabel = "1920 × 1080",
        )
    }

    @Test
    fun `applyDecision and stacked undo transition Keep Trash Skip accurately`() {
        val cam = sampleItem("1", "/storage/emulated/0/DCIM/Camera/cam.jpg", 4096L, 3000L)
        val shot = sampleItem("2", "/storage/emulated/0/Pictures/Screenshots/shot.png", 8192L, 2000L)
        val wa = sampleItem("3", "/storage/emulated/0/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/wa.jpg", 2048L, 1000L)

        var state = SwipeDeclutterEngine.createSession("Internal", listOf(cam, shot, wa))
        assertEquals("1", state.currentItem?.id)
        assertEquals("2", state.nextItem?.id)
        assertFalse(state.canUndo)

        // Geser kiri (Trash) item 1 -> pindah ke item 2
        state = SwipeDeclutterEngine.applyDecision(state, SwipeDecision.TRASH)
        assertTrue(state.canUndo)
        assertEquals(setOf("1"), state.trashedQueueIds)
        assertEquals("2", state.currentItem?.id)

        // Lewati (Skip) item 2 -> pindah ke item 3
        state = SwipeDeclutterEngine.applyDecision(state, SwipeDecision.SKIP)
        assertEquals(setOf("2"), state.skippedIds)
        assertEquals("3", state.currentItem?.id)

        // Geser kanan (Keep) item 3 -> sesi selesai
        state = SwipeDeclutterEngine.applyDecision(state, SwipeDecision.KEEP)
        assertTrue(state.isSessionComplete)
        assertNull(state.currentItem)
        assertEquals(1, state.keptCount)
        assertEquals(1, state.markedForTrashItems.size)
        assertEquals(4096L, state.markedForTrashDiskBytes)

        // Undo item 3 -> kembali ke item 3
        state = SwipeDeclutterEngine.undoLastDecision(state)
        assertFalse(state.isSessionComplete)
        assertEquals("3", state.currentItem?.id)
        assertEquals(0, state.keptCount)

        // Undo item 2 -> kembali ke item 2
        state = SwipeDeclutterEngine.undoLastDecision(state)
        assertEquals("2", state.currentItem?.id)
        assertTrue(state.skippedIds.isEmpty())

        // Reset mengembalikan semua keputusan
        state = SwipeDeclutterEngine.resetSessionDecisions(state)
        assertEquals("1", state.currentItem?.id)
        assertFalse(state.canUndo)
        assertTrue(state.trashedQueueIds.isEmpty())
    }

    @Test
    fun `source filter, sort order, whitelist folder exclusion, and Trash conversion stay consistent`() {
        val camNewSmall = sampleItem("cam_new", "/sdcard/DCIM/Camera/new.jpg", 4_000L, 5000L)
        val camOldLarge = sampleItem("cam_old", "/sdcard/DCIM/Camera/old.jpg", 12_000L, 1000L)
        val shotItem = sampleItem("shot", "/sdcard/DCIM/Screenshots/s1.png", 9_000L, 4000L)
        val waItem = sampleItem("wa", "/sdcard/WhatsApp/Media/WhatsApp Images/m1.jpg", 3_000L, 3000L)

        assertEquals(SwipeSourceFilter.CAMERA_PHOTOS, camNewSmall.sourceBucket)
        assertEquals(SwipeSourceFilter.SCREENSHOTS, shotItem.sourceBucket)
        assertEquals(SwipeSourceFilter.MESSENGER_MEDIA, waItem.sourceBucket)

        var state = SwipeDeclutterEngine.createSession(
            volumeLabel = "Internal",
            items = listOf(camNewSmall, camOldLarge, shotItem, waItem),
        )

        // Filter ke CAMERA_PHOTOS dan urutkan LARGEST_FIRST
        state = SwipeDeclutterEngine.updateFilter(state, SwipeSourceFilter.CAMERA_PHOTOS)
        state = SwipeDeclutterEngine.updateSortOrder(state, SwipeDeckSortOrder.LARGEST_FIRST)
        assertEquals(listOf("cam_old", "cam_new"), state.filteredDeck.map { it.id })

        // Tandai cam_old ke Trash lalu konversi ke ScanFindingItem untuk HybridTrashEngine
        state = SwipeDeclutterEngine.applyDecision(state, SwipeDecision.TRASH)
        val finding = state.markedForTrashItems.single().toScanFindingItem()
        assertEquals(camOldLarge.canonicalPath, finding.canonicalPath)
        assertFalse(finding.isDefaultChecked)

        // Lindungi folder DCIM/Camera -> kedua foto kamera keluar tanpa mempengaruhi screenshot/WA
        state = SwipeDeclutterEngine.excludeProtectedFolder(
            state = state,
            protectedCanonicalPath = WhitelistMatcher.normalizePath("/sdcard/DCIM/Camera"),
        )
        state = SwipeDeclutterEngine.updateFilter(state, SwipeSourceFilter.ALL_MEDIA)
        assertEquals(setOf("shot", "wa"), state.allItems.map { it.id }.toSet())
        assertTrue(state.markedForTrashItems.isEmpty())
    }
}
