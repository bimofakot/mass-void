package com.massvoid.massbim.domain

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import java.io.File
import java.util.Locale

data class ResolvedSafFolder(
    val canonicalPath: String,
    val displayName: String,
    val treeUriString: String?,
)

data class StorageRootOption(
    val id: String,
    val isPrimary: Boolean,
    val rootDirectory: File,
    val canonicalPath: String,
    val label: String,
)

object SafUriResolver {

    private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"

    fun resolveTreeUri(context: Context, uri: Uri): ResolvedSafFolder? {
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme == "file") {
            val path = uri.path ?: return null
            val target = File(path)
            val canonical = WhitelistMatcher.toCanonicalPath(target)
            if (canonical.isEmpty()) return null
            val displayName = WhitelistMatcher.extractFolderDisplayName(canonical)
            return ResolvedSafFolder(
                canonicalPath = canonical,
                displayName = displayName,
                treeUriString = null,
            )
        }

        if (scheme != "content") return null
        val authority = uri.authority?.lowercase(Locale.ROOT) ?: return null
        if (authority != EXTERNAL_STORAGE_AUTHORITY) return null

        val documentId = extractTreeDocumentId(uri) ?: return null
        @Suppress("DEPRECATION")
        val primaryRoot = Environment.getExternalStorageDirectory()

        return resolveTreeDocumentId(
            documentId = documentId,
            primaryRoot = primaryRoot,
            secondaryVolumeResolver = { volumeId ->
                findSecondaryVolumeRoot(context, volumeId)
            },
            treeUriString = uri.toString(),
        )
    }

    fun resolveTreeDocumentId(
        documentId: String,
        primaryRoot: File,
        secondaryVolumeResolver: (String) -> File?,
        treeUriString: String? = null,
    ): ResolvedSafFolder? {
        val trimmedId = documentId.trim()
        if (trimmedId.isEmpty()) return null

        if (trimmedId.startsWith("raw:", ignoreCase = true)) {
            val rawPath = trimmedId.substring(4)
            if (rawPath.isBlank()) return null
            val canonical = WhitelistMatcher.toCanonicalPath(File(rawPath))
            if (canonical.isEmpty()) return null
            return ResolvedSafFolder(
                canonicalPath = canonical,
                displayName = WhitelistMatcher.extractFolderDisplayName(canonical),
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

        val volumeRoot: File = when {
            volumeId.equals("primary", ignoreCase = true) -> primaryRoot
            volumeId.equals("home", ignoreCase = true) -> {
                File(primaryRoot, Environment.DIRECTORY_DOCUMENTS)
            }
            else -> secondaryVolumeResolver(volumeId) ?: return null
        }

        val resolvedFile = if (relativePath.isEmpty()) {
            volumeRoot
        } else {
            File(volumeRoot, relativePath.replace('\\', File.separatorChar))
        }

        val canonical = WhitelistMatcher.toCanonicalPath(resolvedFile)
        if (canonical.isEmpty()) return null

        val displayName = if (relativePath.isEmpty() && volumeId.equals("primary", ignoreCase = true)) {
            "Penyimpanan Internal"
        } else {
            WhitelistMatcher.extractFolderDisplayName(canonical)
        }

        return ResolvedSafFolder(
            canonicalPath = canonical,
            displayName = displayName,
            treeUriString = treeUriString,
        )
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

    private fun extractTreeDocumentId(uri: Uri): String? {
        val fromDocumentsContract = runCatching {
            if (DocumentsContract.isTreeUri(uri)) {
                DocumentsContract.getTreeDocumentId(uri)
            } else {
                null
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
        return null
    }

    private fun findSecondaryVolumeRoot(context: Context, volumeId: String): File? {
        if (volumeId.isBlank()) return null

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
        if (directStorageCandidate.exists() && directStorageCandidate.isDirectory) {
            return directStorageCandidate
        }

        return null
    }
}
