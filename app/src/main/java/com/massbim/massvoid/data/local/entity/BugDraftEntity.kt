package com.massbim.massvoid.data.local.entity

import androidx.room3.Entity
import androidx.room3.PrimaryKey

@Entity(tableName = "bug_drafts")
data class BugDraftEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val category: String,
    val title: String,
    val description: String,
    val attachmentUrisJson: String,
    val deviceTechJson: String,
    val isCrashReport: Boolean,
    val createdAtEpochMs: Long,
    val lastAttemptMs: Long?,
    val attemptCount: Int,
)
