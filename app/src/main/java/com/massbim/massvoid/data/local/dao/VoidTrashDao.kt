package com.massbim.massvoid.data.local.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import com.massbim.massvoid.data.local.entity.VoidTrashEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface VoidTrashDao {
    @Query("SELECT * FROM void_trash ORDER BY trashedAtEpochMs DESC")
    fun observeAll(): Flow<List<VoidTrashEntity>>

    @Query(
        "SELECT * FROM void_trash WHERE state IN ('TRASHED', 'PURGE_REQUIRES_CONSENT') " +
            "ORDER BY trashedAtEpochMs DESC",
    )
    fun observeTrashed(): Flow<List<VoidTrashEntity>>

    @Query("SELECT * FROM void_trash ORDER BY trashedAtEpochMs DESC")
    suspend fun getAllSnapshot(): List<VoidTrashEntity>

    @Query("SELECT * FROM void_trash WHERE state = 'TRASHED' ORDER BY trashedAtEpochMs DESC")
    suspend fun getTrashedSnapshot(): List<VoidTrashEntity>

    @Query("SELECT * FROM void_trash WHERE state = 'PENDING_TRASH'")
    suspend fun getPendingSnapshot(): List<VoidTrashEntity>

    @Query("SELECT * FROM void_trash WHERE state = 'TRASHED' AND expiresAtEpochMs <= :nowEpochMs ORDER BY expiresAtEpochMs ASC")
    suspend fun getExpiredTrashed(nowEpochMs: Long): List<VoidTrashEntity>

    @Query("SELECT * FROM void_trash WHERE uuidName = :uuidName LIMIT 1")
    suspend fun getByUuid(uuidName: String): VoidTrashEntity?

    @Query("SELECT * FROM void_trash WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): VoidTrashEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: VoidTrashEntity): Long

    @Query("UPDATE void_trash SET state = :newState WHERE id = :id")
    suspend fun updateState(id: Long, newState: String): Int

    @Query("DELETE FROM void_trash WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("DELETE FROM void_trash")
    suspend fun deleteAll(): Int
}
