package com.nordic.stepcounter.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nordic.stepcounter.R
import com.nordic.stepcounter.ui.theme.LocalStepPalette
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.roundToInt

internal enum class HeatmapTier {
    EMPTY,
    LOW,
    MEDIUM,
    GOAL_MET
}

internal fun heatmapTierForRatio(ratio: Float?): HeatmapTier {
    val safeRatio = ratio ?: 0f
    return when {
        !safeRatio.isFinite() || safeRatio <= 0f -> HeatmapTier.EMPTY
        safeRatio < 0.5f -> HeatmapTier.LOW
        safeRatio < 1.0f -> HeatmapTier.MEDIUM
        else -> HeatmapTier.GOAL_MET
    }
}

/**
 * Builds a Monday-aligned grid of [weeks] columns, each containing 7 rows (Mon..Sun).
 * Dates strictly after [endDate] are returned as null so the current week's future days
 * render as empty space rather than zero-step cells.
 */
internal fun buildHeatmapGrid(
    endDate: LocalDate,
    weeks: Int
): List<List<LocalDate?>> {
    val safeWeeks = weeks.coerceAtLeast(1)
    val endWeekMonday = endDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val startMonday = endWeekMonday.minusWeeks((safeWeeks - 1).toLong())
    return List(safeWeeks) { weekIdx ->
        val weekStart = startMonday.plusWeeks(weekIdx.toLong())
        List(7) { dayIdx ->
            val date = weekStart.plusDays(dayIdx.toLong())
            if (date.isAfter(endDate)) null else date
        }
    }
}

/**
 * Returns a month label per column, placing each month's short name at the first column
 * where that month appears while preventing adjacent-column overlap.
 */
internal fun computeHeatmapMonthLabels(
    grid: List<List<LocalDate?>>,
    locale: Locale = Locale.getDefault()
): List<String?> {
    val labels = MutableList<String?>(grid.size) { null }
    var lastMonthKey: Pair<Int, Int>? = null
    var lastLabelColumn = -2
    grid.forEachIndexed { colIdx, weekDates ->
        val firstValid = weekDates.firstOrNull { it != null } ?: return@forEachIndexed
        val monthKey = firstValid.year to firstValid.monthValue
        if (monthKey != lastMonthKey) {
            if (colIdx - lastLabelColumn >= 2) {
                labels[colIdx] = firstValid.month
                    .getDisplayName(TextStyle.SHORT, locale)
                    .uppercase(locale)
                lastLabelColumn = colIdx
            }
            lastMonthKey = monthKey
        }
    }
    return labels
}

@Composable
fun ConsistencyHeatmap(
    ratiosByDate: Map<LocalDate, Float>,
    endDate: LocalDate,
    weeks: Int = 12,
    onDateSelected: ((LocalDate) -> Unit)? = null,
    selectedDate: LocalDate? = null,
    modifier: Modifier = Modifier
) {
    val palette = LocalStepPalette.current
    val haptic = LocalHapticFeedback.current
    val locale = Locale.getDefault()
    val safeWeeks = weeks.coerceAtLeast(1)

    val grid = remember(endDate, safeWeeks) { buildHeatmapGrid(endDate, safeWeeks) }
    val monthLabels = remember(grid, locale) { computeHeatmapMonthLabels(grid, locale) }
    val dayFormatter = remember(locale) { DateTimeFormatter.ofPattern("MMM d", locale) }
    val endDateLabel = remember(endDate, dayFormatter) { endDate.format(dayFormatter) }
    val summaryDescription = stringResource(R.string.heatmap_cd_summary, safeWeeks, endDateLabel)

    val dayLabels = remember(locale) {
        listOf(
            DayOfWeek.MONDAY.getDisplayName(TextStyle.NARROW, locale),
            "",
            DayOfWeek.WEDNESDAY.getDisplayName(TextStyle.NARROW, locale),
            "",
            DayOfWeek.FRIDAY.getDisplayName(TextStyle.NARROW, locale),
            "",
            ""
        )
    }

    val cellGap = 3.dp
    val dayLabelWidth = 14.dp
    val labelStyle = MaterialTheme.typography.labelSmall.copy(
        fontSize = 9.sp,
        letterSpacing = 0.4.sp,
        color = palette.mutedText
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = summaryDescription }
    ) {
        // Month labels row aligned to grid columns
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(modifier = Modifier.width(dayLabelWidth + cellGap))
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(cellGap)
            ) {
                monthLabels.forEach { monthLabel ->
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (monthLabel != null) {
                            Text(
                                text = monthLabel,
                                style = labelStyle,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Visible
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Main grid: day-of-week column + weeks columns
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            // Day-of-week labels (Mon, Wed, Fri)
            Column(
                modifier = Modifier.width(dayLabelWidth),
                verticalArrangement = Arrangement.spacedBy(cellGap),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                dayLabels.forEach { label ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        if (label.isNotEmpty()) {
                            Text(
                                text = label,
                                style = labelStyle,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(cellGap))

            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(cellGap)
            ) {
                grid.forEach { weekDates ->
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(cellGap)
                    ) {
                        weekDates.forEach { date ->
                            if (date == null) {
                                Spacer(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                )
                            } else {
                                val rawRatio = ratiosByDate[date]
                                val tier = heatmapTierForRatio(rawRatio)
                                val cellColor = tierColor(tier, palette.trackBackground, palette.accent)
                                val isSelected = date == selectedDate
                                val isToday = date == endDate
                                val percent = ((rawRatio ?: 0f).coerceAtLeast(0f) * 100f)
                                    .let { if (it.isFinite()) it.roundToInt() else 0 }
                                val formattedDate = date.format(dayFormatter)
                                val cellDescription = when {
                                    isToday && tier != HeatmapTier.EMPTY ->
                                        stringResource(R.string.heatmap_cd_day_today, formattedDate, percent)
                                    isToday ->
                                        stringResource(R.string.heatmap_cd_day_today_empty, formattedDate)
                                    tier != HeatmapTier.EMPTY ->
                                        stringResource(R.string.heatmap_cd_day_percent, formattedDate, percent)
                                    else ->
                                        stringResource(R.string.heatmap_cd_day_empty, formattedDate)
                                }

                                val cellShape = RoundedCornerShape(3.dp)
                                val borderModifier = when {
                                    isSelected -> Modifier.border(
                                        width = 1.5.dp,
                                        color = palette.primaryText,
                                        shape = cellShape
                                    )
                                    isToday -> Modifier.border(
                                        width = 1.dp,
                                        color = palette.primaryText.copy(alpha = 0.55f),
                                        shape = cellShape
                                    )
                                    else -> Modifier
                                }
                                val clickModifier = if (onDateSelected != null) {
                                    Modifier.clickable(role = Role.Button) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onDateSelected(date)
                                    }
                                } else {
                                    Modifier
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                        .clip(cellShape)
                                        .background(cellColor)
                                        .then(borderModifier)
                                        .then(clickModifier)
                                        .semantics { contentDescription = cellDescription }
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Compact Swiss legend
        Row(
            modifier = Modifier.align(Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = stringResource(R.string.heatmap_legend_less),
                style = labelStyle
            )
            HeatmapTier.entries.forEach { tier ->
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(tierColor(tier, palette.trackBackground, palette.accent))
                )
            }
            Text(
                text = stringResource(R.string.heatmap_legend_more),
                style = labelStyle
            )
        }
    }
}

private fun tierColor(
    tier: HeatmapTier,
    trackBackground: Color,
    accent: Color
): Color = when (tier) {
    HeatmapTier.EMPTY -> trackBackground
    HeatmapTier.LOW -> accent.copy(alpha = 0.28f)
    HeatmapTier.MEDIUM -> accent.copy(alpha = 0.62f)
    HeatmapTier.GOAL_MET -> accent
}
