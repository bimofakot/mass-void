package com.massbim.massvoid.domain.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import com.massbim.massvoid.data.local.MassVoidDatabase
import com.massbim.massvoid.domain.WhitelistMatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DHashCalculatorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var database: MassVoidDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = MassVoidDatabase.buildInMemoryForTest(context)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `computeSampleSize targets around 64x64 safely without OOM`() {
        assertEquals(1, DHashCalculator.computeSampleSize(64, 64))
        assertEquals(2, DHashCalculator.computeSampleSize(128, 128))
        assertEquals(16, DHashCalculator.computeSampleSize(1024, 1024))
        assertEquals(32, DHashCalculator.computeSampleSize(4096, 3072))
    }

    @Test
    fun `hammingDistance returns 0 for identical, low for similar, and high for opposite gradients`() {
        val root = tempFolder.newFolder("dhash_imgs")

        val baseBitmap = createHorizontalGradientBitmap(128, 128, leftToRight = true)
        val similarBitmap = createHorizontalGradientBitmap(128, 128, leftToRight = true, addSmallBadge = true)
        val oppositeBitmap = createHorizontalGradientBitmap(128, 128, leftToRight = false)

        val baseFile = savePng(File(root, "base.png"), baseBitmap)
        val copyFile = savePng(File(root, "copy.png"), baseBitmap)
        val similarFile = savePng(File(root, "similar.png"), similarBitmap)
        val oppositeFile = savePng(File(root, "opposite.png"), oppositeBitmap)

        baseBitmap.recycle()
        similarBitmap.recycle()
        oppositeBitmap.recycle()

        val resBase = DHashCalculator.analyzeImage(baseFile)!!
        val resCopy = DHashCalculator.analyzeImage(copyFile)!!
        val resSimilar = DHashCalculator.analyzeImage(similarFile)!!
        val resOpposite = DHashCalculator.analyzeImage(oppositeFile)!!

        assertEquals(0, DHashCalculator.hammingDistance(resBase.dHash64, resCopy.dHash64))
        val similarDist = DHashCalculator.hammingDistance(resBase.dHash64, resSimilar.dHash64)
        val oppositeDist = DHashCalculator.hammingDistance(resBase.dHash64, resOpposite.dHash64)

        assertTrue("Expected similar distance <= 5 but was $similarDist", similarDist <= 5)
        assertTrue("Expected opposite distance >= 32 but was $oppositeDist", oppositeDist >= 32)
    }

    @Test
    fun `SimilarPhotoFinder clusters similar photos, detects blurry photos, persists dHash64 to Room3, and marks all REVIEW`() = runTest {
        val root = tempFolder.newFolder("similar_finder_root")
        val dcim = File(root, "DCIM").apply { assertTrue(mkdirs()) }

        // Dua foto mirip (gradien halus dengan sedikit variasi)
        val grad1 = createHorizontalGradientBitmap(128, 128, leftToRight = true)
        val grad2 = createHorizontalGradientBitmap(128, 128, leftToRight = true, addSmallBadge = true)
        val sim1 = savePng(File(dcim, "burst_1.png"), grad1)
        val sim2 = savePng(File(dcim, "burst_2.png"), grad2)
        grad1.recycle()
        grad2.recycle()

        // Satu foto tajam pola checkerboard kontras tinggi (varians tepi tinggi, tidak mirip dengan gradien)
        val sharpChecker = createCheckerboardBitmap(128, 128, blockSize = 8)
        val sharpFile = savePng(File(dcim, "sharp_pattern.png"), sharpChecker)
        sharpChecker.recycle()

        // Satu foto buram / polos (varians tepi mendekati 0)
        val blurrySolid = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(120, 125, 130))
        }
        val blurryFile = savePng(File(dcim, "blurry.png"), blurrySolid)
        blurrySolid.recycle()

        val finder = SimilarPhotoFinder(
            fileHashCacheDao = database.fileHashCacheDao(),
            nowMsProvider = { 1_765_900_000_000L },
        )

        val result = finder.analyze(
            rootDirectory = root,
            volumeLabel = "Internal",
            whitelistedPaths = emptySet(),
        )

        val byPath = result.items.associateBy { it.canonicalPath }
        assertTrue(WhitelistMatcher.toCanonicalPath(sim1) in byPath)
        assertTrue(WhitelistMatcher.toCanonicalPath(sim2) in byPath)
        assertTrue(WhitelistMatcher.toCanonicalPath(blurryFile) in byPath)
        assertFalse(WhitelistMatcher.toCanonicalPath(sharpFile) in byPath)

        // Seluruh hasil wajib masuk ScanZone.REVIEW & tidak tercentang otomatis
        assertTrue(result.items.all { it.zone == ScanZone.REVIEW && !it.isDefaultChecked })

        // Pastikan dHash64 tersimpan di FileHashCacheEntity
        val cachedSim1 = database.fileHashCacheDao().getByPath(WhitelistMatcher.toCanonicalPath(sim1))
        assertNotNull(cachedSim1?.dHash64)
    }

    private fun createHorizontalGradientBitmap(
        width: Int,
        height: Int,
        leftToRight: Boolean,
        addSmallBadge: Boolean = false,
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val ratio = if (leftToRight) x.toFloat() / width else (width - 1 - x).toFloat() / width
                val v = (ratio * 255f).toInt().coerceIn(0, 255)
                bitmap.setPixel(x, y, Color.rgb(v, v, v))
            }
        }
        if (addSmallBadge) {
            val canvas = Canvas(bitmap)
            val paint = Paint().apply { color = Color.rgb(200, 200, 200) }
            canvas.drawRect(8f, 8f, 18f, 18f, paint)
        }
        return bitmap
    }

    private fun createCheckerboardBitmap(width: Int, height: Int, blockSize: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val isWhite = ((x / blockSize) + (y / blockSize)) % 2 == 0
                bitmap.setPixel(x, y, if (isWhite) Color.WHITE else Color.BLACK)
            }
        }
        return bitmap
    }

    private fun savePng(target: File, bitmap: Bitmap): File {
        FileOutputStream(target).use { out ->
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
        }
        return target
    }
}
