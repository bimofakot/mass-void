package com.massbim.massvoid.domain

import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SafUriResolverTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var primaryRoot: File
    private lateinit var secondaryRoot: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        primaryRoot = tempFolder.newFolder("primary")
        secondaryRoot = tempFolder.newFolder("sdcard_1234")
    }

    @Test
    fun `resolves valid primary, home, secondary, and raw document IDs within volume bounds`() {
        val primaryDownload = SafUriResolver.resolveTreeDocumentId(
            documentId = "primary:Download/Work",
            primaryRoot = primaryRoot,
            secondaryVolumeResolver = { null },
        )
        assertNotNull(primaryDownload)
        assertEquals(WhitelistMatcher.toCanonicalPath(File(primaryRoot, "Download/Work")), primaryDownload!!.canonicalPath)

        val homeDocs = SafUriResolver.resolveTreeDocumentId(
            documentId = "home:Reports",
            primaryRoot = primaryRoot,
            secondaryVolumeResolver = { null },
        )
        assertNotNull(homeDocs)
        assertEquals(
            WhitelistMatcher.toCanonicalPath(File(primaryRoot, "${Environment.DIRECTORY_DOCUMENTS}/Reports")),
            homeDocs!!.canonicalPath,
        )

        val secondary = SafUriResolver.resolveTreeDocumentId(
            documentId = "1234-5678:Music/Lossless",
            primaryRoot = primaryRoot,
            secondaryVolumeResolver = { id -> if (id == "1234-5678") secondaryRoot else null },
        )
        assertNotNull(secondary)
        assertEquals(WhitelistMatcher.toCanonicalPath(File(secondaryRoot, "Music/Lossless")), secondary!!.canonicalPath)

        val rawAllowed = SafUriResolver.resolveTreeDocumentId(
            documentId = "raw:${WhitelistMatcher.toCanonicalPath(secondaryRoot)}/DCIM",
            primaryRoot = primaryRoot,
            secondaryVolumeResolver = { null },
            additionalAllowedRoots = listOf(secondaryRoot),
        )
        assertNotNull(rawAllowed)
        assertEquals(WhitelistMatcher.toCanonicalPath(File(secondaryRoot, "DCIM")), rawAllowed!!.canonicalPath)
    }

    @Test
    fun `rejects path traversal and out-of-bounds raw or relative paths`() {
        val dotDotRelative = SafUriResolver.resolveTreeDocumentIdDetailed(
            documentId = "primary:Download/../../data/data/com.massbim.massvoid",
            primaryRoot = primaryRoot,
            secondaryVolumeResolver = { null },
        )
        assertTrue(dotDotRelative is SafResolutionResult.Failure)
        assertEquals(
            SafResolutionError.PATH_TRAVERSAL_REJECTED,
            (dotDotRelative as SafResolutionResult.Failure).error,
        )

        val homeEscape = SafUriResolver.resolveTreeDocumentIdDetailed(
            documentId = "home:../Download",
            primaryRoot = primaryRoot,
            secondaryVolumeResolver = { null },
        )
        assertTrue(homeEscape is SafResolutionResult.Failure)
        assertEquals(
            SafResolutionError.PATH_TRAVERSAL_REJECTED,
            (homeEscape as SafResolutionResult.Failure).error,
        )

        val rawOutside = SafUriResolver.resolveTreeDocumentIdDetailed(
            documentId = "raw:/data/data/com.massbim.massvoid/files",
            primaryRoot = primaryRoot,
            secondaryVolumeResolver = { null },
        )
        assertTrue(rawOutside is SafResolutionResult.Failure)
        assertEquals(
            SafResolutionError.PATH_TRAVERSAL_REJECTED,
            (rawOutside as SafResolutionResult.Failure).error,
        )

        val rawNullByte = SafUriResolver.resolveTreeDocumentIdDetailed(
            documentId = "raw:${WhitelistMatcher.toCanonicalPath(primaryRoot)}/Download/a\u0000b",
            primaryRoot = primaryRoot,
            secondaryVolumeResolver = { null },
        )
        assertTrue(rawNullByte is SafResolutionResult.Failure)
        assertEquals(
            SafResolutionError.PATH_TRAVERSAL_REJECTED,
            (rawNullByte as SafResolutionResult.Failure).error,
        )
    }

    @Test
    fun `supports Downloads and OEM providers safely and returns clear error for unsupported cloud providers`() {
        val downloadsUri = Uri.parse("content://com.android.providers.downloads.documents/tree/downloads")
        val downloadsResult = SafUriResolver.resolveTreeUriDetailed(context, downloadsUri)
        assertTrue(downloadsResult is SafResolutionResult.Success)
        val expectedDownloads = WhitelistMatcher.toCanonicalPath(
            File(
                @Suppress("DEPRECATION")
                Environment.getExternalStorageDirectory(),
                Environment.DIRECTORY_DOWNLOADS,
            ),
        )
        assertEquals(expectedDownloads, (downloadsResult as SafResolutionResult.Success).folder.canonicalPath)

        val oemUri = Uri.parse("content://com.sec.android.app.myfiles.documents/tree/primary%3ADocuments")
        val oemResult = SafUriResolver.resolveTreeUriDetailed(context, oemUri)
        assertTrue(oemResult is SafResolutionResult.Success)
        val expectedDocs = WhitelistMatcher.toCanonicalPath(
            File(
                @Suppress("DEPRECATION")
                Environment.getExternalStorageDirectory(),
                "Documents",
            ),
        )
        assertEquals(expectedDocs, (oemResult as SafResolutionResult.Success).folder.canonicalPath)

        val cloudUri = Uri.parse("content://com.google.android.apps.docs.storage/tree/doc123")
        val cloudResult = SafUriResolver.resolveTreeUriDetailed(context, cloudUri)
        assertTrue(cloudResult is SafResolutionResult.Failure)
        assertEquals(
            SafResolutionError.UNSUPPORTED_PROVIDER,
            (cloudResult as SafResolutionResult.Failure).error,
        )
        assertNull(SafUriResolver.resolveTreeUri(context, cloudUri))

        val traversalUri = Uri.parse(
            "content://com.android.providers.downloads.documents/tree/raw%3A%2Fdata%2Fdata%2Fcom.massbim.massvoid",
        )
        val traversalResult = SafUriResolver.resolveTreeUriDetailed(context, traversalUri)
        assertTrue(traversalResult is SafResolutionResult.Failure)
        assertEquals(
            SafResolutionError.PATH_TRAVERSAL_REJECTED,
            (traversalResult as SafResolutionResult.Failure).error,
        )
    }
}
