package com.massbim.massvoid.domain.trash

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import com.massbim.massvoid.domain.scanner.JunkFindingKind
import com.massbim.massvoid.domain.scanner.MediaTypeClassifier
import com.massbim.massvoid.domain.scanner.ScanFindingItem
import java.io.File
import java.util.Locale

object MediaStoreTrashHelper {

    private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")
    private val VIDEO_EXTS = setOf("mp4", "mkv", "webm", "3gp", "mov", "avi", "m4v")
    private val AUDIO_EXTS = setOf("mp3", "ogg", "oga", "opus", "m4a", "aac", "wav", "amr", "flac", "3ga")

    fun resolveMimeType(fileName: String, isDirectory: Boolean = false): String {
        if (isDirectory) return "inode/directory"
        val ext = MediaTypeClassifier.extractExtensionLower(fileName)
        if (ext.isEmpty()) return "application/octet-stream"
        val systemMime = runCatching {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        }.getOrNull()?.lowercase(Locale.ROOT)
        if (!systemMime.isNullOrBlank()) return systemMime
        return when (ext) {
            in IMAGE_EXTS -> "image/*"
            in VIDEO_EXTS -> "video/*"
            in AUDIO_EXTS -> "audio/*"
            "apk" -> "application/vnd.android.package-archive"
            else -> "application/octet-stream"
        }
    }

    fun isMediaMimeType(mimeType: String): Boolean {
        val lower = mimeType.lowercase(Locale.ROOT)
        return lower.startsWith("image/") || lower.startsWith("video/") || lower.startsWith("audio/")
    }

    fun isEligibleForTier1MediaStoreTrash(
        item: ScanFindingItem,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): Boolean {
        if (sdkInt < Build.VERSION_CODES.R) return false
        if (item.isDirectory) return false
        if (item.kind == JunkFindingKind.THUMBNAIL_CACHE ||
            item.kind == JunkFindingKind.ORPHAN_TRASHED ||
            item.kind == JunkFindingKind.NOMEDIA_MARKER ||
            item.kind == JunkFindingKind.TEMP_FILE
        ) {
            return false
        }
        val mime = resolveMimeType(item.name, isDirectory = false)
        return isMediaMimeType(mime)
    }

    fun resolveMediaStoreUri(
        context: Context,
        canonicalPath: String,
        mimeType: String,
        includeTrashed: Boolean = false,
    ): Uri? {
        val resolver = context.contentResolver
        val normalizedMime = mimeType.lowercase(Locale.ROOT)
        val collectionUris = buildList {
            when {
                normalizedMime.startsWith("image/") -> add(MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
                normalizedMime.startsWith("video/") -> add(MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
                normalizedMime.startsWith("audio/") -> add(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI)
            }
            add(MediaStore.Files.getContentUri("external"))
        }

        val candidatePaths = listOf(canonicalPath, File(canonicalPath).absolutePath).distinct()
        val projection = arrayOf(MediaStore.MediaColumns._ID)

        for (collectionUri in collectionUris) {
            for (pathCandidate in candidatePaths) {
                val foundUri = querySingleUriByPath(
                    resolver = resolver,
                    collectionUri = collectionUri,
                    projection = projection,
                    path = pathCandidate,
                    includeTrashed = includeTrashed,
                )
                if (foundUri != null) {
                    return foundUri
                }
            }
        }
        return null
    }

    private fun querySingleUriByPath(
        resolver: ContentResolver,
        collectionUri: Uri,
        projection: Array<String>,
        path: String,
        includeTrashed: Boolean,
    ): Uri? {
        return runCatching {
            val cursor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val queryArgs = Bundle().apply {
                    putString(ContentResolver.QUERY_ARG_SQL_SELECTION, "${MediaStore.MediaColumns.DATA} = ?")
                    putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, arrayOf(path))
                    if (includeTrashed) {
                        putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
                    }
                }
                resolver.query(collectionUri, projection, queryArgs, null)
            } else {
                resolver.query(
                    collectionUri,
                    projection,
                    "${MediaStore.MediaColumns.DATA} = ?",
                    arrayOf(path),
                    null,
                )
            }
            cursor?.use { c ->
                if (c.moveToFirst()) {
                    val id = c.getLong(0)
                    ContentUris.withAppendedId(collectionUri, id)
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    enum class MediaStoreUriStatus {
        TRASHED,
        ACTIVE_NOT_TRASHED,
        MISSING,
        UNAVAILABLE,
    }

    /**
     * Memeriksa status IS_TRASHED secara langsung di MediaStore sekaligus membedakan
     * URI yang benar-benar hilang (MISSING) dari kegagalan kueri sementara (UNAVAILABLE).
     */
    fun queryDetailedMediaStoreStates(
        context: Context,
        uris: List<Uri>,
    ): Map<Uri, MediaStoreUriStatus> {
        if (uris.isEmpty()) return emptyMap()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return uris.associateWith { MediaStoreUriStatus.UNAVAILABLE }
        }
        val resolver = context.contentResolver
        val result = LinkedHashMap<Uri, MediaStoreUriStatus>(uris.size)
        val projection = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.IS_TRASHED)

        for (uri in uris) {
            val status = runCatching {
                val args = Bundle().apply {
                    putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
                }
                val cursor = resolver.query(uri, projection, args, null)
                    ?: return@runCatching MediaStoreUriStatus.UNAVAILABLE
                cursor.use { c ->
                    if (!c.moveToFirst()) {
                        MediaStoreUriStatus.MISSING
                    } else {
                        val colIdx = c.getColumnIndex(MediaStore.MediaColumns.IS_TRASHED)
                        if (colIdx >= 0 && c.getInt(colIdx) == 1) {
                            MediaStoreUriStatus.TRASHED
                        } else {
                            MediaStoreUriStatus.ACTIVE_NOT_TRASHED
                        }
                    }
                }
            }.getOrElse { MediaStoreUriStatus.UNAVAILABLE }
            result[uri] = status
        }
        return result
    }

    /**
     * Memeriksa status IS_TRASHED secara langsung di MediaStore.
     * Penting untuk menangani partial cancel sesudah MediaStore.createTrashRequest() kembali.
     */
    fun queryTrashedStates(context: Context, uris: List<Uri>): Map<Uri, Boolean?> {
        return queryDetailedMediaStoreStates(context, uris).mapValues { (_, status) ->
            when (status) {
                MediaStoreUriStatus.TRASHED -> true
                MediaStoreUriStatus.ACTIVE_NOT_TRASHED -> false
                MediaStoreUriStatus.MISSING,
                MediaStoreUriStatus.UNAVAILABLE -> null
            }
        }
    }

    fun createTrashRequestIntentSender(
        context: Context,
        uris: List<Uri>,
        putInTrash: Boolean,
    ): IntentSender? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || uris.isEmpty()) return null
        return runCatching {
            MediaStore.createTrashRequest(context.contentResolver, uris, putInTrash).intentSender
        }.getOrNull()
    }

    fun createDeleteRequestIntentSender(
        context: Context,
        uris: List<Uri>,
    ): IntentSender? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || uris.isEmpty()) return null
        return runCatching {
            MediaStore.createDeleteRequest(context.contentResolver, uris).intentSender
        }.getOrNull()
    }

    enum class DirectDeleteResult {
        DELETED,
        CONSENT_REQUIRED,
        FAILED,
    }

    fun deleteMediaStoreUriWithStatus(context: Context, uri: Uri): DirectDeleteResult {
        return try {
            val deleted = context.contentResolver.delete(uri, null, null)
            if (deleted > 0) DirectDeleteResult.DELETED else DirectDeleteResult.FAILED
        } catch (_: SecurityException) {
            // Mencakup RecoverableSecurityException pada Android 11+ tanpa MANAGE_EXTERNAL_STORAGE
            DirectDeleteResult.CONSENT_REQUIRED
        } catch (_: IllegalArgumentException) {
            DirectDeleteResult.FAILED
        } catch (_: UnsupportedOperationException) {
            DirectDeleteResult.FAILED
        }
    }

    fun deleteMediaStoreUriDirectly(context: Context, uri: Uri): Boolean {
        return deleteMediaStoreUriWithStatus(context, uri) == DirectDeleteResult.DELETED
    }

    fun scanMediaPaths(context: Context, paths: List<String>) {
        val cleanedPaths = paths
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        if (cleanedPaths.isEmpty()) return
        val _ = runCatching {
            MediaScannerConnection.scanFile(
                context.applicationContext,
                cleanedPaths.toTypedArray(),
                null,
                null,
            )
        }
    }
}
