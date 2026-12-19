package com.massbim.massvoid.domain.status

import android.os.Build
import com.massbim.massvoid.core.util.OemRomFamily
import com.massbim.massvoid.domain.scanner.ShizukuStatusSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemStatusInspectorTest {

    private class FakeEnvironment(
        var sdk: Int = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
        var storageGranted: Boolean = true,
        var usageGranted: Boolean = false,
        var a11yEnabled: Boolean = false,
        var advProtection: Boolean = false,
        var notifGranted: Boolean = true,
        var installUnknownGranted: Boolean = false,
        var shizuku: ShizukuStatusSnapshot = ShizukuStatusSnapshot(
            isAppInstalled = false,
            isBinderAlive = false,
            isPermissionGranted = false,
        ),
        var powerSave: Boolean = false,
        var ignoringBattery: Boolean = false,
        var reminderScheduled: Boolean = false,
    ) : SystemStatusEnvironment {
        override fun sdkInt(): Int = sdk
        override fun androidRelease(): String = sdk.toString()
        override fun deviceModel(): String = "TestPhone X1"
        override fun oemFamily(): OemRomFamily = OemRomFamily.XIAOMI_HYPEROS
        override fun hasStoragePermission(): Boolean = storageGranted
        override fun hasUsageAccess(): Boolean = usageGranted
        override fun isAccessibilityEnabled(): Boolean = a11yEnabled
        override fun isAdvancedProtectionEnabled(): Boolean = advProtection
        override fun hasNotificationsPermission(): Boolean = notifGranted
        override fun canRequestPackageInstalls(): Boolean = installUnknownGranted
        override fun shizukuStatus(): ShizukuStatusSnapshot = shizuku
        override fun isPowerSaveActive(): Boolean = powerSave
        override fun isIgnoringBatteryOptimizations(): Boolean = ignoringBattery
        override fun isAuditReminderScheduled(): Boolean = reminderScheduled
        override fun nowEpochMs(): Long = 1_700_000_000_000L
    }

    @Test
    fun `inspects restricted settings secondary action on Android 13 plus when accessibility inactive`() {
        val env = FakeEnvironment(
            sdk = Build.VERSION_CODES.TIRAMISU,
            storageGranted = false,
            a11yEnabled = false,
            advProtection = false,
        )
        val snapshot = SystemStatusInspector(env).inspect(auditReminderIntervalDays = 7)

        assertTrue(snapshot.isRestrictedSettingsRelevant)
        assertFalse(snapshot.isAdvancedProtectionEnabled)

        val storageCheck = snapshot.checks.first { it.id == SystemCheckId.STORAGE_ALL_FILES }
        assertEquals(SystemCheckStatus.MISSING, storageCheck.status)
        assertEquals(SystemCheckAction.OPEN_STORAGE_ACCESS, storageCheck.primaryAction)

        val a11yCheck = snapshot.checks.first { it.id == SystemCheckId.ACCESSIBILITY_SERVICE }
        assertEquals(SystemCheckStatus.OPTIONAL_INACTIVE, a11yCheck.status)
        assertEquals(SystemCheckAction.OPEN_ACCESSIBILITY, a11yCheck.primaryAction)
        assertEquals(SystemCheckAction.OPEN_APP_INFO, a11yCheck.secondaryAction)
    }

    @Test
    fun `marks accessibility restricted by system when Android 17 Advanced Protection is active`() {
        val env = FakeEnvironment(
            sdk = 37,
            a11yEnabled = false,
            advProtection = true,
            shizuku = ShizukuStatusSnapshot(
                isAppInstalled = true,
                isBinderAlive = true,
                isPermissionGranted = true,
            ),
            powerSave = true,
            reminderScheduled = true,
        )
        val snapshot = SystemStatusInspector(env).inspect(auditReminderIntervalDays = 14)

        assertTrue(snapshot.isAdvancedProtectionEnabled)
        assertFalse(snapshot.isRestrictedSettingsRelevant)
        assertTrue(snapshot.isAuditReminderScheduled)

        val a11yCheck = snapshot.checks.first { it.id == SystemCheckId.ACCESSIBILITY_SERVICE }
        assertEquals(SystemCheckStatus.RESTRICTED_OS, a11yCheck.status)
        assertEquals(SystemCheckAction.NONE, a11yCheck.primaryAction)
        assertNull(a11yCheck.secondaryAction)

        val shizukuCheck = snapshot.checks.first { it.id == SystemCheckId.SHIZUKU_BRIDGE }
        assertEquals(SystemCheckStatus.GRANTED, shizukuCheck.status)
        assertEquals("READY", shizukuCheck.detailArg)

        val batteryCheck = snapshot.checks.first { it.id == SystemCheckId.BATTERY_OPTIMIZATION }
        assertEquals(SystemCheckStatus.RESTRICTED_OS, batteryCheck.status)
    }

    @Test
    fun `reports reminder unscheduled when interval is 0`() {
        val env = FakeEnvironment(reminderScheduled = true)
        val snapshot = SystemStatusInspector(env).inspect(auditReminderIntervalDays = 0)
        assertFalse(snapshot.isAuditReminderScheduled)
        assertEquals(24, snapshot.trashPurgeIntervalHours)
    }
}
