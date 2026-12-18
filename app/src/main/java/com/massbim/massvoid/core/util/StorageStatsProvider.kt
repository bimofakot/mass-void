package com.massbim.massvoid.core.util

import android.Manifest
import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class StorageStatsSource {
    STORAGE_STATS_MANAGER,
    STAT_FS,
}

data class StorageOverviewSnapshot(
    val totalBytes: Long,
    val freeBytes: Long,
    val usedBytes: Long,
    val appPrivateBlockBytes: Long,
    val appPrivateLogicalBytes: Long,
    val appPrivateFileCount: Int,
    val hasStoragePermission: Boolean,
    val source: StorageStatsSource,
    val measuredAtEpochMs: Long,
) {
    val usedFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

object StorageStatsProvider {

    fun hasFullStoragePermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            val readGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
            val writeGranted = if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
            readGranted && writeGranted
        }
    }

    suspend fun loadOverview(context: Context): StorageOverviewSnapshot = withContext(Dispatchers.IO) {
        val (total, free, source) = readCapacity(context)
        val used = (total - free).coerceAtLeast(0L)

        val filesMeasurement = DiskBlockStat.measureDirectory(context.filesDir)
        val cacheMeasurement = DiskBlockStat.measureDirectory(context.cacheDir)

        StorageOverviewSnapshot(
            totalBytes = total,
            freeBytes = free,
            usedBytes = used,
            appPrivateBlockBytes = filesMeasurement.allocatedBlockBytes + cacheMeasurement.allocatedBlockBytes,
            appPrivateLogicalBytes = filesMeasurement.logicalBytes + cacheMeasurement.logicalBytes,
            appPrivateFileCount = filesMeasurement.fileCount + cacheMeasurement.fileCount,
            hasStoragePermission = hasFullStoragePermission(context),
            source = source,
            measuredAtEpochMs = System.currentTimeMillis(),
        )
    }

    private fun readCapacity(context: Context): Triple<Long, Long, StorageStatsSource> {
        val statsManagerResult = runCatching {
            val manager = context.getSystemService(Context.STORAGE_STATS_SERVICE) as? StorageStatsManager
                ?: error("StorageStatsManager unavailable")
            val total = manager.getTotalBytes(StorageManager.UUID_DEFAULT)
            val free = manager.getFreeBytes(StorageManager.UUID_DEFAULT)
            if (total <= 0L) error("Invalid total bytes from StorageStatsManager")
            Triple(total, free.coerceIn(0L, total), StorageStatsSource.STORAGE_STATS_MANAGER)
        }
        if (statsManagerResult.isSuccess) {
            return statsManagerResult.getOrThrow()
        }

        val statFsResult = runCatching {
            val statFs = StatFs(Environment.getDataDirectory().path)
            val total = statFs.totalBytes
            val free = statFs.availableBytes
            Triple(total.coerceAtLeast(0L), free.coerceIn(0L, total.coerceAtLeast(0L)), StorageStatsSource.STAT_FS)
        }
        return statFsResult.getOrElse {
            Triple(0L, 0L, StorageStatsSource.STAT_FS)
        }
    }
}
