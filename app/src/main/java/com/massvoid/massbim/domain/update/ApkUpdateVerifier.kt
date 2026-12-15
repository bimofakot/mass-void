package com.massvoid.massbim.domain.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import com.massvoid.massbim.core.util.FileSafeguards
import java.io.File
import java.security.MessageDigest
import java.util.Locale

sealed interface UpdateVerificationOutcome {
    data object Verified : UpdateVerificationOutcome
    data class Rejected(val reason: String) : UpdateVerificationOutcome
}

/**
 * Verifikator keamanan APK pembaruan sebelum diluncurkan ke installer sistem:
 * 1. Verifikasi SHA-256 terhadap SHA256SUMS.txt.
 * 2. Verifikasi sidik jari sertifikat signing key terhadap aplikasi Mass Void yang sedang berjalan.
 * Jika verifikasi gagal, berkas APK wajib dihapus lewat FileSafeguards.safeDelete().
 */
object ApkUpdateVerifier {

    private const val UPDATES_SUBDIR = "updates"

    fun resolveUpdatesCacheDir(cacheDir: File): File {
        return File(cacheDir, UPDATES_SUBDIR)
    }

    fun cleanupStaleUpdates(cacheDir: File): Int {
        val updatesDir = resolveUpdatesCacheDir(cacheDir)
        if (!updatesDir.exists() || !updatesDir.isDirectory) {
            return 0
        }
        val children = updatesDir.listFiles() ?: return 0
        var removedCount = 0
        for (child in children) {
            if (child.isFile) {
                val deleted = FileSafeguards.safeDelete(child)
                if (deleted) {
                    removedCount++
                }
            }
        }
        return removedCount
    }

    fun computeFileSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(8_192)
        file.inputStream().use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return toHexLowerRoot(digest.digest())
    }

    fun verifySha256AndCleanupOnMismatch(
        apkFile: File,
        sha256SumsContent: String,
        expectedAssetName: String,
    ): UpdateVerificationOutcome {
        if (!apkFile.exists() || !apkFile.isFile) {
            return UpdateVerificationOutcome.Rejected("Berkas APK unduhan tidak ditemukan.")
        }

        val expectedHash = Sha256SumsParser.parseExpectedHash(
            sumsContent = sha256SumsContent,
            targetFileName = expectedAssetName,
        )
        if (expectedHash == null) {
            val _ = FileSafeguards.safeDelete(apkFile)
            return UpdateVerificationOutcome.Rejected(
                "Checksum SHA-256 untuk $expectedAssetName tidak ditemukan di SHA256SUMS.txt.",
            )
        }

        val actualHash = runCatching { computeFileSha256(apkFile) }.getOrNull()
        if (actualHash == null || actualHash != expectedHash) {
            val _ = FileSafeguards.safeDelete(apkFile)
            return UpdateVerificationOutcome.Rejected(
                "Verifikasi SHA-256 gagal. Berkas APK dihapus demi keamanan karena tidak cocok dengan rilis resmi.",
            )
        }

        return UpdateVerificationOutcome.Verified
    }

    fun verifySigningCertificate(
        context: Context,
        apkFile: File,
    ): UpdateVerificationOutcome {
        if (!apkFile.exists() || !apkFile.isFile) {
            return UpdateVerificationOutcome.Rejected("Berkas APK tidak ditemukan untuk verifikasi sertifikat.")
        }

        val pm = context.packageManager
        val currentAppPackageInfo = readInstalledPackageSigningInfo(pm, context.packageName)
        val archivePackageInfo = readArchivePackageSigningInfo(pm, apkFile.absolutePath)

        val currentFingerprints = extractSigningFingerprints(currentAppPackageInfo)
        val archiveFingerprints = extractActiveArchiveFingerprints(archivePackageInfo)

        if (currentFingerprints.isEmpty() || archiveFingerprints.isEmpty()) {
            val _ = FileSafeguards.safeDelete(apkFile)
            return UpdateVerificationOutcome.Rejected(
                "Sertifikat penandatanganan APK tidak dapat dibaca. Pemasangan dibatalkan dan berkas dihapus.",
            )
        }

        if (archivePackageInfo?.packageName != null && archivePackageInfo.packageName != context.packageName) {
            val _ = FileSafeguards.safeDelete(apkFile)
            return UpdateVerificationOutcome.Rejected(
                "ID paket APK (${archivePackageInfo.packageName}) tidak cocok dengan Mass Void.",
            )
        }

        val allSignersTrusted = archiveFingerprints.all { it in currentFingerprints }
        if (!allSignersTrusted) {
            val _ = FileSafeguards.safeDelete(apkFile)
            return UpdateVerificationOutcome.Rejected(
                "Tanda tangan digital (signing key) APK tidak cocok dengan aplikasi Mass Void terpasang. Berkas dihapus demi keamanan.",
            )
        }

        return UpdateVerificationOutcome.Verified
    }

    private fun readInstalledPackageSigningInfo(
        pm: PackageManager,
        packageName: String,
    ): PackageInfo? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
            }
        }.getOrNull()
    }

    private fun readArchivePackageSigningInfo(
        pm: PackageManager,
        archiveFilePath: String,
    ): PackageInfo? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    archiveFilePath,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(archiveFilePath, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(archiveFilePath, PackageManager.GET_SIGNATURES)
            }
        }.getOrNull()
    }

    private fun extractSigningFingerprints(packageInfo: PackageInfo?): Set<String> {
        if (packageInfo == null) return emptySet()
        val signatures: Array<Signature>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = packageInfo.signingInfo
            val history = signingInfo?.signingCertificateHistory
            val active = signingInfo?.apkContentsSigners
            when {
                !history.isNullOrEmpty() -> history
                else -> active
            }
        } else {
            @Suppress("DEPRECATION")
            packageInfo.signatures
        }
        return signatures.orEmpty().map { signatureSha256(it) }.toSet()
    }

    private fun extractActiveArchiveFingerprints(packageInfo: PackageInfo?): Set<String> {
        if (packageInfo == null) return emptySet()
        val signatures: Array<Signature>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = packageInfo.signingInfo
            signingInfo?.apkContentsSigners?.takeIf { it.isNotEmpty() }
                ?: signingInfo?.signingCertificateHistory
        } else {
            @Suppress("DEPRECATION")
            packageInfo.signatures
        }
        return signatures.orEmpty().map { signatureSha256(it) }.toSet()
    }

    private fun signatureSha256(signature: Signature): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(signature.toByteArray())
        return toHexLowerRoot(digest)
    }

    private fun toHexLowerRoot(bytes: ByteArray): String {
        return bytes.joinToString(separator = "") { byte ->
            String.format(Locale.ROOT, "%02x", byte)
        }
    }
}
