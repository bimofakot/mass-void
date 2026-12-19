package com.massbim.massvoid.widget

import android.content.Context
import com.massbim.massvoid.core.util.LocaleFormatters
import com.massbim.massvoid.core.util.StorageStatsProvider
import com.massbim.massvoid.core.util.suspendRunCatching
import com.massbim.massvoid.data.local.MassVoidDatabase
import com.massbim.massvoid.data.local.dao.CleanupSummaryTuple
import com.massbim.massvoid.data.preferences.MassVoidPreferencesRepository
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt

data class MassVoidWidgetSnapshot(
    val freeBytes: Long,
    val usedBytes: Long,
    val totalBytes: Long,
    val usedFraction: Float,
    val usedPercent: Int,
    val freeDisplay: String,
    val usedDisplay: String,
    val totalDisplay: String,
    val reclaimedTotalDisplay: String,
    val reclaimedSessionCount: Int,
    val hasStoragePermission: Boolean,
    val lastAuditEpochMs: Long,
    val measuredAtEpochMs: Long,
)

object WidgetSnapshotLoader {

    suspend fun loadSnapshot(context: Context): MassVoidWidgetSnapshot {
        val overview = StorageStatsProvider.loadOverview(context)
        val cleanupSummary = suspendRunCatching {
            MassVoidDatabase.getInstance(context)
                .cleanupHistoryDao()
                .observeSummary()
                .first()
        }.getOrDefault(
            CleanupSummaryTuple(
                sessionCount = 0,
                totalReclaimedBytes = 0L,
                totalItemsDeleted = 0,
            ),
        )
        val lastAuditEpochMs = suspendRunCatching {
            MassVoidPreferencesRepository(context).readLastAuditEpochMs()
        }.getOrDefault(0L)

        return buildSnapshot(
            context = context,
            freeBytes = overview.freeBytes,
            usedBytes = overview.usedBytes,
            totalBytes = overview.totalBytes,
            hasStoragePermission = overview.hasStoragePermission,
            cleanupSummary = cleanupSummary,
            lastAuditEpochMs = lastAuditEpochMs,
            measuredAtEpochMs = overview.measuredAtEpochMs,
        )
    }

    fun buildSnapshot(
        context: Context,
        freeBytes: Long,
        usedBytes: Long,
        totalBytes: Long,
        hasStoragePermission: Boolean,
        cleanupSummary: CleanupSummaryTuple,
        lastAuditEpochMs: Long,
        measuredAtEpochMs: Long,
    ): MassVoidWidgetSnapshot {
        val safeTotal = totalBytes.coerceAtLeast(0L)
        val safeFree = freeBytes.coerceIn(0L, safeTotal)
        val safeUsed = usedBytes.coerceIn(0L, safeTotal)
        val fraction = if (safeTotal > 0L) {
            (safeUsed.toFloat() / safeTotal.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        val percent = (fraction * 100f).roundToInt().coerceIn(0, 100)

        return MassVoidWidgetSnapshot(
            freeBytes = safeFree,
            usedBytes = safeUsed,
            totalBytes = safeTotal,
            usedFraction = fraction,
            usedPercent = percent,
            freeDisplay = LocaleFormatters.formatFileSizeDisplay(context, safeFree),
            usedDisplay = LocaleFormatters.formatFileSizeDisplay(context, safeUsed),
            totalDisplay = LocaleFormatters.formatFileSizeDisplay(context, safeTotal),
            reclaimedTotalDisplay = LocaleFormatters.formatFileSizeDisplay(
                context,
                cleanupSummary.totalReclaimedBytes.coerceAtLeast(0L),
            ),
            reclaimedSessionCount = cleanupSummary.sessionCount.coerceAtLeast(0),
            hasStoragePermission = hasStoragePermission,
            lastAuditEpochMs = lastAuditEpochMs.coerceAtLeast(0L),
            measuredAtEpochMs = measuredAtEpochMs,
        )
    }
}
