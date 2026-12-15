package com.massvoid.massbim.data.local.entity

import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey

@Entity(
    tableName = "cleanup_history",
    indices = [
        Index(value = ["sessionTimestampMs"]),
    ],
)
data class CleanupHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val sessionTimestampMs: Long,
    val category: String,
    val itemsDeletedCount: Int,
    val reclaimedBytes: Long,
    val trashMode: String,
    val durationMs: Long,
)
