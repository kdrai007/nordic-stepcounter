package com.nordic.stepcounter.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SwissBarChartTest {

    @Test
    fun computeBarIndexFromX_returnsNullWhenEmpty() {
        val index = computeBarIndexFromX(
            x = 100f,
            canvasWidthPx = 400f,
            barCount = 0,
            compactSpacingPx = 3f,
            regularSpacingPx = 8f,
            maxBarWidthPx = 36f
        )
        assertNull(index)
    }

    @Test
    fun computeBarIndexFromX_clampsOutOfBoundsToFirstAndLast() {
        val first = computeBarIndexFromX(
            x = -50f,
            canvasWidthPx = 400f,
            barCount = 7,
            compactSpacingPx = 3f,
            regularSpacingPx = 8f,
            maxBarWidthPx = 36f
        )
        val last = computeBarIndexFromX(
            x = 999f,
            canvasWidthPx = 400f,
            barCount = 7,
            compactSpacingPx = 3f,
            regularSpacingPx = 8f,
            maxBarWidthPx = 36f
        )
        assertEquals(0, first)
        assertEquals(6, last)
    }

    @Test
    fun computeBarIndexFromX_mapsExactBarCentersForWeeklyAndMonthlyCharts() {
        for (barCount in listOf(7, 24, 30)) {
            val canvasWidth = 360f
            val compactSpacing = 3f
            val regularSpacing = 8f
            val maxBarWidth = 36f
            val geometry = computeBarGeometry(
                canvasWidthPx = canvasWidth,
                barCount = barCount,
                compactSpacingPx = compactSpacing,
                regularSpacingPx = regularSpacing,
                maxBarWidthPx = maxBarWidth
            )
            for (expectedIdx in 0 until barCount) {
                val centerX = geometry.startOffset +
                    expectedIdx * (geometry.barWidth + geometry.spacing) +
                    geometry.barWidth / 2f
                val actualIdx = computeBarIndexFromX(
                    x = centerX,
                    canvasWidthPx = canvasWidth,
                    barCount = barCount,
                    compactSpacingPx = compactSpacing,
                    regularSpacingPx = regularSpacing,
                    maxBarWidthPx = maxBarWidth
                )
                assertEquals("barCount=$barCount centerX=$centerX", expectedIdx, actualIdx)
            }
        }
    }

    @Test
    fun computeBarGeometry_usesCompactSpacingAbove15Bars() {
        val weekly = computeBarGeometry(
            canvasWidthPx = 400f,
            barCount = 7,
            compactSpacingPx = 3f,
            regularSpacingPx = 8f,
            maxBarWidthPx = 36f
        )
        val monthly = computeBarGeometry(
            canvasWidthPx = 400f,
            barCount = 30,
            compactSpacingPx = 3f,
            regularSpacingPx = 8f,
            maxBarWidthPx = 36f
        )
        assertEquals(8f, weekly.spacing, 0.001f)
        assertEquals(3f, monthly.spacing, 0.001f)
        assertTrue(weekly.startOffset > 0f)
    }
}
