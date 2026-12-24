package com.massbim.massvoid.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.massbim.massvoid.MassVoidApp
import com.massbim.massvoid.R
import com.massbim.massvoid.core.util.LocaleFormatters
import com.massbim.massvoid.domain.scanner.ScanProgressState
import com.massbim.massvoid.domain.scanner.StorageVolumeDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File

class ScanForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val serviceJobLock = Any()
    private var activeServiceScanJob: Job? = null
    private var lastNotificationUpdateElapsedMs: Long = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as MassVoidApp
        val coordinator = app.scanCoordinator

        when (intent?.action) {
            ACTION_STOP_SCAN -> {
                cancelServiceScanJob()
                coordinator.cancelActiveScan()
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_START_SCAN, null -> {
                val serviceAlreadyScanning = synchronized(serviceJobLock) {
                    activeServiceScanJob?.isActive == true
                }
                if (!serviceAlreadyScanning) {
                    ensureNotificationChannel()
                    val initialNotification = buildProgressNotification(ScanProgressState())
                    val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                    } else {
                        0
                    }
                    ServiceCompat.startForeground(
                        this,
                        NOTIFICATION_ID,
                        initialNotification,
                        serviceType,
                    )
                }

                if (coordinator.scanMutex.isLocked.value) {
                    if (!serviceAlreadyScanning) {
                        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                    return START_NOT_STICKY
                }

                val requestedVolumeId = intent?.getStringExtra(EXTRA_VOLUME_ID)
                val overrideRootPath = intent?.getStringExtra(EXTRA_OVERRIDE_ROOT_PATH)
                val overrideRoot = overrideRootPath?.let { File(it) }

                lateinit var scanJob: Job
                scanJob = serviceScope.launch(start = CoroutineStart.LAZY) {
                    try {
                        val volumes = StorageVolumeDetector.detectVolumes(applicationContext)
                        val targetVolume = volumes.firstOrNull { it.id == requestedVolumeId }
                            ?: volumes.first()
                        val _ = coordinator.executeScan(
                            volume = targetVolume,
                            overrideRoot = overrideRoot,
                            onProgressUpdate = { progress ->
                                val nowElapsed = SystemClock.elapsedRealtime()
                                if (nowElapsed - lastNotificationUpdateElapsedMs >= NOTIFICATION_THROTTLE_MS) {
                                    lastNotificationUpdateElapsedMs = nowElapsed
                                    postProgressNotification(progress)
                                }
                            },
                        )
                    } finally {
                        synchronized(serviceJobLock) {
                            if (activeServiceScanJob === scanJob) {
                                activeServiceScanJob = null
                            }
                        }
                        ServiceCompat.stopForeground(
                            this@ScanForegroundService,
                            ServiceCompat.STOP_FOREGROUND_REMOVE,
                        )
                        stopSelf()
                    }
                }
                synchronized(serviceJobLock) {
                    activeServiceScanJob = scanJob
                }
                coordinator.attachActiveJob(scanJob)
                val _ = scanJob.start()
            }
        }

        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        val coordinator = (application as? MassVoidApp)?.scanCoordinator
        coordinator?.cancelActiveScan()
        cancelServiceScanJob()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            super.onTimeout(startId, fgsType)
        }
    }

    override fun onDestroy() {
        cancelServiceScanJob()
        super.onDestroy()
        serviceScope.cancel()
    }

    private fun cancelServiceScanJob() {
        val job = synchronized(serviceJobLock) {
            val current = activeServiceScanJob
            activeServiceScanJob = null
            current
        }
        job?.cancel()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.scan_notif_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = getString(R.string.scan_notif_channel_desc)
                    setShowBadge(false)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    private fun postProgressNotification(progress: ScanProgressState) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val _ = runCatching {
            manager.notify(NOTIFICATION_ID, buildProgressNotification(progress))
        }
    }

    private fun buildProgressNotification(progress: ScanProgressState): Notification {
        val stopIntent = Intent(this, ScanForegroundService::class.java).apply {
            action = ACTION_STOP_SCAN
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            101,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val formattedSize = LocaleFormatters.formatFileSizeDisplay(this, progress.totalDiskBytes)
        val contentText = getString(
            R.string.scan_notif_text_progress,
            progress.filesScanned,
            formattedSize,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.scan_notif_title))
            .setContentText(contentText)
            .setSubText(progress.volumeLabel)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setProgress(0, 0, true)
            .addAction(
                0,
                getString(R.string.scan_notif_action_stop),
                stopPendingIntent,
            )
            .build()
    }

    companion object {
        const val CHANNEL_ID: String = "massvoid_scan_progress"
        const val NOTIFICATION_ID: Int = 3001
        const val ACTION_START_SCAN: String = "com.massbim.massvoid.action.START_SPACE_SCAN"
        const val ACTION_STOP_SCAN: String = "com.massbim.massvoid.action.STOP_SPACE_SCAN"
        const val EXTRA_VOLUME_ID: String = "extra_volume_id"
        const val EXTRA_OVERRIDE_ROOT_PATH: String = "extra_override_root_path"
        private const val NOTIFICATION_THROTTLE_MS: Long = 450L

        fun startScan(
            context: Context,
            volumeId: String,
            overrideRootPath: String? = null,
        ): Boolean {
            val intent = Intent(context, ScanForegroundService::class.java).apply {
                action = ACTION_START_SCAN
                putExtra(EXTRA_VOLUME_ID, volumeId)
                if (!overrideRootPath.isNullOrBlank()) {
                    putExtra(EXTRA_OVERRIDE_ROOT_PATH, overrideRootPath)
                }
            }
            return runCatching {
                ContextCompat.startForegroundService(context, intent)
                true
            }.getOrDefault(false)
        }

        fun stopScan(context: Context) {
            val intent = Intent(context, ScanForegroundService::class.java).apply {
                action = ACTION_STOP_SCAN
            }
            val _ = runCatching {
                context.startService(intent)
            }
        }
    }
}
