package com.massbim.massvoid.domain.scanner

import android.content.Context
import android.os.Environment
import androidx.test.core.app.ApplicationProvider
import com.massbim.massvoid.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StorageVolumeDetectorTest {

    @Test
    fun `isEligibleVolume excludes read-only and phantom non-removable entries`() {
        assertFalse(
            StorageVolumeDetector.isEligibleVolume(
                state = Environment.MEDIA_MOUNTED_READ_ONLY,
                isPrimary = false,
                isRemovable = true,
                uuid = "1A2B-3C4D",
            ),
        )
        assertFalse(
            StorageVolumeDetector.isEligibleVolume(
                state = Environment.MEDIA_UNMOUNTED,
                isPrimary = false,
                isRemovable = true,
                uuid = "1A2B-3C4D",
            ),
        )
        assertFalse(
            StorageVolumeDetector.isEligibleVolume(
                state = Environment.MEDIA_MOUNTED,
                isPrimary = false,
                isRemovable = false,
                uuid = null,
            ),
        )
        assertTrue(
            StorageVolumeDetector.isEligibleVolume(
                state = Environment.MEDIA_MOUNTED,
                isPrimary = true,
                isRemovable = false,
                uuid = null,
            ),
        )
        assertTrue(
            StorageVolumeDetector.isEligibleVolume(
                state = Environment.MEDIA_MOUNTED,
                isPrimary = false,
                isRemovable = true,
                uuid = "1A2B-3C4D",
            ),
        )
    }

    @Test
    fun `resolveFriendlyVolumeLabel replaces raw system names and chipset IDs with readable labels`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val internalLabel = context.getString(R.string.home_volume_internal)
        val removableLabel = context.getString(R.string.home_volume_removable)

        assertEquals(
            internalLabel,
            StorageVolumeDetector.resolveFriendlyVolumeLabel(
                context = context,
                rawDescription = "Internal shared storage",
                isPrimary = true,
                uuid = null,
            ),
        )
        assertEquals(
            removableLabel,
            StorageVolumeDetector.resolveFriendlyVolumeLabel(
                context = context,
                rawDescription = "android",
                isPrimary = false,
                uuid = null,
            ),
        )
        assertEquals(
            removableLabel,
            StorageVolumeDetector.resolveFriendlyVolumeLabel(
                context = context,
                rawDescription = "caf-999",
                isPrimary = false,
                uuid = null,
            ),
        )
        assertEquals(
            removableLabel,
            StorageVolumeDetector.resolveFriendlyVolumeLabel(
                context = context,
                rawDescription = "1A2B-3C4D",
                isPrimary = false,
                uuid = "1A2B-3C4D",
            ),
        )
        assertEquals(
            "SanDisk 64GB",
            StorageVolumeDetector.resolveFriendlyVolumeLabel(
                context = context,
                rawDescription = "SanDisk 64GB",
                isPrimary = false,
                uuid = "1A2B-3C4D",
            ),
        )
        assertNull(StorageVolumeDetector.sanitizeRemovableDescription("emulated", null))
        assertNull(StorageVolumeDetector.sanitizeRemovableDescription("9016-4EF8", "9016-4EF8"))
    }
}
