package com.massvoid.massbim.domain.scanner

import kotlin.math.abs

data class TreemapNodeInput(
    val id: String,
    val label: String,
    val valueBytes: Long,
)

data class TreemapNodeRect(
    val id: String,
    val label: String,
    val valueBytes: Long,
    val fraction: Float,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val area: Float get() = width * height
}

/**
 * Menghitung tata letak peta ruang (Treemap) proporsional memakai pembagian biner
 * seimbang sepanjang sumbu terpanjang sehingga terbebas dari pembagian nol
 * dan seluruh persegi panjang selalu berada di dalam batas kanvas [width x height].
 */
object TreemapLayoutCalculator {

    fun calculateRects(
        items: List<TreemapNodeInput>,
        width: Float,
        height: Float,
    ): List<TreemapNodeRect> {
        if (width <= 0f || height <= 0f || items.isEmpty()) {
            return emptyList()
        }

        val validItems = items
            .filter { it.valueBytes > 0L }
            .sortedByDescending { it.valueBytes }

        if (validItems.isEmpty()) {
            return emptyList()
        }

        val totalBytes = validItems.sumOf { it.valueBytes }
        if (totalBytes <= 0L) {
            return emptyList()
        }

        val results = ArrayList<TreemapNodeRect>(validItems.size)
        subdivide(
            nodes = validItems,
            totalAllBytes = totalBytes,
            left = 0f,
            top = 0f,
            right = width,
            bottom = height,
            out = results,
        )
        return results
    }

    private fun subdivide(
        nodes: List<TreemapNodeInput>,
        totalAllBytes: Long,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        out: MutableList<TreemapNodeRect>,
    ) {
        if (nodes.isEmpty()) return
        if (nodes.size == 1) {
            val item = nodes[0]
            val fraction = (item.valueBytes.toDouble() / totalAllBytes.toDouble())
                .toFloat()
                .coerceIn(0f, 1f)
            out += TreemapNodeRect(
                id = item.id,
                label = item.label,
                valueBytes = item.valueBytes,
                fraction = fraction,
                left = left,
                top = top,
                right = right,
                bottom = bottom,
            )
            return
        }

        val groupTotal = nodes.sumOf { it.valueBytes }
        if (groupTotal <= 0L) return

        val splitIndex = findBalancedSplitIndex(nodes, groupTotal)
        val firstHalf = nodes.subList(0, splitIndex)
        val secondHalf = nodes.subList(splitIndex, nodes.size)

        val firstSum = firstHalf.sumOf { it.valueBytes }
        val ratio = (firstSum.toDouble() / groupTotal.toDouble()).toFloat().coerceIn(0f, 1f)

        val currentWidth = (right - left).coerceAtLeast(0f)
        val currentHeight = (bottom - top).coerceAtLeast(0f)

        if (currentWidth >= currentHeight) {
            val splitX = (left + (currentWidth * ratio)).coerceIn(left, right)
            subdivide(firstHalf, totalAllBytes, left, top, splitX, bottom, out)
            subdivide(secondHalf, totalAllBytes, splitX, top, right, bottom, out)
        } else {
            val splitY = (top + (currentHeight * ratio)).coerceIn(top, bottom)
            subdivide(firstHalf, totalAllBytes, left, top, right, splitY, out)
            subdivide(secondHalf, totalAllBytes, left, splitY, right, bottom, out)
        }
    }

    private fun findBalancedSplitIndex(
        nodes: List<TreemapNodeInput>,
        totalBytes: Long,
    ): Int {
        if (nodes.size <= 2) return 1
        val halfTarget = totalBytes.toDouble() / 2.0
        var runningSum = 0L
        var bestIndex = 1
        var bestDiff = Double.MAX_VALUE

        for (index in 0 until nodes.size - 1) {
            runningSum += nodes[index].valueBytes
            val diff = abs(halfTarget - runningSum.toDouble())
            if (diff < bestDiff) {
                bestDiff = diff
                bestIndex = index + 1
            }
        }
        return bestIndex.coerceIn(1, nodes.size - 1)
    }
}
