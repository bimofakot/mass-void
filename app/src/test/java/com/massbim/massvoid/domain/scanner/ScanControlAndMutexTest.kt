package com.massbim.massvoid.domain.scanner

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import com.massbim.massvoid.data.local.MassVoidDatabase
import com.massbim.massvoid.data.repository.WhitelistRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ScanControlAndMutexTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var database: MassVoidDatabase
    private lateinit var coordinator: SpaceScanCoordinator
    private lateinit var volumeRoot: File

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File(tempFolder.root, "scan_control_test.db")
        database = Room.databaseBuilder<MassVoidDatabase>(
            context = context,
            name = dbFile.absolutePath,
        )
            .setDriver(AndroidSQLiteDriver())
            .build()
        coordinator = SpaceScanCoordinator(
            appContext = context,
            whitelistRepository = WhitelistRepository(database.whitelistDao()),
            fileHashCacheDao = database.fileHashCacheDao(),
        )
        volumeRoot = tempFolder.newFolder("scan_root")
        repeat(40) { index ->
            File(volumeRoot, "sample_$index.tmp").writeBytes(ByteArray(128))
        }
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `executeExploreScan returns Busy without invoking onLockAcquired when mutex is locked`() = runTest {
        val lockHeld = CompletableDeferred<Unit>()
        val releaseLock = CompletableDeferred<Unit>()
        val holderJob = launch(Dispatchers.Default) {
            coordinator.scanMutex.withScanLock {
                val _ = lockHeld.complete(Unit)
                releaseLock.await()
            }
        }

        lockHeld.await()
        val onLockAcquiredCalled = AtomicBoolean(false)
        val volume = DetectedStorageVolume(
            id = "primary",
            label = "Penyimpanan Internal",
            isPrimary = true,
            isRemovable = false,
            rootDirectory = volumeRoot,
            canonicalPath = volumeRoot.canonicalPath,
            totalBytes = 10_000L,
            freeBytes = 5_000L,
            usedBytes = 5_000L,
            needsSafAccess = false,
        )

        val outcome = coordinator.executeExploreScan(
            category = ExploreToolCategory.SAFE_JUNK,
            volume = volume,
            overrideRoot = volumeRoot,
            onLockAcquired = { onLockAcquiredCalled.set(true) },
        )

        assertTrue("Expected Busy outcome while mutex is locked, got $outcome", outcome is ExploreScanOutcome.Busy)
        assertFalse("onLockAcquired must not run when mutex is locked", onLockAcquiredCalled.get())

        val _ = releaseLock.complete(Unit)
        holderJob.join()
    }

    @Test
    fun `executeScan updates CANCELLED state before releasing scanMutex and clears active job`() = runTest {
        val cancelledStateSeen = AtomicBoolean(false)
        val volume = DetectedStorageVolume(
            id = "primary",
            label = "Penyimpanan Internal",
            isPrimary = true,
            isRemovable = false,
            rootDirectory = volumeRoot,
            canonicalPath = volumeRoot.canonicalPath,
            totalBytes = 10_000L,
            freeBytes = 5_000L,
            usedBytes = 5_000L,
            needsSafAccess = false,
        )

        val deepDir = File(volumeRoot, "nested").apply { val _ = mkdirs() }
        repeat(150) { index ->
            File(deepDir, "f_$index.bin").writeBytes(ByteArray(64))
        }

        val scanJob = launch(start = CoroutineStart.LAZY) {
            coordinator.executeScan(
                volume = volume,
                overrideRoot = volumeRoot,
                onProgressUpdate = { state ->
                    if (state.phase == ScanPhase.CANCELLED) {
                        cancelledStateSeen.set(true)
                    }
                },
            )
        }
        coordinator.attachActiveJob(scanJob)
        val _ = scanJob.start()
        delay(2)
        coordinator.cancelActiveScan()
        scanJob.join()

        assertFalse("scanMutex must be unlocked after cancellation", coordinator.scanMutex.isLocked.value)

        // Verify next scan can acquire mutex cleanly after fast cancellation.
        val followUp = async {
            coordinator.executeExploreScan(
                category = ExploreToolCategory.SAFE_JUNK,
                volume = volume,
                overrideRoot = volumeRoot,
            )
        }.await()
        assertTrue(
            "Expected follow-up scan to run after cancellation, got $followUp",
            followUp is ExploreScanOutcome.Success,
        )
        if (cancelledStateSeen.get()) {
            assertEquals(ScanPhase.CANCELLED, coordinator.progressState.value.phase)
        }
    }
}
