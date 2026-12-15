package com.massvoid.massbim.domain.update

import com.massvoid.massbim.core.util.FileSafeguards
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Locale

class Sha256SumsParserTest {

    @Test
    fun `parses standard sha256sum lines including binary marker and relative paths`() {
        val sampleDigestA = "a".repeat(64)
        val sampleDigestB = "B".repeat(64)
        val content = """
            # Mass Void release checksums
            $sampleDigestA  MassVoid-v0.4.1.apk
            $sampleDigestB *./dist/MassVoid-v0.5.0.apk
        """.trimIndent()

        assertEquals(
            sampleDigestA,
            Sha256SumsParser.parseExpectedHash(content, "MassVoid-v0.4.1.apk"),
        )
        assertEquals(
            "b".repeat(64),
            Sha256SumsParser.parseExpectedHash(content, "massvoid-v0.5.0.apk"),
        )
        assertNull(Sha256SumsParser.parseExpectedHash(content, "MassVoid-v9.9.9.apk"))
    }

    @Test
    fun `verifies matching apk digest and deletes apk on hash mismatch`() {
        val tempRoot = Files.createTempDirectory("massvoid-sha-test").toFile()
        try {
            val updatesDir = ApkUpdateVerifier.resolveUpdatesCacheDir(tempRoot)
            val createdDir = FileSafeguards.ensureDirectoryExists(updatesDir)
            assertTrue(createdDir)

            val apkFile = File(updatesDir, "MassVoid-v0.5.0.apk")
            val payloadBytes = "mock-apk-payload-v0.5.0".toByteArray()
            apkFile.writeBytes(payloadBytes)

            val expectedSha = sha256Hex(payloadBytes)
            val validSums = "$expectedSha  MassVoid-v0.5.0.apk\n"

            val validOutcome = ApkUpdateVerifier.verifySha256AndCleanupOnMismatch(
                apkFile = apkFile,
                sha256SumsContent = validSums,
                expectedAssetName = "MassVoid-v0.5.0.apk",
            )
            assertTrue(validOutcome is UpdateVerificationOutcome.Verified)
            assertTrue(apkFile.exists())

            val badSums = "${"0".repeat(64)}  MassVoid-v0.5.0.apk\n"
            val mismatchOutcome = ApkUpdateVerifier.verifySha256AndCleanupOnMismatch(
                apkFile = apkFile,
                sha256SumsContent = badSums,
                expectedAssetName = "MassVoid-v0.5.0.apk",
            )
            assertTrue(mismatchOutcome is UpdateVerificationOutcome.Rejected)
            assertFalse(apkFile.exists())
        } finally {
            val _ = FileSafeguards.safeDeleteRecursively(tempRoot)
        }
    }

    @Test
    fun `cleanupStaleUpdates removes leftover files in cache updates directory`() {
        val tempRoot = Files.createTempDirectory("massvoid-stale-test").toFile()
        try {
            val updatesDir = ApkUpdateVerifier.resolveUpdatesCacheDir(tempRoot)
            assertTrue(FileSafeguards.ensureDirectoryExists(updatesDir))

            val staleApk = File(updatesDir, "MassVoid-v0.4.0.apk")
            staleApk.writeText("stale")
            val stalePart = File(updatesDir, "MassVoid-v0.5.0.apk.part")
            stalePart.writeText("partial")

            val removed = ApkUpdateVerifier.cleanupStaleUpdates(tempRoot)
            assertEquals(2, removed)
            assertFalse(staleApk.exists())
            assertFalse(stalePart.exists())
        } finally {
            val _ = FileSafeguards.safeDeleteRecursively(tempRoot)
        }
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString(separator = "") { b ->
            String.format(Locale.ROOT, "%02x", b)
        }
    }
}
