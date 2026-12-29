package com.nordic.stepcounter.domain.backup

import com.nordic.stepcounter.data.local.DailyStepEntity
import com.nordic.stepcounter.domain.UnitSystem
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class CsvExporterTest {

    @Test
    fun exportDailyCsv_metricSortsAscendingAndFormatsCorrectly() {
        val records = listOf(
            DailyStepEntity("2026-11-25", 10000, 7500f, 315.5f, 6000L, 8000),
            DailyStepEntity("2026-11-23", 4000, 2900f, 121.8f, 2450L, 6000),
            DailyStepEntity("2026-11-24", 0, 0f, 0f, 0L, 6000)
        )

        val csv = CsvExporter.exportDailyCsv(records, UnitSystem.METRIC)
        val lines = csv.split("\r\n")

        assertEquals(4, lines.size)
        assertEquals("date,steps,goal_steps,distance,distance_unit,calories_kcal,active_minutes", lines[0])
        assertEquals("2026-11-23,4000,6000,2.90,km,121.8,40", lines[1])
        assertEquals("2026-11-24,0,6000,0.00,km,0.0,0", lines[2])
        assertEquals("2026-11-25,10000,8000,7.50,km,315.5,100", lines[3])
    }

    @Test
    fun exportDailyCsv_imperialConvertsDistanceToMiles() {
        val records = listOf(
            DailyStepEntity("2026-11-25", 10000, 10000f, 420.0f, 5400L, 10000)
        )

        val csv = CsvExporter.exportDailyCsv(records, UnitSystem.IMPERIAL)
        val lines = csv.split("\r\n")

        assertEquals(2, lines.size)
        assertEquals("2026-11-25,10000,10000,6.21,mi,420.0,90", lines[1])
    }

    @Test
    fun exportDailyCsv_emptyListProducesHeaderOnlyAndRespectsLocaleIndependence() {
        val previousLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            assertEquals(
                CsvExporter.HEADER,
                CsvExporter.exportDailyCsv(emptyList(), UnitSystem.METRIC)
            )

            val csv = CsvExporter.exportDailyCsv(
                listOf(DailyStepEntity("2026-11-25", 1500, 1125f, 47.25f, 900L, 6000)),
                UnitSystem.METRIC
            )
            val dataLine = csv.split("\r\n")[1]
            assertEquals("2026-11-25,1500,6000,1.13,km,47.3,15", dataLine)
        } finally {
            Locale.setDefault(previousLocale)
        }
    }

    @Test
    fun escapeField_followsRfc4180QuotingRules() {
        assertEquals("2026-11-25", CsvExporter.escapeField("2026-11-25"))
        assertEquals("\"a,b\"", CsvExporter.escapeField("a,b"))
        assertEquals("\"a\"\"b\"", CsvExporter.escapeField("a\"b"))
        assertEquals("\"line1\nline2\"", CsvExporter.escapeField("line1\nline2"))
    }
}
