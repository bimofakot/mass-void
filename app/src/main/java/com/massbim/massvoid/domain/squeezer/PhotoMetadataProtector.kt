package com.massbim.massvoid.domain.squeezer

import android.graphics.Bitmap
import android.graphics.Gainmap
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Build
import android.util.Log
import java.io.File
import java.io.FileInputStream
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pelindung metadata foto untuk Media Squeezer:
 * - Deteksi Motion Photo (Google Camera/Pixel XMP, Samsung MotionPhoto_Data, embedded MP4 ftyp).
 * - Deteksi Ultra HDR Gainmap (XMP hdrgm:Version / GainMap & API 34+ Gainmap).
 * - Salin tag EXIF penting (tanggal asli, kamera, lensa, eksposur, GPS, hak cipta).
 * - Preservasi Gainmap Android 14+ (API 34+) saat kompresi JPEG.
 */
object PhotoMetadataProtector {

    private const val TAG = "PhotoMetadataProtector"
    private const val GAINMAP_ASPECT_TOLERANCE = 0.05f

    private val MOTION_XMP_MARKERS = listOf(
        "GCamera:MotionPhoto",
        "GCamera:MicroVideo",
        "Camera:MotionPhoto",
        "MotionPhoto_Data",
        "MicroVideoOffset",
    )

    private val ULTRA_HDR_MARKERS = listOf(
        "hdrgm:Version",
        "Item:Semantic=\"GainMap\"",
        "Semantic=\"GainMap\"",
        "http://ns.adobe.com/hdr-gain-map/",
    )

    private val PRESERVED_EXIF_TAGS = listOf(
        ExifInterface.TAG_DATETIME,
        ExifInterface.TAG_DATETIME_ORIGINAL,
        ExifInterface.TAG_DATETIME_DIGITIZED,
        ExifInterface.TAG_SUBSEC_TIME,
        ExifInterface.TAG_SUBSEC_TIME_ORIGINAL,
        ExifInterface.TAG_SUBSEC_TIME_DIGITIZED,
        ExifInterface.TAG_OFFSET_TIME,
        ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
        ExifInterface.TAG_OFFSET_TIME_DIGITIZED,
        ExifInterface.TAG_MAKE,
        ExifInterface.TAG_MODEL,
        ExifInterface.TAG_SOFTWARE,
        ExifInterface.TAG_ARTIST,
        ExifInterface.TAG_COPYRIGHT,
        ExifInterface.TAG_IMAGE_DESCRIPTION,
        ExifInterface.TAG_USER_COMMENT,
        ExifInterface.TAG_F_NUMBER,
        ExifInterface.TAG_EXPOSURE_TIME,
        ExifInterface.TAG_ISO_SPEED_RATINGS,
        ExifInterface.TAG_FOCAL_LENGTH,
        ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
        ExifInterface.TAG_FLASH,
        ExifInterface.TAG_WHITE_BALANCE,
        ExifInterface.TAG_METERING_MODE,
        ExifInterface.TAG_EXPOSURE_PROGRAM,
        ExifInterface.TAG_EXPOSURE_BIAS_VALUE,
        ExifInterface.TAG_GPS_LATITUDE,
        ExifInterface.TAG_GPS_LATITUDE_REF,
        ExifInterface.TAG_GPS_LONGITUDE,
        ExifInterface.TAG_GPS_LONGITUDE_REF,
        ExifInterface.TAG_GPS_ALTITUDE,
        ExifInterface.TAG_GPS_ALTITUDE_REF,
        ExifInterface.TAG_GPS_TIMESTAMP,
        ExifInterface.TAG_GPS_DATESTAMP,
        ExifInterface.TAG_GPS_PROCESSING_METHOD,
    )

    fun detectMotionPhoto(file: File): Boolean {
        if (!file.exists() || !file.isFile) return false
        val lowerName = file.name.lowercase(Locale.ROOT)
        if (!lowerName.endsWith(".jpg") && !lowerName.endsWith(".jpeg")) {
            return false
        }
        if (lowerName.startsWith("mvimg_") || lowerName.endsWith(".mp.jpg") || lowerName.endsWith(".mp.jpeg")) {
            return true
        }

        return runCatching {
            val fileLength = file.length()
            if (fileLength <= 0L) return@runCatching false

            FileInputStream(file).use { input ->
                // Periksa header XMP (128 KB awal)
                val headSize = minOf(fileLength, 128L * 1024L).toInt()
                val headBytes = ByteArray(headSize)
                val readHead = readFullyUpTo(input, headBytes, headSize)
                val headText = String(headBytes, 0, readHead, StandardCharsets.ISO_8859_1)
                if (MOTION_XMP_MARKERS.any { marker -> headText.contains(marker) }) {
                    return@runCatching true
                }
            }

            // Periksa trailer / embedded MP4 atau Samsung SEF MotionPhoto_Data di bagian akhir (hingga 1 MB terakhir)
            val tailWindowSize = minOf(fileLength, 1024L * 1024L).toInt()
            val tailStart = (fileLength - tailWindowSize).coerceAtLeast(0L)
            FileInputStream(file).use { input ->
                if (tailStart > 0L) {
                    var skipped = 0L
                    while (skipped < tailStart) {
                        val step = input.skip(tailStart - skipped)
                        if (step <= 0L) break
                        skipped += step
                    }
                }
                val tailBytes = ByteArray(tailWindowSize)
                val readTail = readFullyUpTo(input, tailBytes, tailWindowSize)
                val tailText = String(tailBytes, 0, readTail, StandardCharsets.ISO_8859_1)
                if (tailText.contains("MotionPhoto_Data") ||
                    tailText.contains("ftypmp42") ||
                    tailText.contains("ftypisom") ||
                    tailText.contains("ftypmp41")
                ) {
                    return@runCatching true
                }
            }
            false
        }.getOrDefault(false)
    }

    fun detectUltraHdrGainmapXmp(file: File): Boolean {
        if (!file.exists() || !file.isFile) return false
        val lowerName = file.name.lowercase(Locale.ROOT)
        if (!lowerName.endsWith(".jpg") && !lowerName.endsWith(".jpeg")) {
            return false
        }
        return runCatching {
            val fileLength = file.length()
            if (fileLength <= 0L) return@runCatching false
            val headSize = minOf(fileLength, 192L * 1024L).toInt()
            val headBytes = ByteArray(headSize)
            FileInputStream(file).use { input ->
                val readCount = readFullyUpTo(input, headBytes, headSize)
                val headText = String(headBytes, 0, readCount, StandardCharsets.ISO_8859_1)
                ULTRA_HDR_MARKERS.any { marker -> headText.contains(marker) }
            }
        }.getOrDefault(false)
    }

    fun classifyProtectionStatus(
        isMotionPhoto: Boolean,
        hasUltraHdrGainmap: Boolean,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): SqueezeProtectionStatus {
        return when {
            isMotionPhoto -> SqueezeProtectionStatus.PROTECTED_MOTION_PHOTO
            hasUltraHdrGainmap && sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
                SqueezeProtectionStatus.ULTRA_HDR_PRESERVABLE
            hasUltraHdrGainmap ->
                SqueezeProtectionStatus.PROTECTED_ULTRA_HDR_LEGACY_API
            else -> SqueezeProtectionStatus.READY
        }
    }

    fun readExifSummary(file: File): ExifSummary {
        if (!file.exists() || !file.isFile) return ExifSummary()
        return runCatching {
            val exif = ExifInterface(file.absolutePath)
            val dateTime = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
            val model = exif.getAttribute(ExifInterface.TAG_MODEL)?.trim()?.takeIf { it.isNotEmpty() }
            val hasGps = !exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE).isNullOrBlank() &&
                !exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE).isNullOrBlank()
            val orientation = exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
            val hasAnyExif = dateTime != null || model != null || hasGps ||
                orientation != ExifInterface.ORIENTATION_NORMAL ||
                exif.getAttribute(ExifInterface.TAG_MAKE) != null

            ExifSummary(
                hasExif = hasAnyExif,
                dateTimeOriginal = dateTime,
                cameraModel = model,
                hasGps = hasGps,
                orientation = orientation,
            )
        }.getOrDefault(ExifSummary())
    }

    fun copyExifMetadata(
        sourcePath: String,
        destinationPath: String,
        resetOrientationToNormal: Boolean = true,
    ): Boolean {
        return runCatching {
            val sourceExif = ExifInterface(sourcePath)
            val destExif = ExifInterface(destinationPath)

            for (tag in PRESERVED_EXIF_TAGS) {
                val value = sourceExif.getAttribute(tag)
                if (value != null) {
                    destExif.setAttribute(tag, value)
                }
            }

            if (resetOrientationToNormal) {
                destExif.setAttribute(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL.toString(),
                )
            } else {
                val orientation = sourceExif.getAttribute(ExifInterface.TAG_ORIENTATION)
                if (orientation != null) {
                    destExif.setAttribute(ExifInterface.TAG_ORIENTATION, orientation)
                }
            }

            destExif.saveAttributes()
            true
        }.getOrDefault(false)
    }

    fun applyExifOrientation(
        bitmap: Bitmap,
        orientation: Int,
        recycleSource: Boolean = true,
    ): Bitmap {
        val matrix = orientationMatrix(orientation) ?: return bitmap
        val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (recycleSource && transformed !== bitmap) {
            bitmap.recycle()
        }
        return transformed
    }

    internal data class GainmapPreserveOutcome(
        val preserved: Boolean,
        val skipReason: String? = null,
    )

    internal fun orientedDimensionsForExif(
        width: Int,
        height: Int,
        orientation: Int,
    ): Pair<Int, Int> {
        return when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90,
            ExifInterface.ORIENTATION_ROTATE_270,
            ExifInterface.ORIENTATION_TRANSPOSE,
            ExifInterface.ORIENTATION_TRANSVERSE -> height to width
            else -> width to height
        }
    }

    internal fun isSupportedExifOrientation(orientation: Int): Boolean {
        return orientation in ExifInterface.ORIENTATION_UNDEFINED..ExifInterface.ORIENTATION_ROTATE_270
    }

    fun preserveGainmapIfSupported(
        sourceBitmap: Bitmap,
        targetBitmap: Bitmap,
        orientation: Int,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): Boolean {
        return preserveGainmapDetailed(
            sourceBitmap = sourceBitmap,
            targetBitmap = targetBitmap,
            orientation = orientation,
            sdkInt = sdkInt,
        ).preserved
    }

    internal fun preserveGainmapDetailed(
        sourceBitmap: Bitmap,
        targetBitmap: Bitmap,
        orientation: Int,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): GainmapPreserveOutcome {
        if (sdkInt < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return GainmapPreserveOutcome(false, "API < 34")
        }
        if (sourceBitmap.width <= 0 || sourceBitmap.height <= 0 ||
            targetBitmap.width <= 0 || targetBitmap.height <= 0
        ) {
            return logGainmapSkip("Invalid bitmap dimensions for Gainmap reconstruction")
        }
        if (!isSupportedExifOrientation(orientation)) {
            return logGainmapSkip("Unsupported EXIF orientation=$orientation for Gainmap reconstruction")
        }
        return runCatching {
            if (!sourceBitmap.hasGainmap()) {
                return@runCatching GainmapPreserveOutcome(false, "Source bitmap has no gainmap")
            }
            val srcGainmap = sourceBitmap.gainmap
                ?: return@runCatching GainmapPreserveOutcome(false, "Source gainmap is null")
            val srcContents = srcGainmap.gainmapContents
            if (srcContents.width <= 0 || srcContents.height <= 0) {
                return@runCatching logGainmapSkip("Invalid source gainmap contents dimensions")
            }

            val (orientedSrcW, orientedSrcH) = orientedDimensionsForExif(
                width = sourceBitmap.width,
                height = sourceBitmap.height,
                orientation = orientation,
            )
            val ratioX = targetBitmap.width.toFloat() / orientedSrcW.toFloat()
            val ratioY = targetBitmap.height.toFloat() / orientedSrcH.toFloat()
            if (!ratioX.isFinite() || !ratioY.isFinite() || ratioX <= 0f || ratioY <= 0f) {
                return@runCatching logGainmapSkip("Invalid Gainmap scale ratios: ratioX=$ratioX ratioY=$ratioY")
            }
            val maxRatio = maxOf(ratioX, ratioY)
            if (abs(ratioX - ratioY) / maxRatio > GAINMAP_ASPECT_TOLERANCE) {
                return@runCatching logGainmapSkip(
                    "Inconsistent oriented dimensions for Gainmap: orientedSrc=${orientedSrcW}x$orientedSrcH vs target=${targetBitmap.width}x${targetBitmap.height}",
                )
            }

            val orientedContents = orientationMatrix(orientation)?.let { matrix ->
                Bitmap.createBitmap(srcContents, 0, 0, srcContents.width, srcContents.height, matrix, true)
            } ?: srcContents

            val targetGainW = (orientedContents.width * ratioX).roundToInt().coerceAtLeast(1)
            val targetGainH = (orientedContents.height * ratioY).roundToInt().coerceAtLeast(1)

            val scaledGainContents = if (orientedContents.width == targetGainW && orientedContents.height == targetGainH) {
                orientedContents
            } else {
                Bitmap.createScaledBitmap(orientedContents, targetGainW, targetGainH, true).also {
                    if (orientedContents !== srcContents) {
                        orientedContents.recycle()
                    }
                }
            }

            val newGainmap = Gainmap(scaledGainContents).apply {
                val rMin = srcGainmap.ratioMin
                setRatioMin(rMin[0], rMin[1], rMin[2])
                val rMax = srcGainmap.ratioMax
                setRatioMax(rMax[0], rMax[1], rMax[2])
                val gamma = srcGainmap.gamma
                setGamma(gamma[0], gamma[1], gamma[2])
                val epsSdr = srcGainmap.epsilonSdr
                setEpsilonSdr(epsSdr[0], epsSdr[1], epsSdr[2])
                val epsHdr = srcGainmap.epsilonHdr
                setEpsilonHdr(epsHdr[0], epsHdr[1], epsHdr[2])
                minDisplayRatioForHdrTransition = srcGainmap.minDisplayRatioForHdrTransition
                displayRatioForFullHdr = srcGainmap.displayRatioForFullHdr
            }
            targetBitmap.gainmap = newGainmap
            GainmapPreserveOutcome(true, null)
        }.getOrElse { error ->
            logGainmapSkip("Failed to reconstruct Gainmap: ${error.message ?: error::class.java.simpleName}")
        }
    }

    private fun logGainmapSkip(reason: String): GainmapPreserveOutcome {
        val _ = runCatching { Log.w(TAG, reason) }
        return GainmapPreserveOutcome(preserved = false, skipReason = reason)
    }

    private fun orientationMatrix(orientation: Int): Matrix? {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.preScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.preScale(-1f, 1f)
            }
            else -> return null
        }
        return matrix
    }

    private fun readFullyUpTo(input: FileInputStream, buffer: ByteArray, limit: Int): Int {
        var offset = 0
        while (offset < limit) {
            val count = input.read(buffer, offset, limit - offset)
            if (count <= 0) break
            offset += count
        }
        return offset
    }
}
