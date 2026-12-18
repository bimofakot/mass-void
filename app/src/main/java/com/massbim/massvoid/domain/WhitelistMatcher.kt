package com.massbim.massvoid.domain

import java.io.File
import java.util.Locale

object WhitelistMatcher {

    private const val PRIMARY_EMULATED_PREFIX = "/storage/emulated/0"

    /**
     * Menormalkan path kanonis agar konsisten di seluruh lapisan logika, Room 3, dan JSON
     * memakai Locale.ROOT tanpa trailing separator (kecuali root "/").
     */
    fun normalizePath(rawPath: String): String {
        val trimmed = rawPath.trim()
        if (trimmed.isEmpty()) return ""

        val unified = trimmed
            .replace('\\', File.separatorChar)
            .replace(Regex("${Regex.escape(File.separator)}+"), File.separator)

        return if (unified.length > 1 && unified.endsWith(File.separatorChar)) {
            unified.dropLast(1)
        } else {
            unified
        }
    }

    fun toCanonicalPath(file: File): String {
        val raw = runCatching { file.canonicalPath }.getOrElse { file.absolutePath }
        return normalizePath(raw)
    }

    /**
     * Memeriksa apakah [candidateCanonicalPath] merupakan folder yang dilindungi atau subfolder di dalamnya.
     * Menggunakan batas pemisah folder (`File.separator`) agar path bernama mirip seperti
     * `/storage/emulated/0/FotoLama` tidak keliru dianggap cocok dengan `/storage/emulated/0/Foto`.
     */
    fun isWhitelisted(
        candidateCanonicalPath: String,
        whitelistedPaths: Set<String>,
    ): Boolean {
        val normalizedCandidate = normalizePath(candidateCanonicalPath)
        if (normalizedCandidate.isEmpty() || whitelistedPaths.isEmpty()) {
            return false
        }

        for (rawWhitelisted in whitelistedPaths) {
            val normalizedWhitelisted = normalizePath(rawWhitelisted)
            if (normalizedWhitelisted.isEmpty()) continue

            if (normalizedWhitelisted == File.separator) {
                if (normalizedCandidate.startsWith(File.separator)) {
                    return true
                }
                continue
            }

            if (normalizedCandidate == normalizedWhitelisted) {
                return true
            }

            val prefixWithBoundary = StringBuilder(normalizedWhitelisted.length + 1)
                .append(normalizedWhitelisted)
                .append(File.separatorChar)
                .toString()

            if (normalizedCandidate.startsWith(prefixWithBoundary)) {
                return true
            }
        }
        return false
    }

    fun extractFolderDisplayName(canonicalPath: String): String {
        val normalized = normalizePath(canonicalPath)
        if (normalized.isEmpty()) return ""
        if (normalized == File.separator) return File.separator
        if (normalized == PRIMARY_EMULATED_PREFIX) return "Penyimpanan Internal"
        val lastSeparatorIndex = normalized.lastIndexOf(File.separatorChar)
        return if (lastSeparatorIndex >= 0 && lastSeparatorIndex < normalized.length - 1) {
            normalized.substring(lastSeparatorIndex + 1)
        } else {
            normalized
        }
    }

    fun formatConcisePath(canonicalPath: String): String {
        val normalized = normalizePath(canonicalPath)
        return when {
            normalized == PRIMARY_EMULATED_PREFIX -> "Penyimpanan Internal"
            normalized.startsWith("$PRIMARY_EMULATED_PREFIX${File.separatorChar}") -> {
                "Penyimpanan Internal" + normalized.removePrefix(PRIMARY_EMULATED_PREFIX)
            }
            else -> normalized
        }
    }

    fun compareCaseInsensitiveRoot(a: String, b: String): Int {
        return a.lowercase(Locale.ROOT).compareTo(b.lowercase(Locale.ROOT))
    }
}
