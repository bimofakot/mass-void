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

    fun isWithinRoot(candidateCanonical: String, rootCanonical: String): Boolean {
        if (candidateCanonical.isEmpty() || rootCanonical.isEmpty()) return false
        return candidateCanonical == rootCanonical ||
            candidateCanonical.startsWith("$rootCanonical${File.separator}")
    }
}
