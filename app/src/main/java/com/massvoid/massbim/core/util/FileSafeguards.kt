package com.massvoid.massbim.core.util

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Pembungkus aman operasi File standar agar setiap nilai balik Boolean
 * dibaca dan dikembalikan secara eksplisit (patuh Unused Return Value Checker Kotlin 2.5.0).
 */
object FileSafeguards {

    private const val COPY_BUFFER_SIZE = 64 * 1024

    fun ensureDirectoryExists(directory: File): Boolean {
        if (directory.exists()) {
            return directory.isDirectory
        }
        val created: Boolean = directory.mkdirs()
        return created || directory.isDirectory
    }

    fun safeMkdirs(directory: File): Boolean {
        return ensureDirectoryExists(directory)
    }

    fun safeCreateNewFile(target: File): Boolean {
        if (target.exists()) {
            return target.isFile
        }
        val parent = target.parentFile
        if (parent != null && !ensureDirectoryExists(parent)) {
            return false
        }
        val created: Boolean = runCatching { target.createNewFile() }.getOrDefault(false)
        return created || target.isFile
    }

    fun safeDelete(target: File): Boolean {
        if (!target.exists()) {
            return false
        }
        val deleted: Boolean = target.delete()
        return deleted
    }

    fun safeRename(source: File, destination: File): Boolean {
        if (!source.exists()) {
            return false
        }
        val parent = destination.parentFile
        if (parent != null && !ensureDirectoryExists(parent)) {
            return false
        }
        val renamed: Boolean = source.renameTo(destination)
        return renamed
    }

    fun safeRenameTo(source: File, destination: File): Boolean {
        return safeRename(source, destination)
    }

    fun safeDeleteRecursively(target: File): Boolean {
        if (!target.exists()) {
            return false
        }
        if (target.isDirectory) {
            val children = target.listFiles() ?: emptyArray()
            for (child in children) {
                val childDeleted: Boolean = safeDeleteRecursively(child)
                if (!childDeleted) {
                    return false
                }
            }
        }
        val selfDeleted: Boolean = target.delete()
        return selfDeleted
    }

    /**
     * Memindahkan berkas atau folder secara aman.
     * Mencoba rename O(1) satu partisi terlebih dahulu; bila lintas partisi / MicroSD,
     * melakukan salin + verifikasi ukuran eksak lalu menghapus sumber via safeDelete.
     */
    fun safeMoveFileOrDirectory(source: File, destination: File): Boolean {
        if (!source.exists()) return false
        val parent = destination.parentFile
        if (parent != null && !ensureDirectoryExists(parent)) {
            return false
        }
        if (!destination.exists() && safeRenameTo(source, destination)) {
            return true
        }
        if (destination.exists()) {
            return false
        }
        return if (source.isDirectory) {
            moveDirectoryCrossPartition(source, destination)
        } else {
            moveFileCrossPartition(source, destination)
        }
    }

    private fun moveFileCrossPartition(source: File, destination: File): Boolean {
        val copied = safeCopyAndVerify(source, destination)
        if (!copied) {
            val _ = safeDelete(destination)
            return false
        }
        val sourceDeleted = safeDelete(source)
        if (!sourceDeleted) {
            val _ = safeDelete(destination)
            return false
        }
        return true
    }

    private fun moveDirectoryCrossPartition(source: File, destination: File): Boolean {
        if (!ensureDirectoryExists(destination)) return false
        val children = source.listFiles() ?: return false
        for (child in children) {
            val childDest = File(destination, child.name)
            val ok = if (child.isDirectory) {
                moveDirectoryCrossPartition(child, childDest)
            } else {
                safeCopyAndVerify(child, childDest)
            }
            if (!ok) {
                val _ = safeDeleteRecursively(destination)
                return false
            }
        }
        val removedSource = safeDeleteRecursively(source)
        if (!removedSource) {
            val _ = safeDeleteRecursively(destination)
            return false
        }
        return true
    }

    fun safeCopyAndVerify(source: File, destination: File): Boolean {
        if (!source.isFile) return false
        val parent = destination.parentFile
        if (parent != null && !ensureDirectoryExists(parent)) {
            return false
        }
        val expectedLength = source.length()
        val copyOk = runCatching {
            val buffer = ByteArray(COPY_BUFFER_SIZE)
            FileInputStream(source).use { input ->
                FileOutputStream(destination, false).use { output ->
                    var bytesRead = input.read(buffer)
                    while (bytesRead >= 0) {
                        if (bytesRead > 0) {
                            output.write(buffer, 0, bytesRead)
                        }
                        bytesRead = input.read(buffer)
                    }
                    output.fd.sync()
                }
            }
            destination.isFile && destination.length() == expectedLength
        }.getOrDefault(false)

        if (!copyOk) {
            val _ = safeDelete(destination)
        }
        return copyOk
    }
}
