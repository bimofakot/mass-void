package com.massbim.massvoid.domain.trash

import android.net.Uri
import com.massbim.massvoid.core.util.FileSafeguards
import com.massbim.massvoid.data.local.entity.VoidTrashEntity
import com.massbim.massvoid.domain.PathSecurityGuards
import com.massbim.massvoid.domain.WhitelistMatcher
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Pengelola jurnal atomik .massvoid_trash/.trash_manifest.json serta pembuatan .nomedia.
 * Seluruh path, key, dan serialisasi JSON menggunakan Locale.ROOT.
 */
object TrashManifestJournalManager {

    const val TRASH_DIR_NAME: String = ".massvoid_trash"
    const val NOMEDIA_FILE_NAME: String = ".nomedia"
    const val MANIFEST_FILE_NAME: String = ".trash_manifest.json"
    const val MANIFEST_TEMP_FILE_NAME: String = ".trash_manifest.json.tmp"

    private val PROTECTED_TRASH_INTERNAL_NAMES = setOf(
        NOMEDIA_FILE_NAME,
        MANIFEST_FILE_NAME,
        MANIFEST_TEMP_FILE_NAME,
    )

    private val json: Json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    fun resolveVolumeRootForPath(
        rawPath: String,
        availableVolumeRoots: List<File>,
    ): File? {
        if (rawPath.isBlank() ||
            PathSecurityGuards.containsNullByte(rawPath) ||
            PathSecurityGuards.hasTraversalSegment(rawPath)
        ) {
            return null
        }
        val normalizedTarget = WhitelistMatcher.toCanonicalPath(File(rawPath))
        if (normalizedTarget.isEmpty()) return null
        val normalizedRoots = availableVolumeRoots
            .distinctBy { WhitelistMatcher.toCanonicalPath(it) }
            .sortedByDescending { WhitelistMatcher.toCanonicalPath(it).length }

        for (root in normalizedRoots) {
            val rootCanonical = WhitelistMatcher.toCanonicalPath(root)
            if (PathSecurityGuards.isWithinRoot(normalizedTarget, rootCanonical)) {
                return root
            }
        }
        return null
    }

    fun getTrashDirectoryForVolume(volumeRoot: File): File {
        return File(volumeRoot, TRASH_DIR_NAME)
    }

    fun ensureTrashDirectoryReady(volumeRoot: File): File? {
        val trashDir = getTrashDirectoryForVolume(volumeRoot)
        if (!FileSafeguards.safeMkdirs(trashDir)) {
            return null
        }
        val nomediaFile = File(trashDir, NOMEDIA_FILE_NAME)
        val nomediaReady = FileSafeguards.safeCreateNewFile(nomediaFile)
        if (!nomediaReady) {
            return null
        }
        return trashDir
    }

    fun writeManifestAtomically(
        trashDir: File,
        entities: List<VoidTrashEntity>,
        generatedAtEpochMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (!FileSafeguards.safeMkdirs(trashDir)) return false
        val _ = FileSafeguards.safeCreateNewFile(File(trashDir, NOMEDIA_FILE_NAME))

        val manifestEntries = entities
            .filter { it.state == TrashItemState.TRASHED }
            .sortedByDescending { it.trashedAtEpochMs }
            .map { entity ->
                TrashManifestEntry.fromEntity(
                    entity.copy(
                        tierType = entity.tierType.uppercase(Locale.ROOT),
                        state = entity.state.uppercase(Locale.ROOT),
                        mimeType = entity.mimeType.lowercase(Locale.ROOT),
                    ),
                )
            }

        val journal = TrashManifestJournal(
            schemaVersion = TrashManifestJournal.CURRENT_SCHEMA_VERSION,
            generatedAtEpochMs = generatedAtEpochMs,
            items = manifestEntries,
        )

        val serialized = json.encodeToString(TrashManifestJournal.serializer(), journal)
        val tempFile = File(trashDir, MANIFEST_TEMP_FILE_NAME)
        val targetFile = File(trashDir, MANIFEST_FILE_NAME)

        val writeOk = runCatching {
            FileOutputStream(tempFile, false).use { out ->
                out.write(serialized.toByteArray(StandardCharsets.UTF_8))
                out.fd.sync()
            }
            true
        }.getOrDefault(false)

        if (!writeOk) {
            val _ = FileSafeguards.safeDelete(tempFile)
            return false
        }

        if (FileSafeguards.safeRenameTo(tempFile, targetFile)) {
            return true
        }

        // Fallback aman jika filesystem tidak mengizinkan rename menimpa target yang sudah ada
        if (targetFile.exists()) {
            val _ = FileSafeguards.safeDelete(targetFile)
            if (FileSafeguards.safeRenameTo(tempFile, targetFile)) {
                return true
            }
        }

        val _ = FileSafeguards.safeDelete(tempFile)
        return false
    }

    fun readManifest(trashDir: File): TrashManifestJournal? {
        if (FileSafeguards.isSymbolicLink(trashDir)) return null
        val manifestFile = File(trashDir, MANIFEST_FILE_NAME)
        if (FileSafeguards.isSymbolicLink(manifestFile) || !manifestFile.isFile || !manifestFile.canRead()) {
            return null
        }
        val raw = runCatching {
            manifestFile.readText(StandardCharsets.UTF_8)
        }.getOrNull() ?: return null

        if (raw.isBlank()) return null

        val parsed = try {
            json.decodeFromString(TrashManifestJournal.serializer(), raw)
        } catch (_: SerializationException) {
            return null
        } catch (_: IllegalArgumentException) {
            return null
        }

        if (parsed.schemaVersion !in 1..TrashManifestJournal.CURRENT_SCHEMA_VERSION) {
            return null
        }
        val safeItems = parsed.items.filter { entry ->
            isValidManifestEntry(entry, trashDir)
        }
        return parsed.copy(items = safeItems)
    }

    fun discoverRecoverableEntries(
        volumeRoots: List<File>,
        nowEpochMs: Long? = null,
    ): List<TrashManifestEntry> {
        val discovered = mutableListOf<TrashManifestEntry>()
        val seenUuids = mutableSetOf<String>()
        for (root in volumeRoots) {
            val trashDir = getTrashDirectoryForVolume(root)
            val manifest = readManifest(trashDir) ?: continue
            for (entry in manifest.items) {
                if (entry.state != TrashItemState.TRASHED) continue
                if (!isValidManifestEntry(entry, trashDir)) continue
                if (nowEpochMs != null && entry.expiresAtEpochMs <= nowEpochMs) continue
                if (!seenUuids.add(entry.uuidName)) continue
                val stillExists = when (entry.tierType) {
                    TrashTierType.PRIVATE_TRASH -> {
                        val trashFile = File(entry.trashPath)
                        !FileSafeguards.isSymbolicLink(trashFile) && trashFile.exists()
                    }
                    TrashTierType.MEDIASTORE -> isValidMediaStoreContentUri(entry.trashPath)
                    else -> false
                }
                if (stillExists) {
                    discovered += entry
                }
            }
        }
        return discovered.sortedByDescending { it.trashedAtEpochMs }
    }

    fun isValidManifestEntry(
        entry: TrashManifestEntry,
        expectedTrashDir: File,
    ): Boolean {
        if (!isValidUuidName(entry.uuidName)) return false
        if (!isValidOriginalPath(entry.originalPath)) return false
        return when (entry.tierType) {
            TrashTierType.PRIVATE_TRASH -> isTrashPathInsideDir(entry.trashPath, expectedTrashDir)
            TrashTierType.MEDIASTORE -> isValidMediaStoreContentUri(entry.trashPath)
            else -> false
        }
    }

    fun isValidEntityForRoots(
        entity: VoidTrashEntity,
        volumeRoots: List<File>,
    ): Boolean {
        if (!isValidUuidName(entity.uuidName)) return false
        if (!isValidOriginalPath(entity.originalPath)) return false
        return when (entity.tierType) {
            TrashTierType.PRIVATE_TRASH -> volumeRoots.any { root ->
                isTrashPathInsideDir(entity.trashPath, getTrashDirectoryForVolume(root))
            }
            TrashTierType.MEDIASTORE -> isValidMediaStoreContentUri(entity.trashPath)
            else -> false
        }
    }

    fun isValidOriginalPath(originalPath: String): Boolean {
        val trimmed = originalPath.trim()
        if (trimmed.isEmpty()) return false
        if (PathSecurityGuards.containsNullByte(trimmed) || PathSecurityGuards.hasTraversalSegment(trimmed)) {
            return false
        }
        if (!PathSecurityGuards.isAbsolutePath(trimmed)) return false

        val normalizedRaw = WhitelistMatcher.normalizePath(trimmed)
        if (PathSecurityGuards.isPrivateAppPath(normalizedRaw)) return false

        val canonical = WhitelistMatcher.toCanonicalPath(File(trimmed))
        if (canonical.isEmpty() || PathSecurityGuards.isPrivateAppPath(canonical)) return false
        return true
    }

    fun isTrashPathInsideDir(
        trashPath: String,
        expectedTrashDir: File,
    ): Boolean {
        val trimmed = trashPath.trim()
        if (trimmed.isEmpty() ||
            PathSecurityGuards.containsNullByte(trimmed) ||
            PathSecurityGuards.hasTraversalSegment(trimmed)
        ) {
            return false
        }
        if (expectedTrashDir.name != TRASH_DIR_NAME || FileSafeguards.isSymbolicLink(expectedTrashDir)) {
            return false
        }
        val trashFile = File(trimmed)
        if (FileSafeguards.isSymbolicLink(trashFile)) return false

        val trashDirCanonical = WhitelistMatcher.toCanonicalPath(expectedTrashDir)
        val trashCanonical = WhitelistMatcher.toCanonicalPath(trashFile)
        if (trashDirCanonical.isEmpty() || trashCanonical.isEmpty()) return false
        if (!trashCanonical.startsWith("$trashDirCanonical/")) return false

        val resolvedTrashFile = File(trashCanonical)
        if (resolvedTrashFile.name in PROTECTED_TRASH_INTERNAL_NAMES) return false
        val parentCanonical = resolvedTrashFile.parentFile?.let { WhitelistMatcher.toCanonicalPath(it) }
        return parentCanonical == trashDirCanonical
    }

    fun isValidMediaStoreContentUri(rawUri: String): Boolean {
        val trimmed = rawUri.trim()
        if (trimmed.isEmpty() || PathSecurityGuards.containsNullByte(trimmed)) return false
        val parsed = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return false
        val scheme = parsed.scheme?.lowercase(Locale.ROOT)
        val authority = parsed.authority?.lowercase(Locale.ROOT)
        val path = parsed.path
        if (scheme != "content" || authority != "media" || path.isNullOrBlank()) {
            return false
        }
        return !PathSecurityGuards.hasTraversalSegment(path) &&
            !PathSecurityGuards.hasTraversalSegment(parsed.encodedPath.orEmpty())
    }

    private fun isValidUuidName(uuidName: String): Boolean {
        if (uuidName.isBlank() || PathSecurityGuards.containsNullByte(uuidName)) return false
        if ('/' in uuidName || '\\' in uuidName) return false
        return uuidName != "." && uuidName != ".."
    }
}
