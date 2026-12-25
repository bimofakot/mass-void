package com.massbim.massvoid.domain.appcontrol

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.massbim.massvoid.core.util.FileSafeguards
import com.massbim.massvoid.domain.WhitelistMatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * APK Extractor (v0.7.0):
 * - Mengekstrak Single APK (.apk) atau Split APK Bundle (.apks ZIP) dari aplikasi terpasang.
 * - Menyimpan ke Download/MassVoid_APKs/ (MediaStore.Downloads pada API 29+ atau FileSafeguards).
 * - Menyediakan URI FileProvider untuk berbagi APK langsung via Intent.ACTION_SEND.
 */
object ApkExtractor {

    private const val BUFFER_SIZE = 64 * 1024
    private const val EXPORT_SUBFOLDER = "MassVoid_APKs"
    private const val SHARE_CACHE_DIR = "extracted_apks"

    fun buildSafeExportFileName(
        app: InstalledAppRecord,
        isSplitBundle: Boolean = app.isSplitApk,
    ): String {
        val cleanLabel = app.appLabel
            .replace(Regex("[^A-Za-z0-9._-]+"), "_")
            .trim('_')
            .ifEmpty { app.packageName }
        val cleanVersion = app.versionName
            .replace(Regex("[^A-Za-z0-9._-]+"), "_")
            .trim('_')
            .ifEmpty { app.versionCode.toString() }
        val ext = if (isSplitBundle) "apks" else "apk"
        return "${cleanLabel}_v${cleanVersion}.$ext"
    }

    private fun resolveReadableSplitApks(
        baseApk: File,
        splitPaths: List<String>,
    ): List<File> {
        val baseCanonical = WhitelistMatcher.toCanonicalPath(baseApk)
        val seen = HashSet<String>()
        seen.add(baseCanonical)
        val readable = ArrayList<File>(splitPaths.size)
        for (rawPath in splitPaths) {
            val file = File(rawPath)
            if (!file.isFile || !file.canRead() || file.length() <= 0L) continue
            val canonical = WhitelistMatcher.toCanonicalPath(file)
            if (seen.add(canonical)) {
                readable.add(file)
            }
        }
        return readable
    }

    suspend fun extractToDownloads(
        context: Context,
        app: InstalledAppRecord,
        sdkInt: Int = Build.VERSION.SDK_INT,
        overrideExportDir: File? = null,
    ): ApkExtractionOutcome = withContext(Dispatchers.IO) {
        val sourceFile = File(app.sourceApkPath)
        if (!sourceFile.isFile || !sourceFile.canRead()) {
            return@withContext ApkExtractionOutcome.Failure(
                "Berkas APK sumber untuk ${app.appLabel} tidak dapat dibaca oleh sistem.",
            )
        }

        val splitFiles = resolveReadableSplitApks(sourceFile, app.splitApkPaths)
        val isSplitBundle = splitFiles.isNotEmpty()
        val exportFileName = buildSafeExportFileName(app, isSplitBundle = isSplitBundle)
        val mimeType = if (isSplitBundle) "application/zip" else "application/vnd.android.package-archive"

        if (overrideExportDir == null && sdkInt >= Build.VERSION_CODES.Q) {
            val mediaStoreOutcome = writeViaMediaStoreDownloads(
                context = context,
                fileName = exportFileName,
                mimeType = mimeType,
                sourceFile = sourceFile,
                splitFiles = splitFiles,
                packageName = app.packageName,
            )
            if (mediaStoreOutcome != null) {
                return@withContext mediaStoreOutcome
            }
        }

        val targetDir = overrideExportDir ?: File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            EXPORT_SUBFOLDER,
        )
        if (!FileSafeguards.ensureDirectoryExists(targetDir)) {
            return@withContext ApkExtractionOutcome.Failure(
                "Gagal membuat folder tujuan Download/$EXPORT_SUBFOLDER.",
            )
        }

        val targetFile = resolveUniqueTargetFile(targetDir, exportFileName)
        val writeOk = runCatching {
            FileOutputStream(targetFile, false).use { out ->
                writeApkOrBundle(sourceFile, splitFiles, out)
                out.fd.sync()
            }
            targetFile.isFile && targetFile.length() > 0L
        }.getOrDefault(false)

        if (!writeOk) {
            val _ = FileSafeguards.safeDelete(targetFile)
            return@withContext ApkExtractionOutcome.Failure(
                "Gagal menulis APK ${app.appLabel} ke penyimpanan.",
            )
        }

        val _ = runCatching {
            MediaScannerConnection.scanFile(
                context.applicationContext,
                arrayOf(targetFile.canonicalPath),
                arrayOf(mimeType),
                null,
            )
        }.getOrNull()

        ApkExtractionOutcome.Success(
            packageName = app.packageName,
            displayFileName = targetFile.name,
            outputLocationLabel = "Download/$EXPORT_SUBFOLDER/${targetFile.name}",
            isSplitBundle = isSplitBundle,
            totalBytes = targetFile.length(),
        )
    }

    suspend fun prepareShareUri(
        context: Context,
        app: InstalledAppRecord,
        uriResolver: (Context, String, File) -> Uri = { ctx, authority, file ->
            FileProvider.getUriForFile(ctx, authority, file)
        },
    ): Pair<Uri, String>? = withContext(Dispatchers.IO) {
        val sourceFile = File(app.sourceApkPath)
        if (!sourceFile.isFile || !sourceFile.canRead()) return@withContext null

        val shareDir = File(context.cacheDir, SHARE_CACHE_DIR)
        if (!FileSafeguards.ensureDirectoryExists(shareDir)) return@withContext null

        // Bersihkan file ekstrak cache lama agar cache tidak menumpuk
        shareDir.listFiles()?.forEach { oldFile ->
            if (oldFile.isFile) {
                val _ = FileSafeguards.safeDelete(oldFile)
            }
        }

        val splitFiles = resolveReadableSplitApks(sourceFile, app.splitApkPaths)
        val isSplitBundle = splitFiles.isNotEmpty()
        val exportName = buildSafeExportFileName(app, isSplitBundle = isSplitBundle)
        val outFile = File(shareDir, exportName)

        val writeOk = runCatching {
            FileOutputStream(outFile, false).use { out ->
                writeApkOrBundle(sourceFile, splitFiles, out)
                out.fd.sync()
            }
            outFile.isFile && outFile.length() > 0L
        }.getOrDefault(false)

        if (!writeOk) {
            val _ = FileSafeguards.safeDelete(outFile)
            return@withContext null
        }

        val uri = runCatching {
            uriResolver(context, "${context.packageName}.fileprovider", outFile)
        }.getOrNull() ?: return@withContext null

        val mime = if (isSplitBundle) "application/zip" else "application/vnd.android.package-archive"
        uri to mime
    }

    private fun writeViaMediaStoreDownloads(
        context: Context,
        fileName: String,
        mimeType: String,
        sourceFile: File,
        splitFiles: List<File>,
        packageName: String,
    ): ApkExtractionOutcome? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$EXPORT_SUBFOLDER")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = runCatching {
            resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        }.getOrNull() ?: return null

        var totalWrittenBytes = 0L
        val writeSuccess = runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                totalWrittenBytes = writeApkOrBundle(sourceFile, splitFiles, out)
                out.flush()
            } ?: return@runCatching false
            true
        }.getOrDefault(false)

        if (!writeSuccess || totalWrittenBytes <= 0L) {
            val _ = runCatching { resolver.delete(uri, null, null) }.getOrNull()
            return null
        }

        val publishValues = ContentValues().apply {
            put(MediaStore.Downloads.IS_PENDING, 0)
        }
        val _ = runCatching { resolver.update(uri, publishValues, null, null) }.getOrDefault(0)

        return ApkExtractionOutcome.Success(
            packageName = packageName,
            displayFileName = fileName,
            outputLocationLabel = "Download/$EXPORT_SUBFOLDER/$fileName",
            isSplitBundle = splitFiles.isNotEmpty(),
            totalBytes = totalWrittenBytes,
        )
    }

    internal fun writeApkOrBundle(
        baseApk: File,
        splitApks: List<File>,
        output: OutputStream,
    ): Long {
        if (splitApks.isEmpty()) {
            return copyFileToStream(baseApk, output)
        }

        var rawCopied = 0L
        val zip = ZipOutputStream(output)
        zip.setLevel(0)
        zip.putNextEntry(ZipEntry("base.apk"))
        rawCopied += copyFileToStream(baseApk, zip)
        zip.closeEntry()

        val usedNames = HashSet<String>(splitApks.size + 1)
        usedNames.add("base.apk")
        splitApks.forEachIndexed { index, splitFile ->
            val rawName = splitFile.name.ifBlank { "split_$index.apk" }
            val safeEntryName = if (usedNames.add(rawName.lowercase(Locale.ROOT))) {
                rawName
            } else {
                "split_${index}_$rawName"
            }
            zip.putNextEntry(ZipEntry(safeEntryName))
            rawCopied += copyFileToStream(splitFile, zip)
            zip.closeEntry()
        }
        zip.finish()
        zip.flush()
        return rawCopied
    }

    private fun copyFileToStream(source: File, output: OutputStream): Long {
        val buffer = ByteArray(BUFFER_SIZE)
        var total = 0L
        FileInputStream(source).use { input ->
            var read = input.read(buffer)
            while (read >= 0) {
                if (read > 0) {
                    output.write(buffer, 0, read)
                    total += read
                }
                read = input.read(buffer)
            }
        }
        return total
    }

    private fun resolveUniqueTargetFile(dir: File, desiredName: String): File {
        val initial = File(dir, desiredName)
        if (!initial.exists()) return initial
        val dotIndex = desiredName.lastIndexOf('.')
        val (base, ext) = if (dotIndex > 0) {
            desiredName.substring(0, dotIndex) to desiredName.substring(dotIndex)
        } else {
            desiredName to ""
        }
        var attempt = 1
        while (attempt <= 99) {
            val candidate = File(dir, "${base}_$attempt$ext")
            if (!candidate.exists()) return candidate
            attempt++
        }
        return File(dir, "${base}_${System.currentTimeMillis()}$ext")
    }
}
