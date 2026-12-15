package com.massvoid.massbim.data.local.entity

import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey

@Entity(
    tableName = "file_hash_cache",
    indices = [
        Index(value = ["fileSize", "sparseHash48k"]),
        Index(value = ["fullSha256"]),
    ],
)
data class FileHashCacheEntity(
    @PrimaryKey
    val canonicalPath: String,
    val fileSize: Long,
    val lastModifiedMs: Long,
    val sparseHash48k: String,
    val fullSha256: String?,
    val dHash64: Long?,
    val isMotionOrHdr: Boolean,
    val updatedAtEpochMs: Long,
)
