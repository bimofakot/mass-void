package com.massvoid.massbim.domain.update

import java.util.Locale

/**
 * Parser berkas SHA256SUMS.txt standar format `sha256sum`:
 * `<64-hex>  MassVoid-v0.5.0.apk` atau `<64-hex> *MassVoid-v0.5.0.apk`
 */
object Sha256SumsParser {

    private val SHA256_LINE_REGEX = Regex("^([0-9a-fA-F]{64})\\s+\\*?(.+)$")

    fun parseExpectedHash(sumsContent: String, targetFileName: String): String? {
        val normalizedTarget = targetFileName.trim().lowercase(Locale.ROOT)
        if (normalizedTarget.isEmpty() || sumsContent.isBlank()) {
            return null
        }

        val lines = sumsContent.lineSequence()
        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue

            val match = SHA256_LINE_REGEX.matchEntire(line) ?: continue
            val hexDigest = match.groupValues[1].lowercase(Locale.ROOT)
            val fileToken = match.groupValues[2]
                .trim()
                .removePrefix("./")
                .substringAfterLast('/')
                .substringAfterLast('\\')
                .lowercase(Locale.ROOT)

            if (fileToken == normalizedTarget) {
                return hexDigest
            }
        }
        return null
    }
}
