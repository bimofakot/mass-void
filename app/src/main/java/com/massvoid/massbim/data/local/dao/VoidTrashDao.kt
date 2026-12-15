package com.massvoid.massbim.data.local.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import com.massvoid.massbim.data.local.entity.VoidTrashEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface VoidTrashDao {
    @Query("SELECT * FROM void_trash ORDER BY trashedAtEpochMs DESC")
    fun observeAll(): Flow<List<VoidTrashEntity>>

    @Query("SELECT * FROM void_trash WHERE uuidName = :uuidName LIMIT 1")
    suspend fun getByUuid(uuidName: String): VoidTrashEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: VoidTrashEntity): Long

    @Query("UPDATE void_trash SET state = :newState WHERE id = :id")
    suspend fun updateState(id: Long, newState: String): Int

    @Query("DELETE FROM void_trash WHERE id = :id")
    suspend fun deleteById(id: Long): Int
}
