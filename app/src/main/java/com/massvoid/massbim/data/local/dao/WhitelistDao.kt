package com.massvoid.massbim.data.local.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Update
import com.massvoid.massbim.data.local.entity.WhitelistEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WhitelistDao {
    @Query("SELECT * FROM whitelist ORDER BY addedAtEpochMs DESC")
    fun observeAll(): Flow<List<WhitelistEntity>>

    @Query("SELECT * FROM whitelist ORDER BY addedAtEpochMs DESC")
    suspend fun getAllOnce(): List<WhitelistEntity>

    @Query("SELECT * FROM whitelist WHERE canonicalPath = :canonicalPath LIMIT 1")
    suspend fun getByPath(canonicalPath: String): WhitelistEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: WhitelistEntity): Long

    @Update
    suspend fun update(entry: WhitelistEntity): Int

    @Query("DELETE FROM whitelist WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("DELETE FROM whitelist WHERE canonicalPath = :canonicalPath")
    suspend fun deleteByPath(canonicalPath: String): Int
}
