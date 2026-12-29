package com.nordic.stepcounter.domain

import com.nordic.stepcounter.data.local.DailyStepEntity
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class StreakSummary(
    val currentStreakDays: Int,
    val longestStreakDays: Int,
    val goalHitsInWindow: Int,
    val windowTotalDays: Int
)

/**
 * Pure domain analytics engine for streaks, goal hit rates, paged daily averages,
 * and calendar heatmap intensity ratios.
 */
object StepAnalyticsEngine {
    private const val DEFAULT_STREAK_WINDOW_DAYS = 30
    private const val MAX_HEATMAP_RATIO = 1.5f

    /**
     * Calculates current streak (consecutive goal-meeting days ending today, or ending yesterday
     * if today is still in progress), longest historical streak, and goal hit counts for the
     * trailing window ending on [today].
     */
    fun calculateStreaks(
        records: List<DailyStepEntity>,
        today: LocalDate,
        fallbackGoal: Int,
        windowDays: Int = DEFAULT_STREAK_WINDOW_DAYS
    ): StreakSummary {
        val safeFallbackGoal = fallbackGoal.coerceAtLeast(1)
        val safeWindowDays = windowDays.coerceAtLeast(1)

        val validByDate = LinkedHashMap<LocalDate, DailyStepEntity>(records.size)
        val recordsByIsoDate = HashMap<String, DailyStepEntity>(records.size)

        for (record in records) {
            val parsed = parseIsoDate(record.date) ?: continue
            if (parsed.isAfter(today)) continue
            validByDate[parsed] = record
            recordsByIsoDate[record.date] = record
        }

        val goalMetDates = HashSet<LocalDate>()
        for ((date, record) in validByDate) {
            if (meetsGoal(record, safeFallbackGoal)) {
                goalMetDates.add(date)
            }
        }

        val currentStreak = computeCurrentStreak(goalMetDates, today)
        val longestStreak = computeLongestStreak(goalMetDates)

        val windowStart = today.minusDays((safeWindowDays - 1).toLong())
        val (goalHitsInWindow, windowTotalDays) = calculateGoalHitRate(
            recordsByDate = recordsByIsoDate,
            startDate = windowStart,
            endDate = today,
            fallbackGoal = safeFallbackGoal
        )

        return StreakSummary(
            currentStreakDays = currentStreak,
            longestStreakDays = longestStreak,
            goalHitsInWindow = goalHitsInWindow,
            windowTotalDays = windowTotalDays
        )
    }

    /**
     * Counts how many calendar days in [[startDate], [endDate]] met their step goal
     * out of the total number of days in the inclusive date range.
     */
    fun calculateGoalHitRate(
        recordsByDate: Map<String, DailyStepEntity>,
        startDate: LocalDate,
        endDate: LocalDate,
        fallbackGoal: Int
    ): Pair<Int, Int> {
        if (startDate.isAfter(endDate)) return 0 to 0
        val safeFallbackGoal = fallbackGoal.coerceAtLeast(1)
        var hits = 0
        var totalDays = 0
        var cursor = startDate
        while (!cursor.isAfter(endDate)) {
            totalDays++
            val record = recordsByDate[cursor.toString()]
            if (record != null && meetsGoal(record, safeFallbackGoal)) {
                hits++
            }
            cursor = cursor.plusDays(1)
        }
        return hits to totalDays
    }

    /**
     * Computes the daily average for an arbitrary inclusive date window [[startDate], [endDate]].
     *
     * - For past windows ([endDate] < [today]): averages across all days from `max(startDate, earliest)`
     *   through [endDate], counting missing days as 0 steps (returning 0 if the window precedes all records).
     * - For current windows ([endDate] >= [today]): excludes today's still-incomplete row whenever at
     *   least one completed prior day exists in the window; falls back to [todaySteps] on day one.
     */
    fun calculateWindowDailyAverage(
        today: LocalDate,
        startDate: LocalDate,
        endDate: LocalDate,
        recordsByDate: Map<String, DailyStepEntity>,
        earliestRecordDateStr: String,
        todaySteps: Int
    ): Int {
        if (startDate.isAfter(endDate)) return 0

        val earliest = earliestRecordDateStr
            .takeIf { it.isNotBlank() }
            ?.let(::parseIsoDate)
            ?: today
        val effectiveStart = if (earliest.isAfter(startDate)) earliest else startDate

        if (endDate.isBefore(today)) {
            if (effectiveStart.isAfter(endDate)) return 0
            return averageOverInclusiveRange(effectiveStart, endDate, recordsByDate)
        }

        val yesterday = today.minusDays(1)
        if (effectiveStart.isAfter(yesterday)) {
            return if (!today.isBefore(startDate) && !today.isAfter(endDate)) {
                todaySteps.coerceAtLeast(0)
            } else {
                0
            }
        }

        return averageOverInclusiveRange(effectiveStart, yesterday, recordsByDate)
    }

    /**
     * Builds an ordered map of the trailing [days] ending on [endDate] (inclusive) to their
     * goal completion ratios clamped to `[0f, 1.5f]`.
     */
    fun buildHeatmapRatios(
        recordsByDate: Map<String, DailyStepEntity>,
        endDate: LocalDate,
        days: Int,
        fallbackGoal: Int
    ): Map<LocalDate, Float> {
        if (days <= 0) return emptyMap()
        val safeFallbackGoal = fallbackGoal.coerceAtLeast(1)
        val startDate = endDate.minusDays((days - 1).toLong())
        val result = LinkedHashMap<LocalDate, Float>(days)

        var cursor = startDate
        while (!cursor.isAfter(endDate)) {
            val record = recordsByDate[cursor.toString()]
            val ratio = if (record == null) {
                0f
            } else {
                val goal = effectiveGoal(record, safeFallbackGoal)
                (record.steps.coerceAtLeast(0).toFloat() / goal.toFloat()).coerceIn(0f, MAX_HEATMAP_RATIO)
            }
            result[cursor] = ratio
            cursor = cursor.plusDays(1)
        }

        return result
    }

    private fun averageOverInclusiveRange(
        start: LocalDate,
        end: LocalDate,
        recordsByDate: Map<String, DailyStepEntity>
    ): Int {
        val dayCount = (ChronoUnit.DAYS.between(start, end) + 1L).coerceAtLeast(1L)
        var totalSteps = 0L
        var cursor = start
        while (!cursor.isAfter(end)) {
            totalSteps += (recordsByDate[cursor.toString()]?.steps?.coerceAtLeast(0) ?: 0).toLong()
            cursor = cursor.plusDays(1)
        }
        return (totalSteps / dayCount).toInt()
    }

    private fun computeCurrentStreak(goalMetDates: Set<LocalDate>, today: LocalDate): Int {
        val anchor = when {
            goalMetDates.contains(today) -> today
            goalMetDates.contains(today.minusDays(1)) -> today.minusDays(1)
            else -> return 0
        }
        var streak = 0
        var cursor = anchor
        while (goalMetDates.contains(cursor)) {
            streak++
            cursor = cursor.minusDays(1)
        }
        return streak
    }

    private fun computeLongestStreak(goalMetDates: Set<LocalDate>): Int {
        if (goalMetDates.isEmpty()) return 0
        val sorted = goalMetDates.sorted()
        var longest = 0
        var current = 0
        var previous: LocalDate? = null
        for (date in sorted) {
            if (previous != null && date == previous.plusDays(1)) {
                current++
            } else {
                current = 1
            }
            if (current > longest) {
                longest = current
            }
            previous = date
        }
        return longest
    }

    private fun effectiveGoal(record: DailyStepEntity, safeFallbackGoal: Int): Int =
        if (record.goalSteps > 0) record.goalSteps else safeFallbackGoal

    private fun meetsGoal(record: DailyStepEntity, safeFallbackGoal: Int): Boolean =
        record.steps >= effectiveGoal(record, safeFallbackGoal)

    private fun parseIsoDate(raw: String): LocalDate? =
        runCatching { LocalDate.parse(raw) }.getOrNull()
}
