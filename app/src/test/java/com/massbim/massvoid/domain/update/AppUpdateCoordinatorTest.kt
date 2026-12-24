package com.massbim.massvoid.domain.update

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.massbim.core.network.update.ReleaseUpdateInfo
import com.massbim.core.update.UpdateCheckResult
import com.massbim.massvoid.BuildConfig
import com.massbim.massvoid.data.preferences.MassVoidPreferencesRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppUpdateCoordinatorTest {

    private fun buildReleaseJson(versionTag: String): String = """
        {
          "tag_name": "$versionTag",
          "name": "Mass Void $versionTag",
          "body": "Catatan rilis $versionTag",
          "draft": false,
          "prerelease": false,
          "published_at": "2026-12-24T00:00:00Z",
          "assets": [
            {
              "name": "MassVoid-$versionTag.apk",
              "browser_download_url": "https://github.com/bimofakot/mass-void/releases/download/$versionTag/MassVoid-$versionTag.apk",
              "size": 12345678
            },
            {
              "name": "SHA256SUMS.txt",
              "browser_download_url": "https://github.com/bimofakot/mass-void/releases/download/$versionTag/SHA256SUMS.txt",
              "size": 128
            }
          ]
        }
    """.trimIndent()

    @Test
    fun `checkManually always sends cachedEtag null and resolves NotModified against newer cached release`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = MassVoidPreferencesRepository(context)
        val newerTag = "v99.0.0"
        prefs.saveCachedReleaseMetadata(
            etag = "\"etag-old\"",
            releaseJson = buildReleaseJson(newerTag),
        )

        var capturedEtag: String? = "sentinel"
        val coordinator = AppUpdateCoordinator(
            appContext = context,
            preferencesRepository = prefs,
            updateChecker = { _, etag, _ ->
                capturedEtag = etag
                UpdateCheckResult.NotModified
            },
        )

        val status = coordinator.checkManually()

        assertNull("Manual check must bypass cached ETag", capturedEtag)
        assertTrue("Expected UpdateAvailable status, got $status", status is ManualUpdateCheckStatus.UpdateAvailable)
        assertEquals(newerTag, (status as ManualUpdateCheckStatus.UpdateAvailable).versionTag)
        val uiState = coordinator.updateUiState.value
        assertTrue("Expected UpdateUiState.Available, got $uiState", uiState is UpdateUiState.Available)
        assertEquals(newerTag, (uiState as UpdateUiState.Available).release.versionTag)
    }

    @Test
    fun `checkManually returns UpToDate when NotModified and cached release is same version`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = MassVoidPreferencesRepository(context)
        val currentTag = "v${BuildConfig.VERSION_NAME}"
        prefs.saveCachedReleaseMetadata(
            etag = "\"etag-current\"",
            releaseJson = buildReleaseJson(currentTag),
        )

        val coordinator = AppUpdateCoordinator(
            appContext = context,
            preferencesRepository = prefs,
            updateChecker = { _, _, _ ->
                UpdateCheckResult.NotModified
            },
        )

        val status = coordinator.checkManually()

        assertEquals(ManualUpdateCheckStatus.UpToDate, status)
        assertEquals(UpdateUiState.Hidden, coordinator.updateUiState.value)
    }

    @Test
    fun `ReadyToInstall defaults autoInstallLaunched false and supports preserving flag across rotation`() {
        val release = ReleaseUpdateInfo(
            versionTag = "v99.0.0",
            releaseTitle = "Mass Void 99.0.0",
            changelog = "Notes",
            publishedAt = "2026-12-24T00:00:00Z",
            apkName = "MassVoid-v99.0.0.apk",
            apkDownloadUrl = "https://example.com/app.apk",
            apkSizeBytes = 1024L,
            sha256SumsUrl = "https://example.com/SHA256SUMS.txt",
        )
        val file = File("/tmp/MassVoid-v99.0.0.apk")

        val initial = UpdateUiState.ReadyToInstall(release = release, verifiedApkFile = file)
        assertEquals(false, initial.autoInstallLaunched)
        val launched = initial.copy(autoInstallLaunched = true)
        assertEquals(true, launched.autoInstallLaunched)
    }
}
