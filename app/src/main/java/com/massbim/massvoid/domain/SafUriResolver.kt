package com.massbim.massvoid.domain

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.MediaStore
import java.io.File
import java.util.Locale

data class ResolvedSafFolder(
    val canonicalPath: String,
    val displayName: String,
    val treeUriString: String?,
)

enum class SafResolutionError {
    EMPTY_OR_INVALID_URI,
    UNSUPPORTED_SCHEME,
    UNSUPPORTED_PROVIDER,
    PATH_TRAVERSAL_REJECTED,
    UNKNOWN_VOLUME,
    UNRESOLVABLE_DOCUMENT_ID,
}

sealed interface SafResolutionResult {
    data class Success(val folder: ResolvedSafFolder) : SafResolutionResult
    data class Failure(
        val error: SafResolutionError,
        val reason: String,
    ) : SafResolutionResult
}

data class StorageRootOption(
    val id: String,
    val isPrimary: Boolean,
    val rootDirectory: File,
    val canonicalPath: String,
    val label: String,
)

object SafUriResolver {

    private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"
    private const val DOWNLOADS_AUTHORITY = "com.android.providers.downloads.documents"

    private val SUPPORTED_OEM_DOCUMENT_AUTHORITIES = setOf(
        "com.sec.android.app.myfiles.provider",
        "com.sec.android.app.myfiles.documents",
        "com.mi.android.globalfileexplorer.myprovider",
        "com.android.fileexplorer.myprovider",
        "com.coloros.filemanager.documents",
        "com.oplus.filemanager.documents",
        "com.oneplus.filemanager.documents",
        "com.vivo.filemanager.documents",
        "com.iqoo.filemanager.documents",
        "com.huawei.filemanager.documents",
        "com.hihonor.filemanager.documents",
        "com.google.android.apps.nbu.files.provider",
    )

    fun takePersistablePermission(context: Context, uri: Uri): Boolean {
        val resolver = context.contentResolver
        val rwFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        val rwSuccess = runCatching {
            resolver.takePersistableUriPermission(uri, rwFlags)
            true
        }.getOrDefault(false)
        val readSuccess = rwSuccess || runCatching {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            true
        }.getOrDefault(false)
        if (!readSuccess) return false
        return runCatching {
            resolver.persistedUriPermissions.any { persisted ->
                persisted.uri == uri && persisted.isReadPermission
            }
        }.getOrDefault(readSuccess)
    }

    fun hasPersistedPermissionForVolume(context: Context, volumeId: String): Boolean {
        val targetVolume = volumeId.trim().lowercase(Locale.ROOT)
        if (targetVolume.isEmpty()) return false
        val persistedList = runCatching {
            context.contentResolver.persistedUriPermissions
        }.getOrNull().orEmpty()
        for (persisted in persistedList) {
            if (!persisted.isReadPermission) continue
            val uri = persisted.uri
            val authority = uri.authority?.lowercase(Locale.ROOT)
            if (authority != EXTERNAL_STORAGE_AUTHORITY) continue
            val docId = extractTreeDocumentId(context, uri) ?: continue
            val colonIndex = docId.indexOf(':')
            val docVolume = (if (colonIndex >= 0) docId.substring(0, colonIndex) else docId)
                .trim()
                .lowercase(Locale.ROOT)
            if (docVolume == targetVolume) {
                return true
            }
        }
        return false
    }

    fun resolveTreeUri(context: Context, uri: Uri): ResolvedSafFolder? {
        return (resolveTreeUriDetailed(context, uri) as? SafResolutionResult.Success)?.folder
    }

    fun resolveTreeUriDetailed(context: Context, uri: Uri): SafResolutionResult {
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
            ?: return SafResolutionResult.Failure(
                error = SafResolutionError.EMPTY_OR_INVALID_URI,
                reason = "URI SAF tidak memiliki skema.",
            )

        if (scheme == "file") {
            return resolveFileSchemeUri(uri)
        }
        if (scheme != "content") {
            return SafResolutionResult.Failure(
                error = SafResolutionError.UNSUPPORTED_SCHEME,
                reason = "Skema URI tidak didukung: $scheme",
            )
        }

        val authority = uri.authority?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
            ?: return SafResolutionResult.Failure(
                error = SafResolutionError.EMPTY_OR_INVALID_URI,
                reason = "URI content tidak memiliki authority.",
            )

        val isSupportedAuthority = authority == EXTERNAL_STORAGE_AUTHORITY ||
            authority == DOWNLOADS_AUTHORITY ||
            authority in SUPPORTED_OEM_DOCUMENT_AUTHORITIES
        if (!isSupportedAuthority) {
            return SafResolutionResult.Failure(
                error = SafResolutionError.UNSUPPORTED_PROVIDER,
                reason = "Provider SAF tidak didukung untuk resolusi path lokal: $authority",
            )
        }

        val documentId = extractTreeDocumentId(context, uri)
            ?: return SafResolutionResult.Failure(
                error = SafResolutionError.UNRESOLVABLE_DOCUMENT_ID,
                reason = "Document ID SAF tidak dapat diekstrak.",
            )

        @Suppress("DEPRECATION")
        val primaryRoot = Environment.getExternalStorageDirectory()
        val availableRoots = listAvailableStorageRoots(context).map { it.rootDirectory }

        if (authority == DOWNLOADS_AUTHORITY) {
            return resolveDownloadsDocumentId(
                context = context,
                documentId = documentId,
                primaryRoot = primaryRoot,
                allowedRoots = availableRoots,
                treeUriString = uri.toString(),
            )
        }

        return resolveTreeDocumentIdDetailed(
            documentId = documentId,
            primaryRoot = primaryRoot,
            secondaryVolumeResolver = { volumeId ->
                findSecondaryVolumeRoot(context, volumeId)
            },
            treeUriString = uri.toString(),
            additionalAllowedRoots = availableRoots,
        )
    }

    fun resolveTreeDocumentId(
        documentId: String,
        primaryRoot: File,
        secondaryVolumeResolver: (String) -> File?,
        treeUriString: String? = null,
        additionalAllowedRoots: List<File> = emptyList(),
    ): ResolvedSafFolder? {
        return (
            resolveTreeDocumentIdDetailed(
                documentId = documentId,
                primaryRoot = primaryRoot,
                secondaryVolumeResolver = secondaryVolumeResolver,
                treeUriString = treeUriString,
                additionalAllowedRoots = additionalAllowedRoots,
            ) as? SafResolutionResult.Success
            )?.folder
    }

    fun resolveTreeDocumentIdDetailed(
        documentId: String,
        primaryRoot: File,
        secondaryVolumeResolver: (String) -> File?,
        treeUriString: String? = null,
        additionalAllowedRoots: List<File> = emptyList(),
    ): SafResolutionResult {
        val trimmedId = documentId.trim()
        if (trimmedId.isEmpty()) {
            return SafResolutionResult.Failure(
                error = SafResolutionError.UNRESOLVABLE_DOCUMENT_ID,
                reason = "Document ID kosong.",
            )
        }
        if (PathSecurityGuards.containsNullByte(trimmedId) || PathSecurityGuards.hasTraversalSegment(trimmedId)) {
            return SafResolutionResult.Failure(
                error = SafResolutionError.PATH_TRAVERSAL_REJECTED,
                reason = "Document ID mengandung segmen traversal tidak aman.",
            )
        }

        val allowedRoots = (listOf(primaryRoot) + additionalAllowedRoots)
        if (trimmedId.startsWith("raw:", ignoreCase = true)) {
            return resolveRawPathWithinRoots(
                rawPath = trimmedId.substring(4),
                allowedRoots = allowedRoots,
                treeUriString = treeUriString,
            )
        }

        val colonIndex = trimmedId.indexOf(':')
        val volumeId = if (colonIndex >= 0) trimmedId.substring(0, colonIndex) else trimmedId
        val relativePath = if (colonIndex >= 0 && colonIndex < trimmedId.length - 1) {
            trimmedId.substring(colonIndex + 1).trimStart('/', '\\')
        } else {
            ""
        }

        if (PathSecurityGuards.containsNullByte(relativePath) || PathSecurityGuards.hasTraversalSegment(relativePath)) {
            return SafResolutionResult.Failure(
                error = SafResolutionError.PATH_TRAVERSAL_REJECTED,
                reason = "Path relatif SAF mengandung segmen traversal tidak aman.",
            )
        }

        val volumeRoot: File = when {
            volumeId.equals("primary", ignoreCase = true) -> primaryRoot
            volumeId.equals("home", ignoreCase = true) -> {
                File(primaryRoot, Environment.DIRECTORY_DOCUMENTS)
            }
            else -> secondaryVolumeResolver(volumeId) ?: return SafResolutionResult.Failure(
                error = SafResolutionError.UNKNOWN_VOLUME,
                reason = "Volume penyimpanan tidak ditemukan untuk ID: $volumeId",
            )
        }

        val volumeRootCanonical = WhitelistMatcher.toCanonicalPath(volumeRoot)
        if (volumeRootCanonical.isEmpty() || PathSecurityGuards.isPrivateAppPath(volumeRootCanonical)) {
            return SafResolutionResult.Failure(
                error = SafResolutionError.PATH_TRAVERSAL_REJECTED,
                reason = "Root volume SAF tidak valid.",
            )
        }

        val resolvedFile = if (relativePath.isEmpty()) {
            volumeRoot
        } else {
            File(volumeRoot, relativePath.replace('\\', File.separatorChar))
        }

        val canonical = WhitelistMatcher.toCanonicalPath(resolvedFile)
        if (canonical.isEmpty() ||
            !PathSecurityGuards.isWithinRoot(canonical, volumeRootCanonical) ||
            PathSecurityGuards.isPrivateAppPath(canonical)
        ) {
            return SafResolutionResult.Failure(
                error = SafResolutionError.PATH_TRAVERSAL_REJECTED,
                reason = "Path hasil resolusi keluar dari batas root volume.",
            )
        }

        val displayName = if (relativePath.isEmpty() && volumeId.equals("primary", ignoreCase = true)) {
            "Penyimpanan Internal"
        } else {
            WhitelistMatcher.extractFolderDisplayName(canonical)
        }

        return SafResolutionResult.Success(
            ResolvedSafFolder(
                canonicalPath = canonical,
                displayName = displayName,
                treeUriString = treeUriString,
            ),
        )
    }

    private fun resolveFileSchemeUri(uri: Uri): SafResolutionResult {
        val rawPath = uri.path
        if (rawPath.isNullOrBlank()) {
            return SafResolutionResult.Failure(
                error = SafResolutionError.EMPTY_OR_INVALID_URI,
                reason = "URI file tidak memiliki path.",
            )
        }
        if (PathSecurityGuards.containsNullByte(rawPath) || PathSecurityGuards.hasTraversalSegment(rawPath)) {
            return SafResolutionResult.Failure(
                error = SafResolutionError.PATH_TRAVERSAL_REJECTED,
                reason = "URI file mengandung segmen traversal tidak aman.",
            )
        }
        val canonical = WhitelistMatcher.toCanonicalPath(File(rawPath))
        if (canonical.isEmpty() || PathSecurityGuards.isPrivateAppPath(canonical)) {
            return SafResolutionResult.Failure(
                error = SafResolutionError.PATH_TRAVERSAL_REJECTED,
                reason = "Path URI file mengarah ke direktori terlarang.",
            )
        }
        return SafResolutionResult.Success(
            ResolvedSafFolder(
                canonicalPath = canonical,
                displayName = WhitelistMatcher.extractFolderDisplayName(canonical),
                treeUriString = null,
            ),
        )
    }

    private fun resolveRawPathWithinRoots(
        rawPath: String,
        allowedRoots: List<File>,
        treeUriString: String?,
    ): SafResolutionResult {
        val trimmedRaw = rawPath.trim()
        if (trimmedRaw.isEmpty()) {
            return SafResolutionResult.Failure(
                error = SafResolutionError.UNRESOLVABLE_DOCUMENT_ID,
                reason = "Path raw SAF kosong.",
            )
        }
        if (PathSecurityGuards.containsNullByte(trimmedRaw) || PathSecurityGuards.hasTraversalSegment(trimmedRaw)) {
            return SafResolutionResult.Failure(
                error = SafResolutionError.PATH_TRAVERSAL_REJECTED,
                reason = "Path raw SAF mengandung segmen traversal tidak aman.",
            )
        }
        val canonical = WhitelistMatcher.toCanonicalPath(File(trimmedRaw))
        if (canonical.isEmpty() || PathSecurityGuards.isPrivateAppPath(canonical)) {
            return SafResolutionResult.Failure(
                error = SafResolutionError.PATH_TRAVERSAL_REJECTED,
                reason = "Path raw SAF tidak diizinkan.",
            )
        }

        val allowedCanonicals = allowedRoots
            .map { WhitelistMatcher.toCanonicalPath(it) }
            .filter { it.isNotEmpty() && !PathSecurityGuards.isPrivateAppPath(it) }
            .distinct()

        val insideAnyRoot = allowedCanonicals.any { rootCanonical ->
            PathSecurityGuards.isWithinRoot(canonical, rootCanonical)
        }
        if (!insideAnyRoot) {
            return SafResolutionResult.Failure(
                error = SafResolutionError.PATH_TRAVERSAL_REJECTED,
                reason = "Path raw SAF berada di luar batas volume penyimpanan.",
            )
        }

        return SafResolutionResult.Success(
            ResolvedSafFolder(
                canonicalPath = canonical,
                displayName = WhitelistMatcher.extractFolderDisplayName(canonical),
                treeUriString = treeUriString,
            ),
        )
    }

    private fun resolveDownloadsDocumentId(
        context: Context,
        documentId: String,
        primaryRoot: File,
        allowedRoots: List<File>,
        treeUriString: String,
    ): SafResolutionResult {
        val trimmedId = documentId.trim()
        if (trimmedId.isEmpty()) {
            return SafResolutionResult.Failure(
                error = SafResolutionError.UNRESOLVABLE_DOCUMENT_ID,
                reason = "Document ID Downloads kosong.",
            )
        }
        if (PathSecurityGuards.containsNullByte(trimmedId) || PathSecurityGuards.hasTraversalSegment(trimmedId)) {
            return SafResolutionResult.Failure(
                error = SafResolutionError.PATH_TRAVERSAL_REJECTED,
                reason = "Document ID Downloads mengandung segmen traversal tidak aman.",
            )
        }

        if (trimmedId.equals("downloads", ignoreCase = true)) {
            val primaryCanonical = WhitelistMatcher.toCanonicalPath(primaryRoot)
            val downloadsDir = File(primaryRoot, Environment.DIRECTORY_DOWNLOADS)
            val canonical = WhitelistMatcher.toCanonicalPath(downloadsDir)
            if (!PathSecurityGuards.isWithinRoot(canonical, primaryCanonical)) {
                return SafResolutionResult.Failure(
                    error = SafResolutionError.PATH_TRAVERSAL_REJECTED,
                    reason = "Direktori Downloads keluar dari batas penyimpanan utama.",
                )
            }
            return SafResolutionResult.Success(
                ResolvedSafFolder(
                    canonicalPath = canonical,
                    displayName = WhitelistMatcher.extractFolderDisplayName(canonical),
                    treeUriString = treeUriString,
                ),
            )
        }

        if (trimmedId.startsWith("raw:", ignoreCase = true)) {
            return resolveRawPathWithinRoots(
                rawPath = trimmedId.substring(4),
                allowedRoots = allowedRoots + primaryRoot,
                treeUriString = treeUriString,
            )
        }

        val mediaStoreId = extractNumericMediaId(trimmedId)
        if (mediaStoreId != null) {
            val queriedPath = queryDownloadPathFromMediaStore(context, mediaStoreId)
            if (!queriedPath.isNullOrBlank()) {
                return resolveRawPathWithinRoots(
                    rawPath = queriedPath,
                    allowedRoots = allowedRoots + primaryRoot,
                    treeUriString = treeUriString,
                )
            }
        }

        if (':' in trimmedId) {
            return resolveTreeDocumentIdDetailed(
                documentId = trimmedId,
                primaryRoot = primaryRoot,
                secondaryVolumeResolver = { volumeId ->
                    findSecondaryVolumeRoot(context, volumeId)
                },
                treeUriString = treeUriString,
                additionalAllowedRoots = allowedRoots,
            )
        }

        return SafResolutionResult.Failure(
            error = SafResolutionError.UNRESOLVABLE_DOCUMENT_ID,
            reason = "Document ID Downloads tidak dapat dipetakan ke path lokal.",
        )
    }

    private fun extractNumericMediaId(documentId: String): Long? {
        if (documentId.all { it.isDigit() }) {
            return documentId.toLongOrNull()
        }
        val colonIndex = documentId.indexOf(':')
        if (colonIndex > 0 && colonIndex < documentId.length - 1) {
            val prefix = documentId.substring(0, colonIndex).lowercase(Locale.ROOT)
            val suffix = documentId.substring(colonIndex + 1)
            if ((prefix == "msf" || prefix == "msd") && suffix.all { it.isDigit() }) {
                return suffix.toLongOrNull()
            }
        }
        return null
    }

    private fun queryDownloadPathFromMediaStore(context: Context, mediaId: Long): String? {
        val resolver = context.contentResolver
        val candidateCollections = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Downloads.EXTERNAL_CONTENT_URI)
            }
            add(MediaStore.Files.getContentUri("external"))
        }
        val projection = arrayOf(MediaStore.MediaColumns.DATA)

        for (collectionUri in candidateCollections) {
            val found = runCatching {
                resolver.query(
                    collectionUri,
                    projection,
                    "${MediaStore.MediaColumns._ID} = ?",
                    arrayOf(mediaId.toString()),
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else {
                        null
                    }
                }
            }.getOrNull()
            if (!found.isNullOrBlank()) {
                return found
            }
        }
        return null
    }

    fun listAvailableStorageRoots(context: Context): List<StorageRootOption> {
        val options = mutableListOf<StorageRootOption>()
        val seenPaths = mutableSetOf<String>()

        @Suppress("DEPRECATION")
        val primaryDir = Environment.getExternalStorageDirectory()
        val primaryCanonical = WhitelistMatcher.toCanonicalPath(primaryDir)
        if (primaryCanonical.isNotEmpty() && seenPaths.add(primaryCanonical)) {
            options += StorageRootOption(
                id = "primary",
                isPrimary = true,
                rootDirectory = primaryDir,
                canonicalPath = primaryCanonical,
                label = "Penyimpanan Internal",
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            val volumes = storageManager?.storageVolumes.orEmpty()
            for (volume in volumes) {
                if (volume.isPrimary) continue
                val dir = volume.directory ?: continue
                if (!dir.exists() || !dir.isDirectory) continue
                val canonical = WhitelistMatcher.toCanonicalPath(dir)
                if (canonical.isNotEmpty() && seenPaths.add(canonical)) {
                    val label = volume.getDescription(context)?.takeIf { it.isNotBlank() }
                        ?: dir.name.ifBlank { "Kartu SD / Eksternal" }
                    options += StorageRootOption(
                        id = volume.uuid ?: canonical,
                        isPrimary = false,
                        rootDirectory = dir,
                        canonicalPath = canonical,
                        label = label,
                    )
                }
            }
        }

        // Fallback deteksi root eksternal melalui app-specific external dirs (API 26–29 & custom ROM)
        val externalAppDirs = context.getExternalFilesDirs(null)
        for (appDir in externalAppDirs) {
            val path = appDir?.absolutePath ?: continue
            val androidMarkerIndex = path.indexOf("${File.separator}Android${File.separator}")
            if (androidMarkerIndex > 0) {
                val rootCandidate = File(path.substring(0, androidMarkerIndex))
                if (rootCandidate.exists() && rootCandidate.isDirectory) {
                    val canonical = WhitelistMatcher.toCanonicalPath(rootCandidate)
                    if (canonical.isNotEmpty() && seenPaths.add(canonical)) {
                        options += StorageRootOption(
                            id = rootCandidate.name.ifBlank { canonical },
                            isPrimary = false,
                            rootDirectory = rootCandidate,
                            canonicalPath = canonical,
                            label = "Eksternal (${rootCandidate.name})",
                        )
                    }
                }
            }
        }

        return options
    }

    private fun extractTreeDocumentId(context: Context, uri: Uri): String? {
        val fromDocumentsContract = runCatching {
            when {
                DocumentsContract.isTreeUri(uri) -> DocumentsContract.getTreeDocumentId(uri)
                DocumentsContract.isDocumentUri(context, uri) -> DocumentsContract.getDocumentId(uri)
                else -> null
            }
        }.getOrNull()
        if (!fromDocumentsContract.isNullOrBlank()) {
            return fromDocumentsContract
        }

        val segments = uri.pathSegments
        val treeIndex = segments.indexOf("tree")
        if (treeIndex >= 0 && treeIndex + 1 < segments.size) {
            return Uri.decode(segments[treeIndex + 1])
        }
        val docIndex = segments.indexOf("document")
        if (docIndex >= 0 && docIndex + 1 < segments.size) {
            return Uri.decode(segments[docIndex + 1])
        }
        return null
    }

    private fun findSecondaryVolumeRoot(context: Context, volumeId: String): File? {
        if (volumeId.isBlank() ||
            PathSecurityGuards.containsNullByte(volumeId) ||
            PathSecurityGuards.hasTraversalSegment(volumeId)
        ) {
            return null
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            val matchedVolume = storageManager?.storageVolumes?.firstOrNull { volume ->
                volume.uuid?.equals(volumeId, ignoreCase = true) == true
            }
            val volumeDir = matchedVolume?.directory
            if (volumeDir != null) {
                return volumeDir
            }
        }

        val externalAppDirs = context.getExternalFilesDirs(null)
        for (appDir in externalAppDirs) {
            val path = appDir?.absolutePath ?: continue
            val androidMarkerIndex = path.indexOf("${File.separator}Android${File.separator}")
            if (androidMarkerIndex > 0) {
                val rootCandidate = File(path.substring(0, androidMarkerIndex))
                if (rootCandidate.name.equals(volumeId, ignoreCase = true)) {
                    return rootCandidate
                }
            }
        }

        val directStorageCandidate = File("/storage", volumeId)
        val storageBaseCanonical = "/storage"
        val candidateCanonical = WhitelistMatcher.toCanonicalPath(directStorageCandidate)
        if (PathSecurityGuards.isWithinRoot(candidateCanonical, storageBaseCanonical) &&
            directStorageCandidate.exists() &&
            directStorageCandidate.isDirectory
        ) {
            return directStorageCandidate
        }

        return null
    }
}
