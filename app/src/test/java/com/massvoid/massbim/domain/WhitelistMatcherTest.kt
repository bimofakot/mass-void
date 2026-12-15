package com.massvoid.massbim.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WhitelistMatcherTest {

    @Test
    fun `matches exact whitelisted path`() {
        val whitelist = setOf("/storage/emulated/0/Foto", "/sdcard/App")

        assertTrue(WhitelistMatcher.isWhitelisted("/storage/emulated/0/Foto", whitelist))
        assertTrue(WhitelistMatcher.isWhitelisted("/sdcard/App", whitelist))
    }

    @Test
    fun `matches multi-level nested subfolders inside whitelisted path`() {
        val whitelist = setOf("/storage/emulated/0/Foto", "/sdcard/App")

        assertTrue(WhitelistMatcher.isWhitelisted("/storage/emulated/0/Foto/Liburan", whitelist))
        assertTrue(
            WhitelistMatcher.isWhitelisted(
                "/storage/emulated/0/Foto/2026/Desember/IMG_001.jpg",
                whitelist,
            ),
        )
        assertTrue(WhitelistMatcher.isWhitelisted("/sdcard/App/cache/sub/item.dat", whitelist))
    }

    @Test
    fun `rejects false prefix collisions across sibling folder names`() {
        val whitelist = setOf("/sdcard/App", "/storage/emulated/0/Foto")

        assertFalse(WhitelistMatcher.isWhitelisted("/sdcard/AppData", whitelist))
        assertFalse(WhitelistMatcher.isWhitelisted("/sdcard/AppData/sub/file.txt", whitelist))
        assertFalse(WhitelistMatcher.isWhitelisted("/storage/emulated/0/FotoLama", whitelist))
        assertFalse(WhitelistMatcher.isWhitelisted("/storage/emulated/0/FotoLama/2025/a.jpg", whitelist))
        assertFalse(WhitelistMatcher.isWhitelisted("/sdcard/Other", whitelist))
    }

    @Test
    fun `normalizes trailing and redundant slashes consistently`() {
        val whitelist = setOf("/storage/emulated/0/Documents///")

        assertEquals("/storage/emulated/0/Documents", WhitelistMatcher.normalizePath("/storage/emulated/0/Documents///"))
        assertTrue(WhitelistMatcher.isWhitelisted("/storage/emulated/0/Documents", whitelist))
        assertTrue(WhitelistMatcher.isWhitelisted("/storage/emulated/0/Documents/Laporan.pdf", whitelist))
        assertFalse(WhitelistMatcher.isWhitelisted("/storage/emulated/0/DocumentsBackup", whitelist))
    }

    @Test
    fun `handles blank paths and empty whitelist safely`() {
        assertFalse(WhitelistMatcher.isWhitelisted("", setOf("/sdcard/App")))
        assertFalse(WhitelistMatcher.isWhitelisted("   ", setOf("/sdcard/App")))
        assertFalse(WhitelistMatcher.isWhitelisted("/sdcard/App", emptySet()))
        assertFalse(WhitelistMatcher.isWhitelisted("/sdcard/App", setOf("", "   ")))
    }
}
