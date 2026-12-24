package com.massbim.massvoid.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.massbim.massvoid.R
import com.massbim.massvoid.core.util.LocaleFormatters
import com.massbim.massvoid.core.util.StorageStatsProvider
import com.massbim.massvoid.core.util.suspendRunCatching
import com.massbim.massvoid.data.preferences.MassVoidPreferencesRepository
import com.massbim.massvoid.shortcuts.MassVoidShortcutAction
import com.massbim.massvoid.shortcuts.MassVoidShortcutRouter
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

data class AuditReminderDecision(
    val shouldNotify: Boolean,
    val usedPercent: Int,
    val daysSinceLastAudit: Int?,
)

object AuditReminderEvaluator {

    private const val ONE_DAY_MS: Long = 86_400_000L

    fun evaluate(
        intervalDays: Int,
        totalBytes: Long,
        freeBytes: Long,
        lastAuditEpochMs: Long,
        nowEpochMs: Long,
        notificationsAllowed: Boolean,
    ): AuditReminderDecision {
        if (intervalDays <= 0 || !notificationsAllowed || totalBytes <= 0L) {
            return AuditReminderDecision(
                shouldNotify = false,
                usedPercent = 0,
                daysSinceLastAudit = null,
            )
        }

        val usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)
        val usedPercent = ((usedBytes.toDouble() / totalBytes.toDouble()) * 100.0)
            .roundToInt()
            .coerceIn(0, 100)

        val daysSince = if (lastAuditEpochMs in 1L..nowEpochMs) {
            ((nowEpochMs - lastAuditEpochMs) / ONE_DAY_MS).toInt().coerceAtLeast(0)
        } else {
            null
        }

        val isDue = daysSince == null || daysSince >= intervalDays

        return AuditReminderDecision(
            shouldNotify = isDue,
            usedPercent = usedPercent,
            daysSinceLastAudit = daysSince,
        )
    }
}

/**
 * Pengingat ringan berbasis WorkManager yang menghormati izin notifikasi Android 13+,
 * hemat baterai, dan tidak pernah menjalankan pemindaian penuh di latar belakang tanpa izin.
 */
class AuditReminderWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        if (isStopped) return Result.success()
        return suspendRunCatching {
            val prefsRepo = MassVoidPreferencesRepository(applicationContext)
            val intervalDays = prefsRepo.readAuditReminderIntervalDays()
            if (intervalDays <= 0 || isStopped) {
                return@suspendRunCatching Result.success()
            }

            if (!canPostNotification(applicationContext)) {
                return@suspendRunCatching Result.success()
            }

            val overview = StorageStatsProvider.loadOverview(applicationContext)
            if (isStopped) {
                return@suspendRunCatching Result.success()
            }
            val lastAuditMs = prefsRepo.readLastAuditEpochMs()
            val decision = AuditReminderEvaluator.evaluate(
                intervalDays = intervalDays,
                totalBytes = overview.totalBytes,
                freeBytes = overview.freeBytes,
                lastAuditEpochMs = lastAuditMs,
                nowEpochMs = System.currentTimeMillis(),
                notificationsAllowed = true,
            )

            if (decision.shouldNotify) {
                postGentleReminder(
                    context = applicationContext,
                    freeDisplay = LocaleFormatters.formatFileSizeDisplay(applicationContext, overview.freeBytes),
                    usedPercent = decision.usedPercent,
                )
            }
            Result.success()
        }.getOrElse {
            Result.success()
        }
    }

    private fun canPostNotification(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return runCatching {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }.getOrDefault(false)
    }

    private fun postGentleReminder(
        context: Context,
        freeDisplay: String,
        usedPercent: Int,
    ) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            manager.getNotificationChannel(CHANNEL_ID) == null
        ) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.reminder_notif_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.getString(R.string.reminder_notif_channel_desc)
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }

        val auditIntent = MassVoidShortcutRouter.buildInternalActivityIntent(
            context = context,
            destination = MassVoidShortcutAction.OPEN_AUDIT,
        )
        val pendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            auditIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.reminder_notif_title))
            .setContentText(
                context.getString(
                    R.string.reminder_notif_body,
                    freeDisplay,
                    usedPercent,
                ),
            )
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        val _ = runCatching { manager.notify(NOTIFICATION_ID, notification) }
    }

    companion object {
        const val CHANNEL_ID: String = "massvoid_audit_reminder"
        const val NOTIFICATION_ID: Int = 9001
    }
}

object AuditReminderScheduler {

    const val UNIQUE_WORK_NAME: String = "massvoid_periodic_audit_reminder"

    fun syncSchedule(
        context: Context,
        intervalDays: Int,
        preserveExistingSchedule: Boolean = false,
    ): Boolean {
        val sanitizedDays = MassVoidPreferencesRepository.sanitizeAuditReminderDays(intervalDays)
        return try {
            val wm = WorkManager.getInstance(context.applicationContext)
            if (sanitizedDays <= 0) {
                val _ = wm.cancelUniqueWork(UNIQUE_WORK_NAME)
                true
            } else {
                val policy = if (preserveExistingSchedule) {
                    ExistingPeriodicWorkPolicy.KEEP
                } else {
                    ExistingPeriodicWorkPolicy.UPDATE
                }
                val constraints = Constraints.Builder()
                    .setRequiresBatteryNotLow(true)
                    .build()
                val request = PeriodicWorkRequestBuilder<AuditReminderWorker>(
                    sanitizedDays.toLong(),
                    TimeUnit.DAYS,
                )
                    .setInitialDelay(sanitizedDays.toLong(), TimeUnit.DAYS)
                    .setConstraints(constraints)
                    .build()
                val _ = wm.enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    policy,
                    request,
                )
                true
            }
        } catch (_: IllegalStateException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    fun isReminderEnqueued(context: Context): Boolean {
        return try {
            val infos = WorkManager.getInstance(context.applicationContext)
                .getWorkInfosForUniqueWork(UNIQUE_WORK_NAME)
                .get(WORK_QUERY_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            infos.any { info ->
                info.state == WorkInfo.State.ENQUEUED || info.state == WorkInfo.State.RUNNING
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        } catch (_: IllegalStateException) {
            false
        } catch (_: java.util.concurrent.ExecutionException) {
            false
        } catch (_: java.util.concurrent.TimeoutException) {
            false
        } catch (_: java.util.concurrent.CancellationException) {
            false
        }
    }

    private const val WORK_QUERY_TIMEOUT_SECONDS: Long = 3L
}
