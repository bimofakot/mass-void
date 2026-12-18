package com.massbim.massvoid.domain.squeezer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.ExifInterface
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import com.massbim.massvoid.data.local.MassVoidDatabase
import com.massbim.massvoid.data.preferences.MassVoidPreferencesRepository
import com.massbim.massvoid.domain.WhitelistMatcher
import com.massbim.massvoid.domain.trash.TrashItemState
import com.massbim.massvoid.domain.trash.TrashManifestJournalManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MediaSqueezerEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var database: MassVoidDatabase
    private lateinit var preferencesRepository: MassVoidPreferencesRepository
    private lateinit var volumeRoot: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = MassVoidDatabase.buildInMemoryForTest(context)
        preferencesRepository = MassVoidPreferencesRepository(context)
        volumeRoot = tempFolder.newFolder("squeezer_vol")
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun createDetailedBitmap(width: Int, height: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(width * height)
        val rng = Random(42)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val r = ((x * 255) / width + rng.nextInt(16)).coerceIn(0, 255)
                val g = ((y * 255) / height + rng.nextInt(16)).coerceIn(0, 255)
                val b = (((x + y) * 128) / (width + height) + rng.nextInt(16)).coerceIn(0, 255)
                pixels[y * width + x] = Color.rgb(r, g, b)
            }
        }
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        return bitmap
    }

    @Test
    fun `PhotoMetadataProtector detects Motion Photo, Ultra HDR Gainmap, and classifies API protections`() {
        val dir = File(volumeRoot, "DCIM/Camera").apply { assertTrue(mkdirs()) }

        // Motion Photo lewat nama MVIMG_ dan XMP trailer
        val mvimg = File(dir, "MVIMG_20261218_001.jpg").apply { writeBytes(ByteArray(256)) }
        assertTrue(PhotoMetadataProtector.detectMotionPhoto(mvimg))

        val xmpMotion = File(dir, "PXL_motion.jpg").apply {
            writeBytes("JFIF...GCamera:MotionPhoto=\"1\"...ftypmp42".toByteArray(Charsets.ISO_8859_1))
        }
        assertTrue(PhotoMetadataProtector.detectMotionPhoto(xmpMotion))

        // Ultra HDR Gainmap XMP marker
        val hdrFile = File(dir, "PXL_ultrahdr.jpg").apply {
            writeBytes("JFIF...hdrgm:Version=\"1.0\" Item:Semantic=\"GainMap\"".toByteArray(Charsets.ISO_8859_1))
        }
        assertFalse(PhotoMetadataProtector.detectMotionPhoto(hdrFile))
        assertTrue(PhotoMetadataProtector.detectUltraHdrGainmapXmp(hdrFile))

        assertEquals(
            SqueezeProtectionStatus.PROTECTED_MOTION_PHOTO,
            PhotoMetadataProtector.classifyProtectionStatus(isMotionPhoto = true, hasUltraHdrGainmap = true, sdkInt = 35),
        )
        assertEquals(
            SqueezeProtectionStatus.ULTRA_HDR_PRESERVABLE,
            PhotoMetadataProtector.classifyProtectionStatus(
                isMotionPhoto = false,
                hasUltraHdrGainmap = true,
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
            ),
        )
        assertEquals(
            SqueezeProtectionStatus.PROTECTED_ULTRA_HDR_LEGACY_API,
            PhotoMetadataProtector.classifyProtectionStatus(
                isMotionPhoto = false,
                hasUltraHdrGainmap = true,
                sdkInt = Build.VERSION_CODES.TIRAMISU,
            ),
        )
        assertEquals(
            SqueezeProtectionStatus.READY,
            PhotoMetadataProtector.classifyProtectionStatus(isMotionPhoto = false, hasUltraHdrGainmap = false, sdkInt = 35),
        )
    }

    @Test
    fun `PhotoMetadataProtector copies critical EXIF tags and resets orientation to normal`() {
        val dir = File(volumeRoot, "DCIM").apply { assertTrue(mkdirs()) }
        val src = File(dir, "src.jpg")
        val dst = File(dir, "dst.jpg")

        val bmp = createDetailedBitmap(128, 128)
        FileOutputStream(src).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        FileOutputStream(dst).use { bmp.compress(Bitmap.CompressFormat.JPEG, 70, it) }
        bmp.recycle()

        ExifInterface(src.absolutePath).apply {
            setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2026:12:18 10:15:30")
            setAttribute(ExifInterface.TAG_MODEL, "Pixel 9 Pro")
            setAttribute(ExifInterface.TAG_MAKE, "Google")
            setAttribute(ExifInterface.TAG_GPS_LATITUDE, "6/1,12/1,3000/100")
            setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "S")
            setAttribute(ExifInterface.TAG_GPS_LONGITUDE, "106/1,50/1,4200/100")
            setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, "E")
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }

        val summary = PhotoMetadataProtector.readExifSummary(src)
        assertTrue(summary.hasExif)
        assertTrue(summary.hasGps)
        assertEquals("Pixel 9 Pro", summary.cameraModel)
        assertEquals(ExifInterface.ORIENTATION_ROTATE_90, summary.orientation)

        assertTrue(PhotoMetadataProtector.copyExifMetadata(src.absolutePath, dst.absolutePath, resetOrientationToNormal = true))
        val dstExif = ExifInterface(dst.absolutePath)
        assertEquals("2026:12:18 10:15:30", dstExif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
        assertEquals("Pixel 9 Pro", dstExif.getAttribute(ExifInterface.TAG_MODEL))
        assertEquals("S", dstExif.getAttribute(ExifInterface.TAG_GPS_LATITUDE_REF))
        assertEquals(
            ExifInterface.ORIENTATION_NORMAL.toString(),
            dstExif.getAttribute(ExifInterface.TAG_ORIENTATION),
        )
    }

    @Test
    fun `compressCandidates locks Motion Photo, skips already optimal files, and backs up original to Hybrid Safe Trash`() = runTest {
        val nowMs = 1_766_000_000_000L
        val dcimDir = File(volumeRoot, "DCIM/Camera").apply { assertTrue(mkdirs()) }

        // Foto resolusi tinggi 2000x2000 (> 150 KB)
        val largePhoto = File(dcimDir, "IMG_large_noise.png")
        val largeBmp = createDetailedBitmap(2000, 2000)
        FileOutputStream(largePhoto).use { largeBmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        largeBmp.recycle()
        assertTrue("Expected PNG > 150 KB, actual ${largePhoto.length()}", largePhoto.length() >= MediaSqueezerEngine.MIN_CANDIDATE_BYTES)

        val motionFile = File(dcimDir, "MVIMG_locked.jpg").apply {
            val b = createDetailedBitmap(240, 240)
            FileOutputStream(this).use { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            b.recycle()
        }

        val engine = MediaSqueezerEngine(
            appContext = context,
            voidTrashDao = database.voidTrashDao(),
            cleanupHistoryDao = database.cleanupHistoryDao(),
            preferencesRepository = preferencesRepository,
            volumeRootsProvider = { listOf(volumeRoot) },
            mediaScannerNotifier = {},
            nowMsProvider = { nowMs },
            sdkIntProvider = { 35 },
        )

        val scanSession = engine.scanCandidates(
            rootDirectory = volumeRoot,
            volumeLabel = "Internal",
            whitelistedPaths = emptySet(),
        )
        val scannedPhoto = scanSession.candidates.firstOrNull { it.canonicalPath == WhitelistMatcher.toCanonicalPath(largePhoto) }
        assertTrue(scannedPhoto != null)

        val lockedMotionCandidate = MediaSqueezeCandidate(
            id = WhitelistMatcher.toCanonicalPath(motionFile),
            name = motionFile.name,
            canonicalPath = WhitelistMatcher.toCanonicalPath(motionFile),
            parentFolderPath = WhitelistMatcher.toCanonicalPath(dcimDir),
            diskBytes = motionFile.length(),
            logicalBytes = motionFile.length(),
            lastModifiedEpochMs = nowMs,
            extensionLower = "jpg",
            width = 240,
            height = 240,
            isMotionPhoto = true,
            hasUltraHdrGainmap = false,
            protectionStatus = SqueezeProtectionStatus.PROTECTED_MOTION_PHOTO,
            exifSummary = ExifSummary(),
        )

        val originalSize = largePhoto.length()
        val summary = engine.compressCandidates(
            candidates = listOf(scannedPhoto!!, lockedMotionCandidate),
            preset = CompressionPreset.MAX_SAVING,
            protectMotionAndHdr = true,
            backupOriginalToTrash = true,
        )

        assertEquals("Summary was $summary", 1, summary.compressedCount)
        assertEquals(1, summary.skippedProtectedCount)
        assertEquals(1, summary.backedUpToTrashCount)
        assertEquals(0, summary.failedCount)
        assertTrue(largePhoto.length() < originalSize)

        // Foto asli tercatat aman di VoidTrashDao dan manifest .massvoid_trash
        val trashedRows = database.voidTrashDao().getTrashedSnapshot()
        assertEquals(1, trashedRows.size)
        assertEquals(TrashItemState.TRASHED, trashedRows.first().state)
        assertEquals(originalSize, trashedRows.first().fileSize)
        assertTrue(File(trashedRows.first().trashPath).isFile)

        val trashDir = File(volumeRoot, TrashManifestJournalManager.TRASH_DIR_NAME)
        val manifest = TrashManifestJournalManager.readManifest(trashDir)
        assertEquals(1, manifest?.items?.size)

        // Riwayat penghematan tercatat
        val history = database.cleanupHistoryDao().observeAll().first()
        assertEquals(1, history.size)
        assertEquals("MEDIA_SQUEEZER", history.first().category)
        assertEquals("SQUEEZE_TRASH_BACKUP", history.first().trashMode)
    }

    @Test
    fun `computeTargetDimensions downscales only when exceeding maxLongEdgePx`() {
        assertEquals(2048 to 1536, MediaSqueezerEngine.computeTargetDimensions(4096, 3072, 2048))
        assertEquals(1200 to 1600, MediaSqueezerEngine.computeTargetDimensions(2400, 3200, 1600))
        assertEquals(1280 to 720, MediaSqueezerEngine.computeTargetDimensions(1280, 720, 2048))
        assertEquals(4000 to 3000, MediaSqueezerEngine.computeTargetDimensions(4000, 3000, null))
    }
}
