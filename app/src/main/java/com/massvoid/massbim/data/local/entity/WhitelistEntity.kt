package com.massvoid.massbim.data.local.entity

import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey

@Entity(
    tableName = "whitelist",
    indices = [
        Index(value = ["canonicalPath"], unique = true),
    ],
)
data class WhitelistEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val canonicalPath: String,
    val displayName: String,
    val treeUriString: String?,
    val addedAtEpochMs: Long,
    val isUserProtected: Boolean,
)
