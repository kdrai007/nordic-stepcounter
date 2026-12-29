package com.nordic.stepcounter.domain

import com.nordic.stepcounter.data.local.DailyStepEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class StepAnalyticsEngineTest {

    private fun entity(date: String, steps: Int, goal: Int = 6000) = DailyStepEntity(
        date = date,
        steps = steps,
        distanceMeters = steps * 0.75f,
        caloriesKcal = steps * 0.03f,
        activeDurationSeconds = (steps * 60L) / 100L,
        goalSteps = goal
    )

    @Test
    fun calculateStreaks_countsCurrentEndingTodayAndLongestInHistory() {
        val today = LocalDate.of(2026, 11, 20)
        val records = listOf(
            // Earlier 4-day streak (Nov 1..4)
            entity("2026-11-01", 7000, 6000),
            entity("2026-11-02", 6000, 6000),
            entity("2026-11-03", 8200, 6000),
            entity("2026-11-04", 6500, 6000),
            // Gap on Nov 5
            entity("2026-11-05", 2000, 6000),
            // Current 3-day streak ending today (Nov 18..20)
            entity("2026-11-18", 6100, 6000),
            entity("2026-11-19", 9000, 8000),
            entity("2026-11-20", 6000, 6000),
            // Future record should be ignored
            entity("2026-11-21", 12000, 6000)
        )

        val summary = StepAnalyticsEngine.calculateStreaks(records, today, fallbackGoal = 6000)

        assertEquals(3, summary.currentStreakDays)
        assertEquals(4, summary.longestStreakDays)
        assertEquals(7, summary.goalHitsInWindow)
        assertEquals(30, summary.windowTotalDays)
    }

    @Test
    fun calculateStreaks_keepsCurrentStreakAliveWhenTodayStillInProgress() {
        val today = LocalDate.of(2026, 11, 20)
        val records = listOf(
            entity("2026-11-17", 6500, 6000),
            entity("2026-11-18", 7000, 6000),
            entity("2026-11-19", 6200, 6000),
            entity("2026-11-20", 1500, 6000) // today in progress
        )

        val summary = StepAnalyticsEngine.calculateStreaks(records, today, fallbackGoal = 6000)

        assertEquals(3, summary.currentStreakDays)
        assertEquals(3, summary.longestStreakDays)
        assertEquals(3, summary.goalHitsInWindow)
    }

    @Test
    fun calculateStreaks_resetsCurrentStreakWhenYesterdayAndTodayMissed() {
        val today = LocalDate.of(2026, 11, 20)
        val records = listOf(
            entity("2026-11-17", 7000, 6000),
            entity("2026-11-18", 7000, 6000),
            entity("2026-11-19", 1000, 6000),
            entity("2026-11-20", 500, 6000)
        )

        val summary = StepAnalyticsEngine.calculateStreaks(records, today, fallbackGoal = 6000)

        assertEquals(0, summary.currentStreakDays)
        assertEquals(2, summary.longestStreakDays)
    }

    @Test
    fun calculateStreaks_handlesEmptyRecordsAndFallbackGoal() {
        val today = LocalDate.of(2026, 11, 20)
        val emptySummary = StepAnalyticsEngine.calculateStreaks(emptyList(), today, fallbackGoal = 6000)
        assertEquals(0, emptySummary.currentStreakDays)
        assertEquals(0, emptySummary.longestStreakDays)
        assertEquals(0, emptySummary.goalHitsInWindow)
        assertEquals(30, emptySummary.windowTotalDays)

        val zeroGoalRecord = listOf(entity("2026-11-20", 5500, goal = 0))
        val fallbackSummary = StepAnalyticsEngine.calculateStreaks(zeroGoalRecord, today, fallbackGoal = 5000)
        assertEquals(1, fallbackSummary.currentStreakDays)
    }

    @Test
    fun calculateGoalHitRate_countsHitsAcrossInclusiveRange() {
        val records = listOf(
            entity("2026-11-10", 6000, 6000),
            entity("2026-11-11", 5999, 6000),
            entity("2026-11-13", 8000, 7500),
            entity("2026-11-14", 7000, 0) // uses fallback 7000 -> hit
        ).associateBy { it.date }

        val (hits, total) = StepAnalyticsEngine.calculateGoalHitRate(
            recordsByDate = records,
            startDate = LocalDate.of(2026, 11, 10),
            endDate = LocalDate.of(2026, 11, 16),
            fallbackGoal = 7000
        )

        assertEquals(3, hits)
        assertEquals(7, total)

        assertEquals(
            0 to 0,
            StepAnalyticsEngine.calculateGoalHitRate(
                recordsByDate = records,
                startDate = LocalDate.of(2026, 11, 16),
                endDate = LocalDate.of(2026, 11, 10),
                fallbackGoal = 6000
            )
        )
    }

    @Test
    fun calculateWindowDailyAverage_handlesCurrentAndPagedPastWindows() {
        val today = LocalDate.of(2026, 11, 20)
        val records = listOf(
            entity("2026-11-10", 10000),
            entity("2026-11-11", 4000),
            // Nov 12 skipped -> 0
            entity("2026-11-13", 7000),
            entity("2026-11-18", 6000),
            entity("2026-11-19", 8000),
            entity("2026-11-20", 1200)
        ).associateBy { it.date }

        // Paged past window: Nov 10..Nov 13 (4 completed days: (10000 + 4000 + 0 + 7000) / 4 = 5250)
        val pastAvg = StepAnalyticsEngine.calculateWindowDailyAverage(
            today = today,
            startDate = LocalDate.of(2026, 11, 10),
            endDate = LocalDate.of(2026, 11, 13),
            recordsByDate = records,
            earliestRecordDateStr = "2026-11-10",
            todaySteps = 1200
        )
        assertEquals(5250, pastAvg)

        // Current window: Nov 18..Nov 20 -> excludes today (incomplete), averages Nov 18 & 19 = 7000
        val currentAvg = StepAnalyticsEngine.calculateWindowDailyAverage(
            today = today,
            startDate = LocalDate.of(2026, 11, 18),
            endDate = today,
            recordsByDate = records,
            earliestRecordDateStr = "2026-11-10",
            todaySteps = 1200
        )
        assertEquals(7000, currentAvg)

        // Day-one user: earliest is today -> returns todaySteps
        val dayOneAvg = StepAnalyticsEngine.calculateWindowDailyAverage(
            today = today,
            startDate = today.minusDays(6),
            endDate = today,
            recordsByDate = mapOf("2026-11-20" to entity("2026-11-20", 1200)),
            earliestRecordDateStr = "2026-11-20",
            todaySteps = 1200
        )
        assertEquals(1200, dayOneAvg)

        // Past window entirely before earliest record -> 0
        val beforeEarliestAvg = StepAnalyticsEngine.calculateWindowDailyAverage(
            today = today,
            startDate = LocalDate.of(2026, 10, 1),
            endDate = LocalDate.of(2026, 10, 7),
            recordsByDate = records,
            earliestRecordDateStr = "2026-11-10",
            todaySteps = 1200
        )
        assertEquals(0, beforeEarliestAvg)
    }

    @Test
    fun buildHeatmapRatios_clampsBetweenZeroAndOnePointFiveInChronologicalOrder() {
        val endDate = LocalDate.of(2026, 11, 20)
        val records = listOf(
            entity("2026-11-18", 3000, 6000),  // 0.5
            entity("2026-11-19", 12000, 6000), // 2.0 -> clamped to 1.5
            entity("2026-11-20", 6000, 0)      // fallback 6000 -> 1.0
        ).associateBy { it.date }

        val ratios = StepAnalyticsEngine.buildHeatmapRatios(
            recordsByDate = records,
            endDate = endDate,
            days = 4,
            fallbackGoal = 6000
        )

        assertEquals(
            listOf(
                LocalDate.of(2026, 11, 17),
                LocalDate.of(2026, 11, 18),
                LocalDate.of(2026, 11, 19),
                LocalDate.of(2026, 11, 20)
            ),
            ratios.keys.toList()
        )
        assertEquals(0f, ratios.getValue(LocalDate.of(2026, 11, 17)), 0.001f)
        assertEquals(0.5f, ratios.getValue(LocalDate.of(2026, 11, 18)), 0.001f)
        assertEquals(1.5f, ratios.getValue(LocalDate.of(2026, 11, 19)), 0.001f)
        assertEquals(1.0f, ratios.getValue(LocalDate.of(2026, 11, 20)), 0.001f)

        assertTrue(StepAnalyticsEngine.buildHeatmapRatios(records, endDate, days = 0, fallbackGoal = 6000).isEmpty())
    }
}
