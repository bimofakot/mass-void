package com.massbim.massvoid.v09

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import com.massbim.massvoid.MainActivity
import com.massbim.massvoid.MassVoidApp
import com.massbim.massvoid.data.local.dao.CleanupSummaryTuple
import com.massbim.massvoid.data.preferences.MassVoidPreferencesRepository
import com.massbim.massvoid.shortcuts.MassVoidShortcutAction
import com.massbim.massvoid.shortcuts.MassVoidShortcutRouter
import com.massbim.massvoid.widget.WidgetSnapshotLoader
import com.massbim.massvoid.worker.AuditReminderEvaluator
import com.massbim.massvoid.worker.AuditReminderScheduler
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WidgetShortcutAndReminderTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        runBlocking {
            (context.applicationContext as? MassVoidApp)?.initialShortcutSyncJob?.join()
        }
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
    }

    @Test
    fun `shortcut action parses both intent action and extra destination cleanly`() {
        val auditIntent = MassVoidShortcutRouter.buildInternalActivityIntent(
            context = context,
            destination = MassVoidShortcutAction.OPEN_AUDIT,
        )
        assertEquals(MassVoidShortcutAction.OPEN_AUDIT, MassVoidShortcutAction.fromIntent(auditIntent))

        val extraOnlyIntent = Intent().putExtra(
            MassVoidShortcutAction.EXTRA_SHORTCUT_DESTINATION,
            MassVoidShortcutAction.OPEN_CACHE_CLEANER.shortcutId,
        )
        assertEquals(
            MassVoidShortcutAction.OPEN_CACHE_CLEANER,
            MassVoidShortcutAction.fromIntent(extraOnlyIntent),
        )

        assertNull(MassVoidShortcutAction.fromIntent(Intent(Intent.ACTION_MAIN)))
    }

    @Test
    fun `syncDynamicShortcuts publishes 4 shortcuts targeting MainActivity`() {
        val ok = MassVoidShortcutRouter.syncDynamicShortcuts(context)
        assertTrue(ok)

        val published = ShortcutManagerCompat.getDynamicShortcuts(context)
        assertEquals(4, published.size)
        assertEquals(
            setOf(
                MassVoidShortcutAction.OPEN_AUDIT.shortcutId,
                MassVoidShortcutAction.OPEN_SAFE_JUNK.shortcutId,
                MassVoidShortcutAction.OPEN_CACHE_CLEANER.shortcutId,
                MassVoidShortcutAction.OPEN_TRASH.shortcutId,
            ),
            published.map { it.id }.toSet(),
        )
        assertTrue(
            published.all { info ->
                info.intent.component?.className == MainActivity::class.java.name
            },
        )
    }

    @Test
    fun `widget snapshot loader computes SI percentage and reclaimed display accurately`() {
        val snapshot = WidgetSnapshotLoader.buildSnapshot(
            context = context,
            freeBytes = 32_000_000_000L,
            usedBytes = 96_000_000_000L,
            totalBytes = 128_000_000_000L,
            hasStoragePermission = true,
            cleanupSummary = CleanupSummaryTuple(
                sessionCount = 3,
                totalReclaimedBytes = 2_500_000_000L,
                totalItemsDeleted = 42,
            ),
            lastAuditEpochMs = 1_700_000_000_000L,
            measuredAtEpochMs = 1_700_000_100_000L,
        )

        assertEquals(75, snapshot.usedPercent)
        assertEquals(0.75f, snapshot.usedFraction, 0.001f)
        assertEquals(3, snapshot.reclaimedSessionCount)
        assertTrue(snapshot.freeDisplay.contains("32"))
        assertTrue(snapshot.reclaimedTotalDisplay.contains("2"))
    }

    @Test
    fun `audit reminder evaluator respects interval and notification permission`() {
        val off = AuditReminderEvaluator.evaluate(
            intervalDays = 0,
            totalBytes = 100_000L,
            freeBytes = 20_000L,
            lastAuditEpochMs = 0L,
            nowEpochMs = 1_700_000_000_000L,
            notificationsAllowed = true,
        )
        assertFalse(off.shouldNotify)

        val denied = AuditReminderEvaluator.evaluate(
            intervalDays = 7,
            totalBytes = 100_000L,
            freeBytes = 20_000L,
            lastAuditEpochMs = 0L,
            nowEpochMs = 1_700_000_000_000L,
            notificationsAllowed = false,
        )
        assertFalse(denied.shouldNotify)

        val now = 1_700_864_000_000L
        val recent = AuditReminderEvaluator.evaluate(
            intervalDays = 7,
            totalBytes = 100_000L,
            freeBytes = 25_000L,
            lastAuditEpochMs = now - (3 * 86_400_000L),
            nowEpochMs = now,
            notificationsAllowed = true,
        )
        assertFalse(recent.shouldNotify)
        assertEquals(75, recent.usedPercent)
        assertEquals(3, recent.daysSinceLastAudit)

        val due = AuditReminderEvaluator.evaluate(
            intervalDays = 7,
            totalBytes = 100_000L,
            freeBytes = 25_000L,
            lastAuditEpochMs = now - (7 * 86_400_000L),
            nowEpochMs = now,
            notificationsAllowed = true,
        )
        assertTrue(due.shouldNotify)
        assertEquals(75, due.usedPercent)
        assertEquals(7, due.daysSinceLastAudit)
    }

    @Test
    fun `audit reminder interval sanitizes and WorkManager toggles cleanly`() = runTest {
        assertEquals(0, MassVoidPreferencesRepository.sanitizeAuditReminderDays(99))
        assertEquals(7, MassVoidPreferencesRepository.sanitizeAuditReminderDays(7))
        assertEquals(14, MassVoidPreferencesRepository.sanitizeAuditReminderDays(14))

        val repo = MassVoidPreferencesRepository(context)
        repo.setAuditReminderIntervalDays(14)
        assertEquals(14, repo.readAuditReminderIntervalDays())

        assertTrue(AuditReminderScheduler.syncSchedule(context, 7))
        assertTrue(AuditReminderScheduler.isReminderEnqueued(context))

        assertTrue(AuditReminderScheduler.syncSchedule(context, 7, preserveExistingSchedule = true))
        assertTrue(AuditReminderScheduler.isReminderEnqueued(context))

        assertTrue(AuditReminderScheduler.syncSchedule(context, 0))
        assertFalse(AuditReminderScheduler.isReminderEnqueued(context))
    }
}
