package com.massvoid.massbim.data.local.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import com.massvoid.massbim.data.local.entity.CleanupHistoryEntity
import kotlinx.coroutines.flow.Flow

data class CleanupSummaryTuple(
    val sessionCount: Int,
    val totalReclaimedBytes: Long,
    val totalItemsDeleted: Int,
)

@Dao
interface CleanupHistoryDao {
    @Query("SELECT * FROM cleanup_history ORDER BY sessionTimestampMs DESC")
    fun observeAll(): Flow<List<CleanupHistoryEntity>>

    @Query(
        """
        SELECT 
            COUNT(*) AS sessionCount,
            COALESCE(SUM(reclaimedBytes), 0) AS totalReclaimedBytes,
            COALESCE(SUM(itemsDeletedCount), 0) AS totalItemsDeleted
        FROM cleanup_history
        """,
    )
    fun observeSummary(): Flow<CleanupSummaryTuple>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: CleanupHistoryEntity): Long

    @Query("DELETE FROM cleanup_history WHERE id = :id")
    suspend fun deleteById(id: Long): Int
}
