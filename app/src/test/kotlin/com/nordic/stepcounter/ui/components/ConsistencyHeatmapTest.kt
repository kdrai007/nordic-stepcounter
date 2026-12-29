package com.nordic.stepcounter.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale

class ConsistencyHeatmapTest {

    @Test
    fun heatmapTierForRatio_handlesAllBoundariesAndInvalidValues() {
        assertEquals(HeatmapTier.EMPTY, heatmapTierForRatio(null))
        assertEquals(HeatmapTier.EMPTY, heatmapTierForRatio(0f))
        assertEquals(HeatmapTier.EMPTY, heatmapTierForRatio(-0.5f))
        assertEquals(HeatmapTier.EMPTY, heatmapTierForRatio(Float.NaN))
        assertEquals(HeatmapTier.EMPTY, heatmapTierForRatio(Float.POSITIVE_INFINITY))

        assertEquals(HeatmapTier.LOW, heatmapTierForRatio(0.01f))
        assertEquals(HeatmapTier.LOW, heatmapTierForRatio(0.499f))

        assertEquals(HeatmapTier.MEDIUM, heatmapTierForRatio(0.50f))
        assertEquals(HeatmapTier.MEDIUM, heatmapTierForRatio(0.999f))

        assertEquals(HeatmapTier.GOAL_MET, heatmapTierForRatio(1.0f))
        assertEquals(HeatmapTier.GOAL_MET, heatmapTierForRatio(1.75f))
    }

    @Test
    fun buildHeatmapGrid_alignsColumnsMondayToSundayAndMasksFutureDates() {
        // Wednesday 2026-11-11
        val endDate = LocalDate.of(2026, 11, 11)
        val grid = buildHeatmapGrid(endDate = endDate, weeks = 12)

        assertEquals(12, grid.size)
        grid.forEach { col -> assertEquals(7, col.size) }

        // First cell is always a Monday
        val firstDate = grid.first().first()!!
        assertEquals(DayOfWeek.MONDAY, firstDate.dayOfWeek)

        // Last column: Mon..Wed populated, Thu..Sun masked null
        val lastWeek = grid.last()
        assertEquals(LocalDate.of(2026, 11, 9), lastWeek[0])
        assertEquals(LocalDate.of(2026, 11, 10), lastWeek[1])
        assertEquals(endDate, lastWeek[2])
        assertNull(lastWeek[3])
        assertNull(lastWeek[4])
        assertNull(lastWeek[5])
        assertNull(lastWeek[6])
    }

    @Test
    fun buildHeatmapGrid_coercesNonPositiveWeeksToOne() {
        val endDate = LocalDate.of(2026, 11, 15) // Sunday
        val grid = buildHeatmapGrid(endDate = endDate, weeks = 0)
        assertEquals(1, grid.size)
        assertEquals(7, grid.first().size)
        assertEquals(LocalDate.of(2026, 11, 9), grid.first().first())
        assertEquals(endDate, grid.first().last())
    }

    @Test
    fun computeHeatmapMonthLabels_avoidsAdjacentOverlap() {
        val endDate = LocalDate.of(2026, 11, 11)
        val grid = buildHeatmapGrid(endDate = endDate, weeks = 12)
        val labels = computeHeatmapMonthLabels(grid, Locale.US)

        assertEquals(12, labels.size)
        val labeledIndices = labels.mapIndexedNotNull { idx, label -> if (label != null) idx else null }
        assertTrue(labeledIndices.isNotEmpty())
        for (i in 1 until labeledIndices.size) {
            assertTrue(labeledIndices[i] - labeledIndices[i - 1] >= 2)
        }
    }
}
