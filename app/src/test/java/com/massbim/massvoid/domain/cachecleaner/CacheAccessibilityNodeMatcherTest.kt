package com.massbim.massvoid.domain.cachecleaner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CacheAccessibilityNodeMatcherTest {

    @Test
    fun `matches Indonesian and English Clear Cache labels while strictly rejecting Clear Data`() {
        val idRoot = AccessibilityNodeSnapshot(
            children = listOf(
                AccessibilityNodeSnapshot(
                    text = "Hapus data",
                    viewIdResourceName = "com.android.settings:id/button1",
                    isClickable = true,
                    isEnabled = true,
                    pathFromRoot = listOf(0),
                ),
                AccessibilityNodeSnapshot(
                    text = "Hapus cache",
                    viewIdResourceName = "com.android.settings:id/button2",
                    isClickable = true,
                    isEnabled = true,
                    pathFromRoot = listOf(1),
                ),
            ),
        )
        val idResult = CacheAccessibilityNodeMatcher.matchAction(idRoot)
        assertEquals(
            CacheNodeMatchResult.ClickClearCache(
                pathFromRoot = listOf(1),
                matchedLabel = "Hapus cache",
            ),
            idResult,
        )

        val enRoot = AccessibilityNodeSnapshot(
            children = listOf(
                AccessibilityNodeSnapshot(
                    text = "Clear storage",
                    viewIdResourceName = "com.android.settings:id/button1",
                    isClickable = true,
                    isEnabled = true,
                    pathFromRoot = listOf(0),
                ),
                AccessibilityNodeSnapshot(
                    text = "Clear cache",
                    viewIdResourceName = "com.android.settings:id/button2",
                    isClickable = true,
                    isEnabled = true,
                    pathFromRoot = listOf(1),
                ),
            ),
        )
        val enResult = CacheAccessibilityNodeMatcher.matchAction(enRoot)
        assertEquals(
            CacheNodeMatchResult.ClickClearCache(
                pathFromRoot = listOf(1),
                matchedLabel = "Clear cache",
            ),
            enResult,
        )
    }

    @Test
    fun `never clicks Clear Data even when placed on button2 resource ID`() {
        val swappedOemScreen = AccessibilityNodeSnapshot(
            children = listOf(
                AccessibilityNodeSnapshot(
                    text = "Hapus semua data",
                    viewIdResourceName = "com.miui.securitycenter:id/button2",
                    isClickable = true,
                    isEnabled = true,
                    pathFromRoot = listOf(0),
                ),
            ),
        )
        val result = CacheAccessibilityNodeMatcher.matchAction(swappedOemScreen)
        assertEquals(CacheNodeMatchResult.NoMatch, result)
    }

    @Test
    fun `matches explicit OEM clear_cache_button View-ID when visible`() {
        val oemScreen = AccessibilityNodeSnapshot(
            children = listOf(
                AccessibilityNodeSnapshot(
                    text = "Paksa berhenti",
                    viewIdResourceName = "com.oplus.safecenter:id/force_stop",
                    isClickable = true,
                    isEnabled = true,
                    pathFromRoot = listOf(0),
                ),
                AccessibilityNodeSnapshot(
                    text = "24.5 MB",
                    contentDescription = "Clear Cache",
                    viewIdResourceName = "com.oplus.safecenter:id/clear_cache_button",
                    isClickable = true,
                    isEnabled = true,
                    pathFromRoot = listOf(1),
                ),
            ),
        )
        val result = CacheAccessibilityNodeMatcher.matchAction(oemScreen)
        assertTrue(result is CacheNodeMatchResult.ClickClearCache)
        assertEquals(listOf(1), (result as CacheNodeMatchResult.ClickClearCache).pathFromRoot)
    }

    @Test
    fun `returns AlreadyClearedOrDisabled immediately when Clear Cache button is disabled`() {
        val zeroCacheScreen = AccessibilityNodeSnapshot(
            children = listOf(
                AccessibilityNodeSnapshot(
                    text = "Hapus data",
                    isEnabled = true,
                    pathFromRoot = listOf(0),
                ),
                AccessibilityNodeSnapshot(
                    text = "Hapus cache",
                    viewIdResourceName = "com.android.settings:id/button2",
                    isEnabled = false,
                    pathFromRoot = listOf(1),
                ),
            ),
        )
        val result = CacheAccessibilityNodeMatcher.matchAction(zeroCacheScreen)
        assertTrue(result is CacheNodeMatchResult.AlreadyClearedOrDisabled)
    }

    @Test
    fun `matches Storage row on App Info screen while ignoring Mobile Data`() {
        val appDetailsScreen = AccessibilityNodeSnapshot(
            children = listOf(
                AccessibilityNodeSnapshot(
                    text = "Data seluler & Wi-Fi",
                    isEnabled = true,
                    pathFromRoot = listOf(0),
                ),
                AccessibilityNodeSnapshot(
                    text = "Penyimpanan & cache",
                    isEnabled = true,
                    pathFromRoot = listOf(1),
                ),
            ),
        )
        val result = CacheAccessibilityNodeMatcher.matchAction(appDetailsScreen)
        assertEquals(
            CacheNodeMatchResult.ClickStorageEntry(
                pathFromRoot = listOf(1),
                matchedLabel = "Penyimpanan & cache",
            ),
            result,
        )
    }

    @Test
    fun `validates supported Settings packages strictly`() {
        assertTrue(CacheAccessibilityNodeMatcher.isSupportedSettingsPackage("com.android.settings"))
        assertTrue(CacheAccessibilityNodeMatcher.isSupportedSettingsPackage("com.miui.securitycenter"))
        assertFalse(CacheAccessibilityNodeMatcher.isSupportedSettingsPackage("com.whatsapp"))
        assertFalse(CacheAccessibilityNodeMatcher.isSupportedSettingsPackage(null))
    }
}
