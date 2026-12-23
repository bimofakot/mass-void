package com.massbim.massvoid.domain.squeezer

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Gainmap
import android.media.ExifInterface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PhotoMetadataProtectorTest {

    private fun createSolidBitmap(width: Int, height: Int, color: Int): Bitmap {
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            eraseColor(color)
        }
    }

    @Test
    fun `orientedDimensionsForExif swaps width and height for 90, 270, transpose, and transverse`() {
        assertEquals(300 to 400, PhotoMetadataProtector.orientedDimensionsForExif(400, 300, ExifInterface.ORIENTATION_ROTATE_90))
        assertEquals(300 to 400, PhotoMetadataProtector.orientedDimensionsForExif(400, 300, ExifInterface.ORIENTATION_ROTATE_270))
        assertEquals(300 to 400, PhotoMetadataProtector.orientedDimensionsForExif(400, 300, ExifInterface.ORIENTATION_TRANSPOSE))
        assertEquals(300 to 400, PhotoMetadataProtector.orientedDimensionsForExif(400, 300, ExifInterface.ORIENTATION_TRANSVERSE))
        assertEquals(400 to 300, PhotoMetadataProtector.orientedDimensionsForExif(400, 300, ExifInterface.ORIENTATION_ROTATE_180))
        assertEquals(400 to 300, PhotoMetadataProtector.orientedDimensionsForExif(400, 300, ExifInterface.ORIENTATION_NORMAL))
    }

    @Test
    fun `preserveGainmapIfSupported keeps exact aspect ratio for 90 and 270 degree rotated Ultra HDR photos`() {
        val rawSource = createSolidBitmap(width = 400, height = 200, color = Color.BLUE)
        val rawGainContents = createSolidBitmap(width = 100, height = 50, color = Color.WHITE)
        rawSource.gainmap = Gainmap(rawGainContents).apply {
            setRatioMax(4f, 4f, 4f)
            setRatioMin(1f, 1f, 1f)
        }

        // Setelah rotasi 90° -> 200x400, lalu downscale 0.5x -> target 100x200
        val target90 = createSolidBitmap(width = 100, height = 200, color = Color.BLUE)
        val preserved90 = PhotoMetadataProtector.preserveGainmapIfSupported(
            sourceBitmap = rawSource,
            targetBitmap = target90,
            orientation = ExifInterface.ORIENTATION_ROTATE_90,
            sdkInt = 35,
        )
        assertTrue(preserved90)
        val gain90 = target90.gainmap
        assertNotNull(gain90)
        assertEquals(25, gain90!!.gainmapContents.width)
        assertEquals(50, gain90.gainmapContents.height)

        // Rotasi 270° tanpa downscale -> target 200x400, gainmap harus tetap 50x100
        val target270 = createSolidBitmap(width = 200, height = 400, color = Color.BLUE)
        val preserved270 = PhotoMetadataProtector.preserveGainmapIfSupported(
            sourceBitmap = rawSource,
            targetBitmap = target270,
            orientation = ExifInterface.ORIENTATION_ROTATE_270,
            sdkInt = 35,
        )
        assertTrue(preserved270)
        val gain270 = target270.gainmap
        assertNotNull(gain270)
        assertEquals(50, gain270!!.gainmapContents.width)
        assertEquals(100, gain270.gainmapContents.height)

        // Legacy API (< 34) tetap false
        val legacyTarget = createSolidBitmap(width = 100, height = 200, color = Color.BLUE)
        assertFalse(
            PhotoMetadataProtector.preserveGainmapIfSupported(
                sourceBitmap = rawSource,
                targetBitmap = legacyTarget,
                orientation = ExifInterface.ORIENTATION_ROTATE_90,
                sdkInt = 33,
            ),
        )

        rawSource.recycle()
        target90.recycle()
        target270.recycle()
        legacyTarget.recycle()
    }

    @Test
    fun `preserveGainmapDetailed skips safely with reason when dimensions or orientation cannot be reconstructed`() {
        val rawSource = createSolidBitmap(width = 400, height = 200, color = Color.RED)
        rawSource.gainmap = Gainmap(createSolidBitmap(width = 100, height = 50, color = Color.WHITE))

        // Target landscape (200x100) untuk orientasi ROTATE_90 yang seharusnya portrait -> harus ditolak aman
        val mismatchedTarget = createSolidBitmap(width = 200, height = 100, color = Color.RED)
        val mismatchOutcome = PhotoMetadataProtector.preserveGainmapDetailed(
            sourceBitmap = rawSource,
            targetBitmap = mismatchedTarget,
            orientation = ExifInterface.ORIENTATION_ROTATE_90,
            sdkInt = 35,
        )
        assertFalse(mismatchOutcome.preserved)
        assertTrue(mismatchOutcome.skipReason?.contains("Inconsistent") == true)
        assertNull(mismatchedTarget.gainmap)

        // Orientasi EXIF tak dikenal -> harus ditolak aman
        val validTarget = createSolidBitmap(width = 200, height = 400, color = Color.RED)
        val invalidOrientOutcome = PhotoMetadataProtector.preserveGainmapDetailed(
            sourceBitmap = rawSource,
            targetBitmap = validTarget,
            orientation = 99,
            sdkInt = 35,
        )
        assertFalse(invalidOrientOutcome.preserved)
        assertTrue(invalidOrientOutcome.skipReason?.contains("Unsupported EXIF orientation") == true)
        assertNull(validTarget.gainmap)

        rawSource.recycle()
        mismatchedTarget.recycle()
        validTarget.recycle()
    }
}
