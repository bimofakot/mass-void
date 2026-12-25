package com.massbim.massvoid.domain.scanner

enum class ScanPhase {
    IDLE,
    SCANNING,
    COMPLETED,
    CANCELLED,
    ERROR,
}

enum class SpaceCategory(
    val id: String,
    val label: String,
) {
    DCIM("dcim", "DCIM & Foto"),
    DOWNLOAD("download", "Download"),
    DOCUMENTS("documents", "Documents"),
    MESSENGER_MEDIA("messenger_media", "WhatsApp & Telegram"),
    OTHER("other", "Lainnya"),
}

data class FolderBreakdownItem(
    val canonicalPath: String,
    val displayName: String,
    val diskBytes: Long,
    val logicalBytes: Long,
    val fileCount: Int,
)

data class CategoryBreakdown(
    val category: SpaceCategory,
    val totalDiskBytes: Long,
    val totalLogicalBytes: Long,
    val fileCount: Int,
    val topFolders: List<FolderBreakdownItem>,
)

data class SpaceAuditResult(
    val volumeId: String,
    val volumeLabel: String,
    val totalFiles: Int,
    val totalDiskBytes: Long,
    val totalLogicalBytes: Long,
    val skippedProtectedCount: Int,
    val durationMs: Long,
    val categories: List<CategoryBreakdown>,
    val completedAtEpochMs: Long,
)

data class ScanProgressState(
    val phase: ScanPhase = ScanPhase.IDLE,
    val volumeId: String = "primary",
    val volumeLabel: String = "Penyimpanan Internal",
    val filesScanned: Int = 0,
    val totalDiskBytes: Long = 0L,
    val totalLogicalBytes: Long = 0L,
    val currentFolder: String = "",
    val filesPerSecond: Double = 0.0,
    val estimatedRemainingSeconds: Long? = null,
    val skippedProtectedCount: Int = 0,
    val isThrottlingActive: Boolean = false,
    val errorMessage: String? = null,
)

data class EmaSampleSnapshot(
    val filesPerSecond: Double,
    val bytesPerSecond: Double,
    val estimatedRemainingSeconds: Long?,
)

/**
 * Menghitung kecepatan pemindaian dan estimasi sisa waktu (ETA) memakai
 * Exponential Moving Average (EMA) agar angka ETA stabil dan tidak melompat liar.
 */
class EmaEtaCalculator(
    private val alpha: Double = 0.30,
    private val minElapsedMsForEta: Long = 2_500L,
    private val minSamplesForEta: Int = 2,
    private val minFilesForEta: Int = 100,
) {
    private var sampleCount = 0
    private var totalFilesTracked = 0
    private var smoothedFilesPerSec = 0.0
    private var smoothedBytesPerSec = 0.0

    fun update(
        deltaFiles: Int,
        deltaBytes: Long,
        deltaMs: Long,
        totalBytesProcessed: Long,
        estimatedTotalBytes: Long,
        totalElapsedMs: Long,
    ): EmaSampleSnapshot {
        if (deltaFiles > 0) {
            totalFilesTracked += deltaFiles
        }
        var isSpeedStable = sampleCount >= minSamplesForEta
        if (deltaMs > 0L && (deltaFiles > 0 || deltaBytes > 0L)) {
            val deltaSeconds = (deltaMs.toDouble() / 1_000.0).coerceAtLeast(0.001)
            val instantFilesPerSec = (deltaFiles.coerceAtLeast(0).toDouble() / deltaSeconds)
                .coerceIn(0.0, 250_000.0)
            val instantBytesPerSec = (deltaBytes.coerceAtLeast(0L).toDouble() / deltaSeconds)
                .coerceIn(0.0, 10_000_000_000.0)

            if (sampleCount == 0) {
                smoothedFilesPerSec = instantFilesPerSec
                smoothedBytesPerSec = instantBytesPerSec
                sampleCount = 1
                isSpeedStable = false
            } else {
                val previousBytesRate = smoothedBytesPerSec
                smoothedFilesPerSec = (alpha * instantFilesPerSec) + ((1.0 - alpha) * smoothedFilesPerSec)
                smoothedBytesPerSec = (alpha * instantBytesPerSec) + ((1.0 - alpha) * smoothedBytesPerSec)
                sampleCount++
                isSpeedStable = sampleCount >= minSamplesForEta &&
                    (previousBytesRate <= 0.0 || instantBytesPerSec <= previousBytesRate * 5.0)
            }
        }

        val etaSeconds: Long? = if (
            isSpeedStable &&
            totalElapsedMs >= minElapsedMsForEta &&
            totalFilesTracked >= minFilesForEta &&
            estimatedTotalBytes > 0L &&
            totalBytesProcessed > 0L &&
            totalBytesProcessed < estimatedTotalBytes &&
            smoothedBytesPerSec >= 1_024.0
        ) {
            val remainingBytes = estimatedTotalBytes - totalBytesProcessed
            val rawEta = (remainingBytes.toDouble() / smoothedBytesPerSec).toLong()
            val progressTooSmallForHugeEta =
                rawEta > 3_600L && (totalBytesProcessed.toDouble() / estimatedTotalBytes.toDouble()) < 0.01
            if (rawEta <= 0L || progressTooSmallForHugeEta) {
                null
            } else {
                rawEta.coerceIn(1L, 86_400L)
            }
        } else {
            null
        }

        return EmaSampleSnapshot(
            filesPerSecond = if (smoothedFilesPerSec.isFinite()) smoothedFilesPerSec else 0.0,
            bytesPerSecond = if (smoothedBytesPerSec.isFinite()) smoothedBytesPerSec else 0.0,
            estimatedRemainingSeconds = etaSeconds,
        )
    }
}
