package com.massvoid.massbim.core.util

import java.io.File

/**
 * Pembungkus aman operasi File standar agar setiap nilai balik Boolean
 * dibaca dan dikembalikan secara eksplisit (patuh Unused Return Value Checker Kotlin 2.5.0).
 */
object FileSafeguards {

    fun ensureDirectoryExists(directory: File): Boolean {
        if (directory.exists()) {
            return directory.isDirectory
        }
        val created: Boolean = directory.mkdirs()
        return created || directory.isDirectory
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
}
