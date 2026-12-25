package com.massbim.massvoid.core.util

import android.system.Os
import java.io.File

data class DiskBlockMeasurement(
    val logicalBytes: Long,
    val allocatedBlockBytes: Long,
    val fileCount: Int,
)

/**
 * Utilitas audit blok fisik disk menggunakan POSIX Os.stat().st_blocks * 512L.
 * Memberikan pengukuran jujur ruang fisik aktual yang ditempati di filesystem.
 */
object DiskBlockStat {

    private const val POSIX_BLOCK_SIZE_BYTES = 512L

    fun measureFile(file: File): DiskBlockMeasurement {
        return runCatching {
            val stat = Os.stat(file.absolutePath)
            val blocksBytes = (stat.st_blocks * POSIX_BLOCK_SIZE_BYTES).coerceAtLeast(0L)
            val logical = stat.st_size.coerceAtLeast(0L)
            val isRegularFile = android.system.OsConstants.S_ISREG(stat.st_mode)
            DiskBlockMeasurement(
                logicalBytes = logical,
                allocatedBlockBytes = blocksBytes,
                fileCount = if (isRegularFile) 1 else 0,
            )
        }.getOrElse {
            if (!file.exists()) {
                DiskBlockMeasurement(0L, 0L, 0)
            } else {
                val isRegularFile = file.isFile
                val fallbackSize = if (isRegularFile) file.length().coerceAtLeast(0L) else 0L
                DiskBlockMeasurement(fallbackSize, fallbackSize, if (isRegularFile) 1 else 0)
            }
        }
    }

    fun measureDirectory(directory: File, maxDepth: Int = 8): DiskBlockMeasurement {
        if (!directory.exists() || !directory.isDirectory) {
            return DiskBlockMeasurement(0L, 0L, 0)
        }
        var totalLogical = 0L
        var totalBlocks = 0L
        var count = 0

        fun walk(current: File, depth: Int) {
            if (depth > maxDepth) return
            val children = current.listFiles() ?: return
            for (child in children) {
                val isSymlink = runCatching {
                    val lstat = Os.lstat(child.absolutePath)
                    android.system.OsConstants.S_ISLNK(lstat.st_mode)
                }.getOrDefault(false)
                if (isSymlink) continue

                if (child.isDirectory) {
                    walk(child, depth + 1)
                } else if (child.isFile) {
                    val measured = measureFile(child)
                    totalLogical += measured.logicalBytes
                    totalBlocks += measured.allocatedBlockBytes
                    count += measured.fileCount
                }
            }
        }

        walk(directory, 0)
        return DiskBlockMeasurement(
            logicalBytes = totalLogical,
            allocatedBlockBytes = totalBlocks,
            fileCount = count,
        )
    }
}
