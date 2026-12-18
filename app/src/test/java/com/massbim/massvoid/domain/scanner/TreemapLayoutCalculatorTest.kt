package com.massbim.massvoid.domain.scanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TreemapLayoutCalculatorTest {

    @Test
    fun `calculates proportional rects within canvas bounds without overflow`() {
        val inputs = listOf(
            TreemapNodeInput("dcim", "DCIM & Foto", 500_000_000L),
            TreemapNodeInput("download", "Download", 250_000_000L),
            TreemapNodeInput("documents", "Documents", 150_000_000L),
            TreemapNodeInput("other", "Lainnya", 100_000_000L),
        )

        val width = 800f
        val height = 400f
        val rects = TreemapLayoutCalculator.calculateRects(inputs, width, height)

        assertEquals(4, rects.size)

        val totalCanvasArea = width * height
        val sumRectAreas = rects.sumOf { it.area.toDouble() }
        assertEquals(totalCanvasArea.toDouble(), sumRectAreas, 1.0)

        val sumFractions = rects.sumOf { it.fraction.toDouble() }
        assertEquals(1.0, sumFractions, 0.001)

        for (rect in rects) {
            assertTrue(rect.left >= 0f)
            assertTrue(rect.top >= 0f)
            assertTrue(rect.right <= width + 0.01f)
            assertTrue(rect.bottom <= height + 0.01f)
            assertTrue(rect.width > 0f)
            assertTrue(rect.height > 0f)
        }
    }

    @Test
    fun `handles zero-byte items and empty inputs without division by zero`() {
        assertTrue(TreemapLayoutCalculator.calculateRects(emptyList(), 800f, 400f).isEmpty())
        assertTrue(
            TreemapLayoutCalculator.calculateRects(
                listOf(
                    TreemapNodeInput("empty1", "Kosong A", 0L),
                    TreemapNodeInput("empty2", "Kosong B", -10L),
                ),
                width = 800f,
                height = 400f,
            ).isEmpty(),
        )
        assertTrue(
            TreemapLayoutCalculator.calculateRects(
                listOf(TreemapNodeInput("dcim", "DCIM", 1000L)),
                width = 0f,
                height = 400f,
            ).isEmpty(),
        )
    }

    @Test
    fun `single positive item fills full canvas area`() {
        val rects = TreemapLayoutCalculator.calculateRects(
            items = listOf(
                TreemapNodeInput("zero", "Kosong", 0L),
                TreemapNodeInput("dcim", "DCIM & Foto", 2_000_000L),
            ),
            width = 600f,
            height = 300f,
        )

        assertEquals(1, rects.size)
        val only = rects.first()
        assertEquals("dcim", only.id)
        assertEquals(1f, only.fraction, 0.0001f)
        assertEquals(180_000f, only.area, 0.5f)
    }
}
