package com.massbim.massvoid.domain

import java.io.File
import java.util.Locale

internal object PathSecurityGuards {

    private val PRIVATE_APP_PREFIXES = listOf(
        "/data/data",
        "/data/user",
        "/data/user_de",
    )

    fun containsNullByte(value: String): Boolean = '\u0000' in value

    fun hasTraversalSegment(path: String): Boolean {
        return path.split('/', '\\').any { segment -> segment == ".." }
    }

    fun isPrivateAppPath(canonicalPath: String): Boolean {
        val lower = canonicalPath.lowercase(Locale.ROOT)
        return PRIVATE_APP_PREFIXES.any { prefix ->
            lower == prefix || lower.startsWith("$prefix/")
        }
    }

    fun isAbsolutePath(path: String): Boolean {
        if (path.startsWith("/")) return true
        // Treat Windows drive-letter paths (e.g. C:/ or C:\) as absolute only on Windows JVM tests.
        return File.separatorChar == '\\' &&
            path.length >= 3 &&
            path[0].isLetter() &&
            path[1] == ':' &&
            (path[2] == '/' || path[2] == '\\')
    }

    fun isWithinRoot(candidateCanonical: String, rootCanonical: String): Boolean {
        val candidate = WhitelistMatcher.normalizePath(candidateCanonical)
        val root = WhitelistMatcher.normalizePath(rootCanonical)
        if (candidate.isEmpty() || root.isEmpty()) return false
        if (root == "/") return candidate.startsWith("/")
        return candidate == root || candidate.startsWith("$root/")
    }
}
