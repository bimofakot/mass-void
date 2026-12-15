package com.massvoid.massbim.data.local.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import com.massvoid.massbim.data.local.entity.BugDraftEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BugDraftDao {
    @Query("SELECT * FROM bug_drafts ORDER BY createdAtEpochMs DESC")
    fun observeAll(): Flow<List<BugDraftEntity>>

    @Query("SELECT * FROM bug_drafts WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): BugDraftEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(draft: BugDraftEntity): Long

    @Query("DELETE FROM bug_drafts WHERE id = :id")
    suspend fun deleteById(id: Long): Int
}
