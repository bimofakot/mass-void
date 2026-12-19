package com.massbim.massvoid.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.massbim.massvoid.core.util.suspendRunCatching
import com.massbim.massvoid.data.local.MassVoidDatabase
import com.massbim.massvoid.data.preferences.MassVoidPreferencesRepository
import com.massbim.massvoid.domain.trash.HybridTrashEngine
import java.util.concurrent.TimeUnit

class TrashPurgeWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return suspendRunCatching {
            val database = MassVoidDatabase.getInstance(applicationContext)
            val preferencesRepo = MassVoidPreferencesRepository(applicationContext)
            val engine = HybridTrashEngine(
                appContext = applicationContext,
                voidTrashDao = database.voidTrashDao(),
                cleanupHistoryDao = database.cleanupHistoryDao(),
                preferencesRepository = preferencesRepo,
            )
            val _ = engine.cleanupOrphanedEntries()
            val _ = engine.purgeExpiredItems()
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }
}

object TrashPurgeScheduler {

    const val UNIQUE_WORK_NAME: String = "massvoid_trash_auto_purge"
    private const val REPEAT_INTERVAL_HOURS: Long = 24L

    fun ensureScheduled(context: Context): Boolean {
        return runCatching {
            val workRequest = PeriodicWorkRequestBuilder<TrashPurgeWorker>(
                REPEAT_INTERVAL_HOURS,
                TimeUnit.HOURS,
            ).build()
            val _ = WorkManager.getInstance(context.applicationContext)
                .enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    workRequest,
                )
            true
        }.getOrDefault(false)
    }
}
