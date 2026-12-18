package com.massbim.massvoid.domain.scanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThermalThrottleMonitorTest {

    @Test
    fun `returns zero delay when thermal status is normal and power save is off`() {
        val delayMs = ThermalThrottleMonitor.computeAdaptiveDelayMs(
            thermalLevel = ThermalLevel.NORMAL,
            isPowerSaveMode = false,
            filesInBatch = 64,
        )
        assertEquals(0L, delayMs)
    }

    @Test
    fun `applies adaptive delay when power save mode is active even at normal temperature`() {
        val delayMs = ThermalThrottleMonitor.computeAdaptiveDelayMs(
            thermalLevel = ThermalLevel.NORMAL,
            isPowerSaveMode = true,
            filesInBatch = 64,
        )
        assertTrue(delayMs > 0L)
    }

    @Test
    fun `increases adaptive delay monotonically across thermal severity levels`() {
        val normal = ThermalThrottleMonitor.computeAdaptiveDelayMs(ThermalLevel.NORMAL, false)
        val moderate = ThermalThrottleMonitor.computeAdaptiveDelayMs(ThermalLevel.MODERATE, false)
        val severe = ThermalThrottleMonitor.computeAdaptiveDelayMs(ThermalLevel.SEVERE, false)
        val critical = ThermalThrottleMonitor.computeAdaptiveDelayMs(ThermalLevel.CRITICAL, false)

        assertTrue(normal < moderate)
        assertTrue(moderate < severe)
        assertTrue(severe < critical)
        assertTrue(critical <= 120L)
    }

    @Test
    fun `returns zero delay for empty batch`() {
        val delayMs = ThermalThrottleMonitor.computeAdaptiveDelayMs(
            thermalLevel = ThermalLevel.CRITICAL,
            isPowerSaveMode = true,
            filesInBatch = 0,
        )
        assertEquals(0L, delayMs)
    }
}
