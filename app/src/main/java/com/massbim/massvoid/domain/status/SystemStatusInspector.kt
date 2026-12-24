package com.massbim.massvoid.domain.status

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.massbim.massvoid.core.util.OemBatteryDetector
import com.massbim.massvoid.core.util.OemRomFamily
import com.massbim.massvoid.core.util.StorageStatsProvider
import com.massbim.massvoid.domain.appcontrol.UsageAccessHelper
import com.massbim.massvoid.domain.cachecleaner.AndroidCacheStatsDataProvider
import com.massbim.massvoid.domain.scanner.ShizukuBridge
import com.massbim.massvoid.domain.scanner.ShizukuConnectionState
import com.massbim.massvoid.domain.scanner.ShizukuStatusSnapshot
import com.massbim.massvoid.worker.AuditReminderScheduler

enum class SystemCheckId {
    STORAGE_ALL_FILES,
    USAGE_ACCESS,
    ACCESSIBILITY_SERVICE,
    NOTIFICATIONS,
    INSTALL_UNKNOWN_APPS,
    SHIZUKU_BRIDGE,
    BATTERY_OPTIMIZATION,
}

enum class SystemCheckStatus {
    GRANTED,
    OPTIONAL_INACTIVE,
    MISSING,
    RESTRICTED_OS,
}

enum class SystemCheckAction {
    OPEN_STORAGE_ACCESS,
    OPEN_USAGE_ACCESS,
    OPEN_ACCESSIBILITY,
    DISABLE_ACCESSIBILITY,
    OPEN_APP_INFO,
    REQUEST_NOTIFICATIONS,
    OPEN_NOTIFICATION_SETTINGS,
    OPEN_INSTALL_UNKNOWN_APPS,
    OPEN_BATTERY_SETTINGS,
    CONNECT_OR_OPEN_SHIZUKU,
    NONE,
}

data class SystemCapabilityCheck(
    val id: SystemCheckId,
    val status: SystemCheckStatus,
    val isOptional: Boolean,
    val detailArg: String? = null,
    val primaryAction: SystemCheckAction,
    val secondaryAction: SystemCheckAction? = null,
)

data class SystemStatusSnapshot(
    val androidVersionRelease: String,
    val androidSdkInt: Int,
    val deviceModel: String,
    val oemFamily: OemRomFamily,
    val isPowerSaveActive: Boolean,
    val isIgnoringBatteryOptimizations: Boolean,
    val isRestrictedSettingsRelevant: Boolean,
    val isAdvancedProtectionEnabled: Boolean,
    val trashPurgeIntervalHours: Int,
    val auditReminderIntervalDays: Int,
    val isAuditReminderScheduled: Boolean,
    val checks: List<SystemCapabilityCheck>,
    val inspectedAtEpochMs: Long,
)

interface SystemStatusEnvironment {
    fun sdkInt(): Int
    fun androidRelease(): String
    fun deviceModel(): String
    fun oemFamily(): OemRomFamily
    fun hasStoragePermission(): Boolean
    fun hasUsageAccess(): Boolean
    fun isAccessibilityEnabled(): Boolean
    fun isAdvancedProtectionEnabled(): Boolean
    fun hasNotificationsPermission(): Boolean
    fun canRequestPackageInstalls(): Boolean
    fun shizukuStatus(): ShizukuStatusSnapshot
    fun isPowerSaveActive(): Boolean
    fun isIgnoringBatteryOptimizations(): Boolean
    fun isAuditReminderScheduled(): Boolean
    fun nowEpochMs(): Long
}

class AndroidSystemStatusEnvironment(
    private val context: Context,
) : SystemStatusEnvironment {

    private val cacheDataProvider = AndroidCacheStatsDataProvider(context)

    override fun sdkInt(): Int = Build.VERSION.SDK_INT

    override fun androidRelease(): String = Build.VERSION.RELEASE.orEmpty().ifBlank {
        Build.VERSION.SDK_INT.toString()
    }

    override fun deviceModel(): String {
        val manufacturer = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        return when {
            manufacturer.isEmpty() && model.isEmpty() -> "Android"
            model.lowercase().startsWith(manufacturer.lowercase()) -> model
            else -> "$manufacturer $model".trim()
        }
    }

    override fun oemFamily(): OemRomFamily = OemBatteryDetector.detectOemFamily()

    override fun hasStoragePermission(): Boolean =
        StorageStatsProvider.hasFullStoragePermission(context)

    override fun hasUsageAccess(): Boolean =
        UsageAccessHelper.hasUsageAccessPermission(context)

    override fun isAccessibilityEnabled(): Boolean =
        cacheDataProvider.isAccessibilityServiceEnabled()

    override fun isAdvancedProtectionEnabled(): Boolean =
        cacheDataProvider.isAdvancedProtectionEnabled()

    override fun hasNotificationsPermission(): Boolean {
        val postNotifOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val channelEnabled = runCatching {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }.getOrDefault(postNotifOk)
        return postNotifOk && channelEnabled
    }

    override fun canRequestPackageInstalls(): Boolean {
        return runCatching {
            context.packageManager.canRequestPackageInstalls()
        }.getOrDefault(false)
    }

    override fun shizukuStatus(): ShizukuStatusSnapshot =
        ShizukuBridge.inspectStatus(context)

    override fun isPowerSaveActive(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        return runCatching { pm?.isPowerSaveMode == true }.getOrDefault(false)
    }

    override fun isIgnoringBatteryOptimizations(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        return runCatching {
            pm?.isIgnoringBatteryOptimizations(context.packageName) ?: false
        }.getOrDefault(false)
    }

    override fun isAuditReminderScheduled(): Boolean =
        AuditReminderScheduler.isReminderEnqueued(context)

    override fun nowEpochMs(): Long = System.currentTimeMillis()
}

class SystemStatusInspector(
    private val env: SystemStatusEnvironment,
) {
    constructor(context: Context) : this(AndroidSystemStatusEnvironment(context.applicationContext))

    fun inspect(auditReminderIntervalDays: Int): SystemStatusSnapshot {
        val sdk = env.sdkInt()
        val storageOk = env.hasStoragePermission()
        val usageOk = env.hasUsageAccess()
        val a11yEnabled = env.isAccessibilityEnabled()
        val advProtection = env.isAdvancedProtectionEnabled()
        val restrictedRelevant = sdk >= Build.VERSION_CODES.TIRAMISU && !a11yEnabled && !advProtection
        val notifOk = env.hasNotificationsPermission()
        val installOk = env.canRequestPackageInstalls()
        val shizuku = env.shizukuStatus()
        val powerSave = env.isPowerSaveActive()
        val ignoringBattery = env.isIgnoringBatteryOptimizations()
        val oem = env.oemFamily()

        val checks = buildList {
            add(
                SystemCapabilityCheck(
                    id = SystemCheckId.STORAGE_ALL_FILES,
                    status = if (storageOk) SystemCheckStatus.GRANTED else SystemCheckStatus.MISSING,
                    isOptional = false,
                    primaryAction = if (storageOk) SystemCheckAction.NONE else SystemCheckAction.OPEN_STORAGE_ACCESS,
                ),
            )
            add(
                SystemCapabilityCheck(
                    id = SystemCheckId.USAGE_ACCESS,
                    status = if (usageOk) SystemCheckStatus.GRANTED else SystemCheckStatus.OPTIONAL_INACTIVE,
                    isOptional = true,
                    primaryAction = SystemCheckAction.OPEN_USAGE_ACCESS,
                ),
            )
            add(
                SystemCapabilityCheck(
                    id = SystemCheckId.ACCESSIBILITY_SERVICE,
                    status = when {
                        advProtection -> SystemCheckStatus.RESTRICTED_OS
                        a11yEnabled -> SystemCheckStatus.GRANTED
                        else -> SystemCheckStatus.OPTIONAL_INACTIVE
                    },
                    isOptional = true,
                    primaryAction = if (advProtection) {
                        SystemCheckAction.NONE
                    } else {
                        SystemCheckAction.OPEN_ACCESSIBILITY
                    },
                    secondaryAction = when {
                        a11yEnabled && !advProtection -> SystemCheckAction.DISABLE_ACCESSIBILITY
                        restrictedRelevant -> SystemCheckAction.OPEN_APP_INFO
                        else -> null
                    },
                ),
            )
            add(
                SystemCapabilityCheck(
                    id = SystemCheckId.NOTIFICATIONS,
                    status = if (notifOk) SystemCheckStatus.GRANTED else SystemCheckStatus.OPTIONAL_INACTIVE,
                    isOptional = true,
                    primaryAction = if (notifOk) {
                        SystemCheckAction.OPEN_NOTIFICATION_SETTINGS
                    } else {
                        SystemCheckAction.REQUEST_NOTIFICATIONS
                    },
                    secondaryAction = if (!notifOk && sdk >= Build.VERSION_CODES.TIRAMISU) {
                        SystemCheckAction.OPEN_NOTIFICATION_SETTINGS
                    } else {
                        null
                    },
                ),
            )
            add(
                SystemCapabilityCheck(
                    id = SystemCheckId.INSTALL_UNKNOWN_APPS,
                    status = if (installOk) SystemCheckStatus.GRANTED else SystemCheckStatus.OPTIONAL_INACTIVE,
                    isOptional = true,
                    primaryAction = SystemCheckAction.OPEN_INSTALL_UNKNOWN_APPS,
                ),
            )
            add(
                SystemCapabilityCheck(
                    id = SystemCheckId.SHIZUKU_BRIDGE,
                    status = when (shizuku.connectionState) {
                        ShizukuConnectionState.READY -> SystemCheckStatus.GRANTED
                        ShizukuConnectionState.NOT_INSTALLED,
                        ShizukuConnectionState.NOT_RUNNING,
                        ShizukuConnectionState.NEEDS_PERMISSION,
                        -> SystemCheckStatus.OPTIONAL_INACTIVE
                    },
                    isOptional = true,
                    detailArg = shizuku.connectionState.name,
                    primaryAction = if (shizuku.connectionState != ShizukuConnectionState.NOT_INSTALLED) {
                        SystemCheckAction.CONNECT_OR_OPEN_SHIZUKU
                    } else {
                        SystemCheckAction.NONE
                    },
                ),
            )
            add(
                SystemCapabilityCheck(
                    id = SystemCheckId.BATTERY_OPTIMIZATION,
                    status = when {
                        powerSave -> SystemCheckStatus.RESTRICTED_OS
                        ignoringBattery -> SystemCheckStatus.GRANTED
                        else -> SystemCheckStatus.OPTIONAL_INACTIVE
                    },
                    isOptional = true,
                    detailArg = oem.displayBrand,
                    primaryAction = SystemCheckAction.OPEN_BATTERY_SETTINGS,
                ),
            )
        }

        return SystemStatusSnapshot(
            androidVersionRelease = env.androidRelease(),
            androidSdkInt = sdk,
            deviceModel = env.deviceModel(),
            oemFamily = oem,
            isPowerSaveActive = powerSave,
            isIgnoringBatteryOptimizations = ignoringBattery,
            isRestrictedSettingsRelevant = restrictedRelevant,
            isAdvancedProtectionEnabled = advProtection,
            trashPurgeIntervalHours = 24,
            auditReminderIntervalDays = auditReminderIntervalDays,
            isAuditReminderScheduled = if (auditReminderIntervalDays > 0) {
                env.isAuditReminderScheduled()
            } else {
                false
            },
            checks = checks,
            inspectedAtEpochMs = env.nowEpochMs(),
        )
    }

    companion object {
        fun openStoragePermissionSettings(context: Context): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val appScoped = Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.fromParts("package", context.packageName, null),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (runCatching { context.startActivity(appScoped); true }.getOrDefault(false)) {
                    return true
                }
                val generic = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (runCatching { context.startActivity(generic); true }.getOrDefault(false)) {
                    return true
                }
            }
            return openAppDetailsSettings(context)
        }

        fun openUsageAccessSettings(context: Context): Boolean {
            return UsageAccessHelper.openUsageAccessSettings(context)
        }

        fun openAccessibilitySettings(context: Context): Boolean {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
        }

        fun openAppDetailsSettings(context: Context): Boolean {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
        }

        fun openNotificationSettings(context: Context): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (runCatching { context.startActivity(intent); true }.getOrDefault(false)) {
                    return true
                }
            }
            return openAppDetailsSettings(context)
        }

        fun openInstallUnknownAppsSettings(context: Context): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.fromParts("package", context.packageName, null),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (runCatching { context.startActivity(intent); true }.getOrDefault(false)) {
                    return true
                }
            }
            return openAppDetailsSettings(context)
        }

        fun openBatterySettings(context: Context): Boolean {
            return OemBatteryDetector.openBatterySettings(context)
        }
    }
}
