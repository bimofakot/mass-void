package com.massbim.massvoid.data.local.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import com.massbim.massvoid.data.local.entity.FileHashCacheEntity

@Dao
interface FileHashCacheDao {
    @Query("SELECT * FROM file_hash_cache WHERE canonicalPath = :canonicalPath LIMIT 1")
    suspend fun getByPath(canonicalPath: String): FileHashCacheEntity?

    @Query("SELECT * FROM file_hash_cache WHERE fileSize = :fileSize AND sparseHash48k = :sparseHash48k")
    suspend fun findBySizeAndSparseHash(fileSize: Long, sparseHash48k: String): List<FileHashCacheEntity>

    @Query("SELECT * FROM file_hash_cache WHERE fullSha256 = :sha256")
    suspend fun findBySha256(sha256: String): List<FileHashCacheEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: FileHashCacheEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<FileHashCacheEntity>)

    @Query("SELECT canonicalPath FROM file_hash_cache")
    suspend fun getAllCanonicalPaths(): List<String>

    @Query("DELETE FROM file_hash_cache WHERE canonicalPath = :canonicalPath")
    suspend fun deleteByPath(canonicalPath: String): Int

    @Query("DELETE FROM file_hash_cache WHERE canonicalPath IN (:paths)")
    suspend fun deleteByPaths(paths: List<String>): Int
}
