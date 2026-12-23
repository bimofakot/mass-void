package com.massbim.massvoid.domain.scanner

import com.massbim.massvoid.domain.WhitelistMatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MessengerCleanerAnalyzerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `separates WhatsApp Personal, WhatsApp Business, and Telegram across modern and legacy paths`() = runTest {
        val root = tempFolder.newFolder("messenger_apps_root")

        val waPersonalImg = File(root, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/IMG-01.jpg").apply {
            parentFile?.let { assertTrue(it.mkdirs()) }
            writeBytes(ByteArray(1024))
        }
        val waBusinessDoc = File(root, "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/WhatsApp Business Documents/INV-01.pdf").apply {
            parentFile?.let { assertTrue(it.mkdirs()) }
            writeBytes(ByteArray(2048))
        }
        val telegramClassicVideo = File(root, "Telegram/Telegram Video/clip.mp4").apply {
            parentFile?.let { assertTrue(it.mkdirs()) }
            writeBytes(ByteArray(4096))
        }
        val telegramModernSticker = File(root, "Android/media/org.telegram.messenger/Telegram/Telegram Stickers/st.webp").apply {
            parentFile?.let { assertTrue(it.mkdirs()) }
            writeBytes(ByteArray(512))
        }

        val result = MessengerCleanerAnalyzer.analyze(
            rootDirectory = root,
            volumeLabel = "Internal",
            whitelistedPaths = emptySet(),
        )

        val byPath = result.items.associateBy { it.canonicalPath }
        assertEquals(MessengerApp.WHATSAPP_PERSONAL, byPath[WhitelistMatcher.toCanonicalPath(waPersonalImg)]?.messengerApp)
        assertEquals(MessengerApp.WHATSAPP_BUSINESS, byPath[WhitelistMatcher.toCanonicalPath(waBusinessDoc)]?.messengerApp)
        assertEquals(MessengerApp.TELEGRAM, byPath[WhitelistMatcher.toCanonicalPath(telegramClassicVideo)]?.messengerApp)
        assertEquals(MessengerApp.TELEGRAM, byPath[WhitelistMatcher.toCanonicalPath(telegramModernSticker)]?.messengerApp)
        assertEquals(JunkFindingKind.MESSENGER_STICKER, byPath[WhitelistMatcher.toCanonicalPath(telegramModernSticker)]?.kind)
    }

    @Test
    fun `protects Sent subfolder by forcing ScanZone REVIEW and default unchecked`() = runTest {
        val root = tempFolder.newFolder("messenger_sent_root")

        val receivedImg = File(root, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/received.jpg").apply {
            parentFile?.let { assertTrue(it.mkdirs()) }
            writeBytes(ByteArray(1024))
        }
        val sentImg = File(root, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/Sent/camera_original.jpg").apply {
            parentFile?.let { assertTrue(it.mkdirs()) }
            writeBytes(ByteArray(2048))
        }
        val sentDocBusiness = File(root, "WhatsApp Business/Media/WhatsApp Business Documents/Sent/contract.pdf").apply {
            parentFile?.let { assertTrue(it.mkdirs()) }
            writeBytes(ByteArray(2048))
        }

        val result = MessengerCleanerAnalyzer.analyze(
            rootDirectory = root,
            volumeLabel = "Internal",
            whitelistedPaths = emptySet(),
        )

        val byPath = result.items.associateBy { it.canonicalPath }

        val receivedItem = byPath[WhitelistMatcher.toCanonicalPath(receivedImg)]!!
        assertEquals(ScanZone.REVIEW, receivedItem.zone)
        assertFalse(receivedItem.isDefaultChecked)

        val sentItem = byPath[WhitelistMatcher.toCanonicalPath(sentImg)]!!
        assertEquals(ScanZone.REVIEW, sentItem.zone)
        assertEquals(JunkFindingKind.MESSENGER_SENT_MEDIA, sentItem.kind)
        assertFalse(sentItem.isDefaultChecked)
        assertTrue(sentItem.warningReason?.contains("Sent/") == true)

        val sentBusinessItem = byPath[WhitelistMatcher.toCanonicalPath(sentDocBusiness)]!!
        assertEquals(ScanZone.REVIEW, sentBusinessItem.zone)
        assertFalse(sentBusinessItem.isDefaultChecked)
    }

    @Test
    fun `protects primary msgstore and newest dated backup while marking older backups as SAFE`() = runTest {
        val root = tempFolder.newFolder("messenger_backup_root")
        val dbDir = File(root, "Android/media/com.whatsapp/WhatsApp/Databases").apply {
            assertTrue(mkdirs())
        }

        val primaryBackup = File(dbDir, "msgstore.db.crypt15").apply {
            writeBytes(ByteArray(4096))
            assertTrue(setLastModified(1_765_800_000_000L))
        }
        val newestDatedBackup = File(dbDir, "msgstore-2026-12-15.1.db.crypt15").apply {
            writeBytes(ByteArray(4096))
            assertTrue(setLastModified(1_765_700_000_000L))
        }
        val olderBackup1 = File(dbDir, "msgstore-2026-12-10.1.db.crypt15").apply {
            writeBytes(ByteArray(3072))
            assertTrue(setLastModified(1_765_300_000_000L))
        }
        val olderBackup2 = File(dbDir, "msgstore-2026-12-12.1.db.crypt15").apply {
            writeBytes(ByteArray(3072))
            assertTrue(setLastModified(1_765_500_000_000L))
        }

        val result = MessengerCleanerAnalyzer.analyze(
            rootDirectory = root,
            volumeLabel = "Internal",
            whitelistedPaths = emptySet(),
        )

        val paths = result.items.map { it.canonicalPath }.toSet()
        assertFalse(WhitelistMatcher.toCanonicalPath(primaryBackup) in paths)
        assertFalse(WhitelistMatcher.toCanonicalPath(newestDatedBackup) in paths)
        assertTrue(WhitelistMatcher.toCanonicalPath(olderBackup1) in paths)
        assertTrue(WhitelistMatcher.toCanonicalPath(olderBackup2) in paths)
        assertTrue(
            result.items.all {
                it.kind == JunkFindingKind.MESSENGER_OLD_BACKUP &&
                    it.zone == ScanZone.SAFE &&
                    it.isDefaultChecked
            },
        )
    }

    @Test
    fun `classifies voice notes, stickers, and statuses properly and skips nomedia`() = runTest {
        val root = tempFolder.newFolder("messenger_subcat_root")

        val voiceNote = File(root, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes/202650/PTT-01.opus").apply {
            parentFile?.let { assertTrue(it.mkdirs()) }
            writeBytes(ByteArray(1024))
        }
        val sticker = File(root, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Stickers/STK-01.webp").apply {
            parentFile?.let { assertTrue(it.mkdirs()) }
            writeBytes(ByteArray(512))
        }
        val statusPhoto = File(root, "Android/media/com.whatsapp/WhatsApp/Media/.Statuses/status1.jpg").apply {
            parentFile?.let { assertTrue(it.mkdirs()) }
            writeBytes(ByteArray(2048))
        }
        val statusNomedia = File(root, "Android/media/com.whatsapp/WhatsApp/Media/.Statuses/.nomedia").apply {
            writeBytes(ByteArray(0))
        }

        val result = MessengerCleanerAnalyzer.analyze(
            rootDirectory = root,
            volumeLabel = "Internal",
            whitelistedPaths = emptySet(),
        )

        val byPath = result.items.associateBy { it.canonicalPath }
        val vnItem = byPath[WhitelistMatcher.toCanonicalPath(voiceNote)]!!
        assertEquals(JunkFindingKind.MESSENGER_VOICE_NOTE, vnItem.kind)
        assertEquals(PreviewMediaType.AUDIO, vnItem.previewType)
        assertEquals(ScanZone.REVIEW, vnItem.zone)
        assertFalse(vnItem.isDefaultChecked)

        val stickerItem = byPath[WhitelistMatcher.toCanonicalPath(sticker)]!!
        assertEquals(JunkFindingKind.MESSENGER_STICKER, stickerItem.kind)
        assertEquals(ScanZone.REVIEW, stickerItem.zone)
        assertFalse(stickerItem.isDefaultChecked)

        val statusItem = byPath[WhitelistMatcher.toCanonicalPath(statusPhoto)]!!
        assertEquals(JunkFindingKind.MESSENGER_STATUS, statusItem.kind)
        assertEquals(ScanZone.SAFE, statusItem.zone)
        assertTrue(statusItem.isDefaultChecked)

        assertFalse(byPath.containsKey(WhitelistMatcher.toCanonicalPath(statusNomedia)))
    }

    @Test
    fun `keeps received personal media unchecked in REVIEW, keeps cache SAFE checked, and ignores unrelated files folders`() = runTest {
        val root = tempFolder.newFolder("messenger_safety_root")

        // Media pribadi masuk -> WAJIB REVIEW & isDefaultChecked = false
        val waPhoto = File(root, "WhatsApp/Media/WhatsApp Images/IMG-2026.jpg").apply {
            parentFile?.let { assertTrue(it.mkdirs()) }
            writeBytes(ByteArray(1024))
        }
        val waDoc = File(root, "WhatsApp/Media/WhatsApp Documents/laporan.pdf").apply {
            parentFile?.let { assertTrue(it.mkdirs()) }
            writeBytes(ByteArray(2048))
        }
        val waAudio = File(root, "WhatsApp/Media/WhatsApp Audio/rekaman.mp3").apply {
            parentFile?.let { assertTrue(it.mkdirs()) }
            writeBytes(ByteArray(1536))
        }
        val tgFilesDoc = File(root, "Telegram/Telegram Files/kontrak.docx").apply {
            parentFile?.let { assertTrue(it.mkdirs()) }
            writeBytes(ByteArray(2048))
        }
        val tgVoice = File(root, "Telegram/Telegram Audio/pesan_suara.ogg").apply {
            parentFile?.let { assertTrue(it.mkdirs()) }
            writeBytes(ByteArray(1024))
        }

        // Cache / temp sejati -> SAFE & isDefaultChecked = true
        val cacheTmp = File(root, "Telegram/cache/preview_cache.bin").apply {
            parentFile?.let { assertTrue(it.mkdirs()) }
            writeBytes(ByteArray(512))
        }
        val thumbCache = File(root, "WhatsApp/Media/.thumbs/thumb_01.jpg").apply {
            parentFile?.let { assertTrue(it.mkdirs()) }
            writeBytes(ByteArray(256))
        }
        val sharedTemp = File(root, "WhatsApp/.Shared/tmp_upload.dat").apply {
            parentFile?.let { assertTrue(it.mkdirs()) }
            writeBytes(ByteArray(256))
        }

        // Folder bukan resmi yang mengandung kata "files" -> TIDAK boleh tertangkap oleh pencocokan longgar
        val unrelatedFilesFolder = File(root, "Telegram/MyImportantFiles/passport.pdf").apply {
            parentFile?.let { assertTrue(it.mkdirs()) }
            writeBytes(ByteArray(4096))
        }
        val unrelatedProfilesFolder = File(root, "WhatsApp/UserProfiles/avatar.jpg").apply {
            parentFile?.let { assertTrue(it.mkdirs()) }
            writeBytes(ByteArray(1024))
        }

        val result = MessengerCleanerAnalyzer.analyze(
            rootDirectory = root,
            volumeLabel = "Internal",
            whitelistedPaths = emptySet(),
        )
        val byPath = result.items.associateBy { it.canonicalPath }

        for (personalFile in listOf(waPhoto, waDoc, waAudio, tgFilesDoc, tgVoice)) {
            val item = byPath[WhitelistMatcher.toCanonicalPath(personalFile)]!!
            assertEquals("Expected REVIEW for ${personalFile.name}", ScanZone.REVIEW, item.zone)
            assertFalse("Expected default unchecked for ${personalFile.name}", item.isDefaultChecked)
        }

        for (cacheFile in listOf(cacheTmp, thumbCache, sharedTemp)) {
            val item = byPath[WhitelistMatcher.toCanonicalPath(cacheFile)]!!
            assertEquals("Expected SAFE for ${cacheFile.name}", ScanZone.SAFE, item.zone)
            assertTrue("Expected default checked for ${cacheFile.name}", item.isDefaultChecked)
        }

        assertFalse(byPath.containsKey(WhitelistMatcher.toCanonicalPath(unrelatedFilesFolder)))
        assertFalse(byPath.containsKey(WhitelistMatcher.toCanonicalPath(unrelatedProfilesFolder)))
    }
}
