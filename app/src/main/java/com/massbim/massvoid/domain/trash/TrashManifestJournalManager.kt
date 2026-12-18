package com.massbim.massvoid.domain.trash

import com.massbim.massvoid.core.util.FileSafeguards
import com.massbim.massvoid.data.local.entity.VoidTrashEntity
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

    private val json: Json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    fun resolveVolumeRootForPath(
        rawPath: String,
        availableVolumeRoots: List<File>,
    ): File? {
        val normalizedTarget = WhitelistMatcher.normalizePath(rawPath)
        val normalizedRoots = availableVolumeRoots
            .distinctBy { WhitelistMatcher.toCanonicalPath(it) }
            .sortedByDescending { WhitelistMatcher.toCanonicalPath(it).length }

        for (root in normalizedRoots) {
            val rootCanonical = WhitelistMatcher.toCanonicalPath(root)
            if (normalizedTarget == rootCanonical ||
                normalizedTarget.startsWith("$rootCanonical${File.separator}")
            ) {
                return root
            }
        }
        return normalizedRoots.firstOrNull()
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
        val manifestFile = File(trashDir, MANIFEST_FILE_NAME)
        if (!manifestFile.isFile || !manifestFile.canRead()) {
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
        return parsed
    }

    fun discoverRecoverableEntries(volumeRoots: List<File>): List<TrashManifestEntry> {
        val discovered = mutableListOf<TrashManifestEntry>()
        val seenUuids = mutableSetOf<String>()
        for (root in volumeRoots) {
            val trashDir = getTrashDirectoryForVolume(root)
            val manifest = readManifest(trashDir) ?: continue
            for (entry in manifest.items) {
                if (entry.state != TrashItemState.TRASHED) continue
                if (!seenUuids.add(entry.uuidName)) continue
                val stillExists = when (entry.tierType) {
                    TrashTierType.PRIVATE_TRASH -> File(entry.trashPath).exists()
                    TrashTierType.MEDIASTORE -> entry.trashPath.isNotBlank()
                    else -> false
                }
                if (stillExists) {
                    discovered += entry
                }
            }
        }
        return discovered.sortedByDescending { it.trashedAtEpochMs }
    }
}
