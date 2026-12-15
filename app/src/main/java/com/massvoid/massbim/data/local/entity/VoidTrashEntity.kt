package com.massvoid.massbim.data.local.entity

import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey

@Entity(
    tableName = "void_trash",
    indices = [
        Index(value = ["uuidName"], unique = true),
        Index(value = ["state", "expiresAtEpochMs"]),
    ],
)
data class VoidTrashEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val uuidName: String,
    val originalPath: String,
    val trashPath: String,
    val fileSize: Long,
    val diskBlocksBytes: Long,
    val mimeType: String,
    val tierType: String,
    val state: String,
    val trashedAtEpochMs: Long,
    val expiresAtEpochMs: Long,
)
