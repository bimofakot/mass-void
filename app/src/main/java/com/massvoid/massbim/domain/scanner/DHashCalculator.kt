package com.massvoid.massbim.domain.scanner

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import java.io.File
import kotlin.math.roundToInt

data class DHashAnalysisResult(
    val dHash64: Long,
    val sharpnessVariance: Double,
    val originalWidth: Int,
    val originalHeight: Int,
) {
    val isBlurry: Boolean
        get() = sharpnessVariance < DHashCalculator.DEFAULT_BLUR_VARIANCE_THRESHOLD
}

/**
 * Kalkulator dHash64 (64-bit perceptual difference hash dari grayscale 9x8)
 * dan skor ketajaman (varians tepi Laplacian) dengan OOM-safe downsampling.
 */
object DHashCalculator {

    const val TARGET_SAMPLE_SIZE: Int = 64
    const val DHASH_WIDTH: Int = 9
    const val DHASH_HEIGHT: Int = 8
    const val DEFAULT_MAX_SIMILAR_HAMMING_DISTANCE: Int = 5
    const val DEFAULT_BLUR_VARIANCE_THRESHOLD: Double = 45.0

    fun computeSampleSize(
        outWidth: Int,
        outHeight: Int,
        targetSize: Int = TARGET_SAMPLE_SIZE,
    ): Int {
        if (outWidth <= 0 || outHeight <= 0 || targetSize <= 0) return 1
        var sampleSize = 1
        while ((outWidth / (sampleSize * 2)) >= targetSize &&
            (outHeight / (sampleSize * 2)) >= targetSize
        ) {
            sampleSize *= 2
        }
        return sampleSize
    }

    fun analyzeImage(file: File): DHashAnalysisResult? {
        if (!file.exists() || !file.isFile) return null

        val boundsOptions = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeFile(file.absolutePath, boundsOptions)
        val outWidth = boundsOptions.outWidth
        val outHeight = boundsOptions.outHeight
        if (outWidth <= 0 || outHeight <= 0) return null

        val sampleSize = computeSampleSize(outWidth, outHeight, TARGET_SAMPLE_SIZE)
        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        val sampledBitmap: Bitmap = BitmapFactory.decodeFile(file.absolutePath, decodeOptions) ?: return null
        return try {
            val sharpness = computeBitmapEdgeVariance(sampledBitmap)
            val scaledBitmap = if (sampledBitmap.width == DHASH_WIDTH && sampledBitmap.height == DHASH_HEIGHT) {
                sampledBitmap
            } else {
                Bitmap.createScaledBitmap(sampledBitmap, DHASH_WIDTH, DHASH_HEIGHT, true)
            }
            val dHash = try {
                computeDHashFrom9x8Bitmap(scaledBitmap)
            } finally {
                if (scaledBitmap !== sampledBitmap) {
                    scaledBitmap.recycle()
                }
            }
            DHashAnalysisResult(
                dHash64 = dHash,
                sharpnessVariance = sharpness,
                originalWidth = outWidth,
                originalHeight = outHeight,
            )
        } finally {
            sampledBitmap.recycle()
        }
    }

    fun computeSharpnessVarianceOnly(file: File): Double? {
        if (!file.exists() || !file.isFile) return null
        val boundsOptions = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeFile(file.absolutePath, boundsOptions)
        if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) return null

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = computeSampleSize(boundsOptions.outWidth, boundsOptions.outHeight, TARGET_SAMPLE_SIZE)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val sampledBitmap = BitmapFactory.decodeFile(file.absolutePath, decodeOptions) ?: return null
        return try {
            computeBitmapEdgeVariance(sampledBitmap)
        } finally {
            sampledBitmap.recycle()
        }
    }

    fun hammingDistance(hashA: Long, hashB: Long): Int {
        return java.lang.Long.bitCount(hashA xor hashB)
    }

    fun computeDHashFrom9x8Bitmap(bitmap9x8: Bitmap): Long {
        val width = bitmap9x8.width
        val height = bitmap9x8.height
        require(width == DHASH_WIDTH && height == DHASH_HEIGHT) {
            "Bitmap untuk dHash64 harus berukuran 9x8, aktual ${width}x$height"
        }
        val pixels = IntArray(DHASH_WIDTH * DHASH_HEIGHT)
        bitmap9x8.getPixels(pixels, 0, DHASH_WIDTH, 0, 0, DHASH_WIDTH, DHASH_HEIGHT)
        val grayscale = IntArray(pixels.size) { index ->
            rgbToLuminance(pixels[index])
        }
        return computeDHashFromGrayscale9x8(grayscale)
    }

    fun computeDHashFromGrayscale9x8(luminance9x8: IntArray): Long {
        require(luminance9x8.size == DHASH_WIDTH * DHASH_HEIGHT) {
            "Array grayscale 9x8 harus berisi 72 elemen"
        }
        var hash = 0L
        var bitIndex = 0
        for (y in 0 until DHASH_HEIGHT) {
            val rowOffset = y * DHASH_WIDTH
            for (x in 0 until (DHASH_WIDTH - 1)) {
                val left = luminance9x8[rowOffset + x]
                val right = luminance9x8[rowOffset + x + 1]
                if (left > right) {
                    hash = hash or (1L shl bitIndex)
                }
                bitIndex++
            }
        }
        return hash
    }

    fun computeBitmapEdgeVariance(bitmap: Bitmap): Double {
        val width = bitmap.width
        val height = bitmap.height
        if (width < 3 || height < 3) return 0.0

        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val grayscale = IntArray(pixels.size) { index ->
            rgbToLuminance(pixels[index])
        }
        return computeLaplacianVariance(grayscale, width, height)
    }

    fun computeLaplacianVariance(
        grayscale: IntArray,
        width: Int,
        height: Int,
    ): Double {
        if (width < 3 || height < 3 || grayscale.size < width * height) return 0.0

        var sum = 0.0
        var sumSquares = 0.0
        var count = 0

        for (y in 1 until (height - 1)) {
            val rowOffset = y * width
            for (x in 1 until (width - 1)) {
                val center = grayscale[rowOffset + x]
                val left = grayscale[rowOffset + x - 1]
                val right = grayscale[rowOffset + x + 1]
                val up = grayscale[rowOffset - width + x]
                val down = grayscale[rowOffset + width + x]
                val laplacian = (4 * center - left - right - up - down).toDouble()
                sum += laplacian
                sumSquares += laplacian * laplacian
                count++
            }
        }

        if (count == 0) return 0.0
        val mean = sum / count.toDouble()
        val meanSquares = sumSquares / count.toDouble()
        return (meanSquares - mean * mean).coerceAtLeast(0.0)
    }

    private fun rgbToLuminance(argb: Int): Int {
        val r = Color.red(argb)
        val g = Color.green(argb)
        val b = Color.blue(argb)
        return (0.299 * r + 0.587 * g + 0.114 * b).roundToInt().coerceIn(0, 255)
    }
}
