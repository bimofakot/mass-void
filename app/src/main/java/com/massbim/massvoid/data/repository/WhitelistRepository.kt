package com.massbim.massvoid.data.repository

import com.massbim.massvoid.data.local.dao.WhitelistDao
import com.massbim.massvoid.data.local.entity.WhitelistEntity
import com.massbim.massvoid.domain.WhitelistBackupEntry
import com.massbim.massvoid.domain.WhitelistMatcher
import kotlinx.coroutines.flow.Flow

sealed interface AddWhitelistOutcome {
    data class Added(val entry: WhitelistEntity) : AddWhitelistOutcome
    data class Duplicate(val existing: WhitelistEntity) : AddWhitelistOutcome
    data object InvalidPath : AddWhitelistOutcome
}

class WhitelistRepository(
    private val whitelistDao: WhitelistDao,
) {
    fun observeWhitelist(): Flow<List<WhitelistEntity>> = whitelistDao.observeAll()

    suspend fun getAllSnapshot(): List<WhitelistEntity> = whitelistDao.getAllOnce()

    suspend fun addFolder(
        rawPath: String,
        displayName: String,
        treeUriString: String? = null,
        isUserProtected: Boolean = true,
        addedAtEpochMs: Long = System.currentTimeMillis(),
    ): AddWhitelistOutcome {
        val normalizedPath = WhitelistMatcher.normalizePath(rawPath)
        if (normalizedPath.isEmpty()) {
            return AddWhitelistOutcome.InvalidPath
        }

        val existing = whitelistDao.getByPath(normalizedPath)
        if (existing != null) {
            val shouldUpdateUri = existing.treeUriString.isNullOrBlank() && !treeUriString.isNullOrBlank()
            if (shouldUpdateUri) {
                val updated = existing.copy(treeUriString = treeUriString)
                val rows = whitelistDao.update(updated)
                if (rows > 0) {
                    return AddWhitelistOutcome.Duplicate(updated)
                }
            }
            return AddWhitelistOutcome.Duplicate(existing)
        }

        val safeName = displayName.trim().ifEmpty {
            WhitelistMatcher.extractFolderDisplayName(normalizedPath)
        }
        val entity = WhitelistEntity(
            canonicalPath = normalizedPath,
            displayName = safeName,
            treeUriString = treeUriString,
            addedAtEpochMs = addedAtEpochMs,
            isUserProtected = isUserProtected,
        )
        val insertedId = whitelistDao.upsert(entity)
        return AddWhitelistOutcome.Added(entity.copy(id = insertedId))
    }

    suspend fun upsertFromBackup(
        entries: List<WhitelistBackupEntry>,
        fallbackTimestampMs: Long = System.currentTimeMillis(),
    ): Int {
        var appliedCount = 0
        for (entry in entries) {
            val normalizedPath = WhitelistMatcher.normalizePath(entry.canonicalPath)
            if (normalizedPath.isEmpty()) continue

            val safeName = entry.displayName.trim().ifEmpty {
                WhitelistMatcher.extractFolderDisplayName(normalizedPath)
            }

            val existing = whitelistDao.getByPath(normalizedPath)
            if (existing == null) {
                val insertedId = whitelistDao.upsert(
                    WhitelistEntity(
                        canonicalPath = normalizedPath,
                        displayName = safeName,
                        treeUriString = entry.treeUriString,
                        addedAtEpochMs = if (entry.addedAtEpochMs > 0L) entry.addedAtEpochMs else fallbackTimestampMs,
                        isUserProtected = entry.isUserProtected,
                    ),
                )
                if (insertedId > 0L) {
                    appliedCount++
                }
            } else {
                val updatedEntry = existing.copy(
                    displayName = safeName,
                    treeUriString = entry.treeUriString ?: existing.treeUriString,
                    isUserProtected = entry.isUserProtected,
                )
                val updatedRows = whitelistDao.update(updatedEntry)
                if (updatedRows > 0) {
                    appliedCount++
                }
            }
        }
        return appliedCount
    }

    suspend fun removeFolder(id: Long): Boolean {
        val deletedRows = whitelistDao.deleteById(id)
        return deletedRows > 0
    }

    suspend fun removeByPath(rawPath: String): Boolean {
        val normalizedPath = WhitelistMatcher.normalizePath(rawPath)
        if (normalizedPath.isEmpty()) return false
        val deletedRows = whitelistDao.deleteByPath(normalizedPath)
        return deletedRows > 0
    }
}
