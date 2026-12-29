package com.nordic.stepcounter.domain.backup

import com.nordic.stepcounter.data.local.DailyStepEntity
import com.nordic.stepcounter.domain.StepCalculationEngine
import com.nordic.stepcounter.domain.UnitSystem
import java.util.Locale

/**
 * Pure RFC 4180 CSV exporter for daily step records.
 */
object CsvExporter {
    const val HEADER = "date,steps,goal_steps,distance,distance_unit,calories_kcal,active_minutes"
    private const val CRLF = "\r\n"

    fun exportDailyCsv(daily: List<DailyStepEntity>, unitSystem: UnitSystem): String {
        val sorted = daily.sortedBy { it.date }
        val distanceUnit = when (unitSystem) {
            UnitSystem.METRIC -> "km"
            UnitSystem.IMPERIAL -> "mi"
        }

        val builder = StringBuilder()
        builder.append(HEADER)

        for (record in sorted) {
            val distanceKm = (record.distanceMeters.takeIf { it.isFinite() && it >= 0f } ?: 0f) / 1000f
            val distanceValue = when (unitSystem) {
                UnitSystem.METRIC -> distanceKm
                UnitSystem.IMPERIAL -> StepCalculationEngine.kmToMiles(distanceKm)
            }
            val calories = record.caloriesKcal.takeIf { it.isFinite() && it >= 0f } ?: 0f
            val activeMinutes = record.activeDurationSeconds.coerceAtLeast(0L) / 60L

            builder.append(CRLF)
            builder.append(escapeField(record.date))
            builder.append(',')
            builder.append(record.steps.coerceAtLeast(0))
            builder.append(',')
            builder.append(record.goalSteps.coerceAtLeast(0))
            builder.append(',')
            builder.append(String.format(Locale.US, "%.2f", distanceValue))
            builder.append(',')
            builder.append(distanceUnit)
            builder.append(',')
            builder.append(String.format(Locale.US, "%.1f", calories))
            builder.append(',')
            builder.append(activeMinutes)
        }

        return builder.toString()
    }

    internal fun escapeField(value: String): String {
        val needsQuoting = value.any { it == ',' || it == '"' || it == '\r' || it == '\n' }
        if (!needsQuoting) return value
        return buildString(value.length + 2) {
            append('"')
            for (ch in value) {
                if (ch == '"') append("\"\"") else append(ch)
            }
            append('"')
        }
    }
}
