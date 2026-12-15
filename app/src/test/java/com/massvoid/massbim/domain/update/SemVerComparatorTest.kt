package com.massvoid.massbim.domain.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SemVerComparatorTest {

    @Test
    fun `strips v prefix and compares numeric versions accurately`() {
        assertTrue(SemVerComparator.isNewerVersion("v0.5.0", "0.4.1"))
        assertTrue(SemVerComparator.isNewerVersion("V0.10.0", "v0.9.0"))
        assertTrue(SemVerComparator.isNewerVersion("1.0.0", "0.9.9"))
        assertTrue(SemVerComparator.isNewerVersion("v0.4.2", "0.4.1"))
    }

    @Test
    fun `rejects equal or older versions`() {
        assertFalse(SemVerComparator.isNewerVersion("v0.4.1", "0.4.1"))
        assertFalse(SemVerComparator.isNewerVersion("0.4.0", "0.4.1"))
        assertFalse(SemVerComparator.isNewerVersion("v0.9.0", "0.10.0"))
    }

    @Test
    fun `handles major minor without explicit patch and pre-release tags`() {
        assertEquals(SemVer(1, 2, 0), SemVerComparator.parse("v1.2"))
        assertEquals(SemVer(0, 5, 0), SemVerComparator.parse("v0.5.0-rc1"))
        assertTrue(SemVerComparator.isNewerVersion("v1.2", "1.1.9"))
    }

    @Test
    fun `returns null and false safely for invalid version strings`() {
        assertNull(SemVerComparator.parse(""))
        assertNull(SemVerComparator.parse("release-latest"))
        assertFalse(SemVerComparator.isNewerVersion("invalid", "0.4.1"))
        assertFalse(SemVerComparator.isNewerVersion("0.5.0", "invalid"))
    }
}
