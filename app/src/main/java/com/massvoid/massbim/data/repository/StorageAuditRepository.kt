package com.massvoid.massbim.data.repository

import android.content.Context
import com.massvoid.massbim.core.util.StorageOverviewSnapshot
import com.massvoid.massbim.core.util.StorageStatsProvider
import com.massvoid.massbim.data.local.dao.CleanupHistoryDao
import com.massvoid.massbim.data.local.dao.CleanupSummaryTuple
import kotlinx.coroutines.flow.Flow

class StorageAuditRepository(
    private val context: Context,
    private val cleanupHistoryDao: CleanupHistoryDao,
) {
    fun observeCleanupSummary(): Flow<CleanupSummaryTuple> = cleanupHistoryDao.observeSummary()

    suspend fun fetchStorageOverview(): StorageOverviewSnapshot {
        return StorageStatsProvider.loadOverview(context)
    }

    fun hasFullStoragePermission(): Boolean {
        return StorageStatsProvider.hasFullStoragePermission(context)
    }
}
