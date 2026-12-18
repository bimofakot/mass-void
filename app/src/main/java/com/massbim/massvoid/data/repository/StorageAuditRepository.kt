package com.massbim.massvoid.data.repository

import android.content.Context
import com.massbim.massvoid.core.util.StorageOverviewSnapshot
import com.massbim.massvoid.core.util.StorageStatsProvider
import com.massbim.massvoid.data.local.dao.CleanupHistoryDao
import com.massbim.massvoid.data.local.dao.CleanupSummaryTuple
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
