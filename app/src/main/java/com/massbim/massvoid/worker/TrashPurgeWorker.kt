package com.massbim.massvoid.worker

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteDatatypeMismatchException
import android.database.sqlite.SQLiteMisuseException
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.massbim.massvoid.core.util.suspendRunCatching
import com.massbim.massvoid.data.local.MassVoidDatabase
import com.massbim.massvoid.data.preferences.MassVoidPreferencesRepository
import com.massbim.massvoid.domain.trash.HybridTrashEngine
import com.massbim.massvoid.widget.MassVoidWidgetUpdater
import kotlinx.serialization.SerializationException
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
            val purgedCount = engine.purgeExpiredItems()
            if (purgedCount > 0) {
                MassVoidWidgetUpdater.notifyStorageChanged(applicationContext)
            }
            Result.success()
        }.getOrElse { throwable ->
            classifyFailureResult(throwable, runAttemptCount)
        }
    }

    companion object {
        internal const val MAX_TRANSIENT_RETRIES: Int = 3

        internal fun classifyFailureResult(
            throwable: Throwable,
            runAttemptCount: Int,
        ): Result {
            if (isPermanentFailure(throwable)) {
                return Result.failure()
            }
            return if (runAttemptCount >= MAX_TRANSIENT_RETRIES) {
                Result.failure()
            } else {
                Result.retry()
            }
        }

        private fun isPermanentFailure(throwable: Throwable): Boolean {
            return when (throwable) {
                is SecurityException,
                is IllegalArgumentException,
                is IllegalStateException,
                is UnsupportedOperationException,
                is SerializationException,
                is SQLiteConstraintException,
                is SQLiteDatabaseCorruptException,
                is SQLiteDatatypeMismatchException,
                is SQLiteMisuseException -> true
                else -> false
            }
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
