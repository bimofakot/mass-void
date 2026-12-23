package com.massbim.massvoid.domain.trash

import android.content.IntentSender
import android.net.Uri
import com.massbim.massvoid.data.local.entity.VoidTrashEntity
import com.massbim.massvoid.domain.scanner.ScanFindingItem
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

object TrashTierType {
    const val MEDIASTORE: String = "MEDIASTORE"
    const val PRIVATE_TRASH: String = "PRIVATE_TRASH"
    const val PERMANENT: String = "PERMANENT"
}

object TrashItemState {
    const val PENDING_TRASH: String = "PENDING_TRASH"
    const val TRASHED: String = "TRASHED"
    const val PURGE_REQUIRES_CONSENT: String = "PURGE_REQUIRES_CONSENT"
}

enum class CleanupMode(val historyModeKey: String) {
    MOVE_TO_TRASH("VOID_TRASH"),
    PERMANENT_DELETE("PERMANENT"),
}

object TrashRetentionPolicy {
    const val DAY_MILLIS: Long = 86_400_000L
    const val DEFAULT_RETENTION_DAYS: Int = 14
    val ALLOWED_RETENTION_DAYS: List<Int> = listOf(7, 14, 30)

    fun sanitizeRetentionDays(days: Int): Int {
        return if (days in ALLOWED_RETENTION_DAYS) days else DEFAULT_RETENTION_DAYS
    }

    fun computeExpiresAtEpochMs(trashedAtEpochMs: Long, retentionDays: Int): Long {
        val safeDays = sanitizeRetentionDays(retentionDays)
        return trashedAtEpochMs + safeDays.toLong() * DAY_MILLIS
    }

    fun remainingDays(expiresAtEpochMs: Long, nowEpochMs: Long): Int {
        val diffMs = expiresAtEpochMs - nowEpochMs
        if (diffMs <= 0L) return 0
        return ((diffMs + DAY_MILLIS - 1L) / DAY_MILLIS).toInt().coerceAtLeast(1)
    }
}

object MediaStoreUriBatcher {
    const val MAX_BATCH_SIZE: Int = 100

    fun chunkUris(uris: List<Uri>, batchSize: Int = MAX_BATCH_SIZE): List<List<Uri>> {
        if (uris.isEmpty()) return emptyList()
        val safeBatchSize = batchSize.coerceIn(1, MAX_BATCH_SIZE)
        return uris.chunked(safeBatchSize)
    }
}

@Serializable
data class TrashManifestJournal(
    @SerialName("schema_version")
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    @SerialName("generated_at_epoch_ms")
    val generatedAtEpochMs: Long,
    val items: List<TrashManifestEntry> = emptyList(),
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION: Int = 1
    }
}

@Serializable
data class TrashManifestEntry(
    @SerialName("uuid_name")
    val uuidName: String,
    @SerialName("original_path")
    val originalPath: String,
    @SerialName("trash_path")
    val trashPath: String,
    @SerialName("file_size")
    val fileSize: Long,
    @SerialName("disk_blocks_bytes")
    val diskBlocksBytes: Long,
    @SerialName("mime_type")
    val mimeType: String,
    @SerialName("tier_type")
    val tierType: String,
    val state: String,
    @SerialName("trashed_at_epoch_ms")
    val trashedAtEpochMs: Long,
    @SerialName("expires_at_epoch_ms")
    val expiresAtEpochMs: Long,
) {
    fun toEntity(): VoidTrashEntity {
        return VoidTrashEntity(
            uuidName = uuidName,
            originalPath = originalPath,
            trashPath = trashPath,
            fileSize = fileSize,
            diskBlocksBytes = diskBlocksBytes,
            mimeType = mimeType,
            tierType = tierType,
            state = state,
            trashedAtEpochMs = trashedAtEpochMs,
            expiresAtEpochMs = expiresAtEpochMs,
        )
    }

    companion object {
        fun fromEntity(entity: VoidTrashEntity): TrashManifestEntry {
            return TrashManifestEntry(
                uuidName = entity.uuidName,
                originalPath = entity.originalPath,
                trashPath = entity.trashPath,
                fileSize = entity.fileSize,
                diskBlocksBytes = entity.diskBlocksBytes,
                mimeType = entity.mimeType,
                tierType = entity.tierType,
                state = entity.state,
                trashedAtEpochMs = entity.trashedAtEpochMs,
                expiresAtEpochMs = entity.expiresAtEpochMs,
            )
        }
    }
}

data class CleanupValidationSummary(
    val validItems: List<ScanFindingItem>,
    val skippedStaleItems: List<ScanFindingItem>,
    val totalDiskBytes: Long,
    val totalLogicalBytes: Long,
)

enum class MediaStoreConsentAction {
    MOVE_TO_TRASH,
    RESTORE_FROM_TRASH,
    PERMANENT_DELETE,
}

data class PendingMediaStoreBatchConsent(
    val intentSender: IntentSender,
    val action: MediaStoreConsentAction,
    val currentBatchUris: List<Uri>,
    val remainingBatches: List<List<Uri>>,
    val findingsByUri: Map<Uri, ScanFindingItem>,
    val entitiesByUri: Map<Uri, VoidTrashEntity>,
    val retentionDays: Int,
    val categoryLabel: String,
    val startedAtEpochMs: Long,
    val accumulatedSucceededCount: Int,
    val accumulatedFailedCount: Int,
    val accumulatedSkippedStaleCount: Int,
    val accumulatedReclaimedBytes: Long,
)

data class CleanupExecutionOutcome(
    val succeededCount: Int,
    val failedCount: Int,
    val skippedStaleCount: Int,
    val reclaimedBytes: Long,
    val mode: CleanupMode,
    val durationMs: Long,
    val errorMessage: String? = null,
    val pendingMediaStoreConsent: PendingMediaStoreBatchConsent? = null,
)

data class TrashActionOutcome(
    val succeededCount: Int,
    val failedCount: Int,
    val affectedBytes: Long,
    val errorMessage: String? = null,
    val pendingMediaStoreConsent: PendingMediaStoreBatchConsent? = null,
)

data class DisasterRecoveryCandidate(
    val entries: List<TrashManifestEntry>,
    val totalDiskBytes: Long,
)
