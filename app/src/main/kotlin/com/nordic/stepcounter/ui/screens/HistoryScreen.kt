package com.nordic.stepcounter.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nordic.stepcounter.R
import com.nordic.stepcounter.data.local.DailyStepEntity
import com.nordic.stepcounter.data.local.HourlyStepEntity
import com.nordic.stepcounter.domain.StepAnalyticsEngine
import com.nordic.stepcounter.domain.StepCalculationEngine
import com.nordic.stepcounter.domain.UnitSystem
import com.nordic.stepcounter.ui.StepUiState
import com.nordic.stepcounter.ui.components.ConsistencyHeatmap
import com.nordic.stepcounter.ui.components.MetricStatCard
import com.nordic.stepcounter.ui.components.SwissBarChart
import com.nordic.stepcounter.ui.theme.LocalStepPalette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private const val HEATMAP_WEEKS = 12
private const val HEATMAP_DAYS = HEATMAP_WEEKS * 7
private const val MAX_PERIOD_OFFSET = 365

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HistoryScreen(
    state: StepUiState,
    onSelectDrillDownDate: (String?) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = LocalStepPalette.current
    var selectedTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Day (24h), 1 = Week (7d), 2 = Month (30d)
    var periodOffset by rememberSaveable { mutableIntStateOf(0) }
    val locale = Locale.getDefault()

    val records = remember(state.allRecords, state.recentRecords) {
        state.allRecords.ifEmpty { state.recentRecords }
    }
    val recordsByDate = remember(records) {
        records.associateBy { it.date }
    }
    val today = remember(state.currentDate) {
        runCatching { LocalDate.parse(state.currentDate) }.getOrElse { LocalDate.now() }
    }

    val tabTitles = listOf(
        stringResource(R.string.history_tab_24h),
        stringResource(R.string.history_tab_7d),
        stringResource(R.string.history_tab_30d)
    )

    val dayDateFormatter = remember(locale) { DateTimeFormatter.ofPattern("EEE MMM d", locale) }
    val monthDateFormatter = remember(locale) { DateTimeFormatter.ofPattern("MMM d", locale) }
    val compactTickFormatter = remember(locale) { DateTimeFormatter.ofPattern("M/d", locale) }

    val active24hDate = remember(today, periodOffset) {
        today.minusDays(periodOffset.toLong())
    }
    val active24hDateStr = active24hDate.toString()

    // Request hourly records automatically when paging backward in 24H mode
    LaunchedEffect(selectedTab, periodOffset, active24hDateStr) {
        if (selectedTab == 0 && periodOffset > 0) {
            onSelectDrillDownDate(active24hDateStr)
        }
    }

    val chartValues: List<Int>
    val barLabels: List<String>
    val xAxisTicks: List<Pair<Int, String>>
    val windowDates: List<LocalDate>
    val periodRangeLabel: String
    val primaryAvgLabel: String
    val primaryAvgValue: Int
    val goalHitPair: Pair<Int, Int>

    when (selectedTab) {
        0 -> {
            windowDates = emptyList()
            val hourlySource = if (periodOffset == 0) {
                state.hourlyToday
            } else if (state.selectedDrillDownDate == active24hDateStr) {
                state.selectedDrillDownHourly
            } else {
                emptyList()
            }
            chartValues = (0..23).map { hour ->
                hourlySource.firstOrNull { it.hour == hour }?.steps ?: 0
            }
            barLabels = (0..23).map { hour -> String.format(locale, "%02d:00", hour) }
            xAxisTicks = listOf(0 to "0h", 6 to "6h", 12 to "12h", 18 to "18h", 23 to "23h")
            periodRangeLabel = active24hDate.format(dayDateFormatter)
            primaryAvgLabel = stringResource(R.string.history_hourly_avg)
            primaryAvgValue = if (periodOffset == 0) {
                val elapsedHours = (state.currentHour + 1).coerceIn(1, 24)
                state.todaySteps / elapsedHours
            } else {
                val daySteps = recordsByDate[active24hDateStr]?.steps ?: 0
                daySteps / 24
            }
            goalHitPair = StepAnalyticsEngine.calculateGoalHitRate(
                recordsByDate = recordsByDate,
                startDate = today.minusDays(29),
                endDate = today,
                fallbackGoal = state.dailyGoal
            )
        }
        1 -> {
            val endDate = today.minusDays(periodOffset.toLong() * 7L)
            val startDate = endDate.minusDays(6L)
            windowDates = (0..6).map { startDate.plusDays(it.toLong()) }
            chartValues = windowDates.map { date -> recordsByDate[date.toString()]?.steps ?: 0 }
            barLabels = windowDates.map { date -> date.format(dayDateFormatter) }
            xAxisTicks = windowDates.mapIndexed { idx, date ->
                idx to date.dayOfWeek.getDisplayName(TextStyle.NARROW, locale)
            }
            periodRangeLabel = stringResource(
                R.string.history_period_range,
                startDate.format(monthDateFormatter),
                endDate.format(monthDateFormatter)
            )
            primaryAvgLabel = stringResource(R.string.history_daily_avg)
            primaryAvgValue = StepAnalyticsEngine.calculateWindowDailyAverage(
                today = today,
                startDate = startDate,
                endDate = endDate,
                recordsByDate = recordsByDate,
                earliestRecordDateStr = state.earliestRecordDate,
                todaySteps = state.todaySteps
            )
            goalHitPair = StepAnalyticsEngine.calculateGoalHitRate(
                recordsByDate = recordsByDate,
                startDate = startDate,
                endDate = endDate,
                fallbackGoal = state.dailyGoal
            )
        }
        else -> {
            val endDate = today.minusDays(periodOffset.toLong() * 30L)
            val startDate = endDate.minusDays(29L)
            windowDates = (0..29).map { startDate.plusDays(it.toLong()) }
            chartValues = windowDates.map { date -> recordsByDate[date.toString()]?.steps ?: 0 }
            barLabels = windowDates.map { date -> date.format(monthDateFormatter) }
            xAxisTicks = listOf(0, 7, 14, 21, 29).map { idx ->
                idx to windowDates[idx].format(compactTickFormatter)
            }
            periodRangeLabel = stringResource(
                R.string.history_period_range,
                startDate.format(monthDateFormatter),
                endDate.format(monthDateFormatter)
            )
            primaryAvgLabel = stringResource(R.string.history_daily_avg)
            primaryAvgValue = StepAnalyticsEngine.calculateWindowDailyAverage(
                today = today,
                startDate = startDate,
                endDate = endDate,
                recordsByDate = recordsByDate,
                earliestRecordDateStr = state.earliestRecordDate,
                todaySteps = state.todaySteps
            )
            goalHitPair = StepAnalyticsEngine.calculateGoalHitRate(
                recordsByDate = recordsByDate,
                startDate = startDate,
                endDate = endDate,
                fallbackGoal = state.dailyGoal
            )
        }
    }

    val bestDay = maxOf(state.personalBestSteps, state.todaySteps)
    val lifetimeSteps = remember(state.lifetimeSteps, records) {
        if (state.lifetimeSteps > 0L) state.lifetimeSteps else records.sumOf { it.steps.toLong() }
    }
    val parsedDrillDownDate = remember(state.selectedDrillDownDate) {
        state.selectedDrillDownDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    }
    val selectedBarIndex = remember(windowDates, parsedDrillDownDate) {
        if (parsedDrillDownDate == null || windowDates.isEmpty()) {
            null
        } else {
            windowDates.indexOf(parsedDrillDownDate).takeIf { it >= 0 }
        }
    }

    val heatmapRatios = remember(recordsByDate, today, state.dailyGoal) {
        StepAnalyticsEngine.buildHeatmapRatios(
            recordsByDate = recordsByDate,
            endDate = today,
            days = HEATMAP_DAYS,
            fallbackGoal = state.dailyGoal
        )
    }

    val drillDownDate = state.selectedDrillDownDate

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp)
    ) {
        Text(
            text = stringResource(R.string.history_header),
            style = MaterialTheme.typography.labelSmall,
            color = palette.mutedText
        )
        Spacer(modifier = Modifier.height(16.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            tabTitles.forEachIndexed { index, title ->
                FilterChip(
                    selected = selectedTab == index,
                    onClick = {
                        if (selectedTab != index) {
                            selectedTab = index
                            periodOffset = 0
                            onSelectDrillDownDate(null)
                        }
                    },
                    label = { Text(title, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Period Paging controls
        val prevCd = stringResource(R.string.history_prev_period_cd)
        val nextCd = stringResource(R.string.history_next_period_cd)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            OutlinedButton(
                onClick = {
                    if (periodOffset < MAX_PERIOD_OFFSET) {
                        periodOffset += 1
                    }
                },
                enabled = periodOffset < MAX_PERIOD_OFFSET,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                modifier = Modifier
                    .sizeIn(minWidth = 44.dp, minHeight = 36.dp)
                    .semantics { contentDescription = prevCd }
            ) {
                Text("<", style = MaterialTheme.typography.labelSmall, color = palette.primaryText)
            }

            Text(
                text = periodRangeLabel.uppercase(locale),
                style = MaterialTheme.typography.labelSmall,
                color = palette.primaryText,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp)
            )

            OutlinedButton(
                onClick = {
                    if (periodOffset > 0) {
                        periodOffset -= 1
                        if (selectedTab == 0 && periodOffset == 0) {
                            onSelectDrillDownDate(null)
                        }
                    }
                },
                enabled = periodOffset > 0,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                modifier = Modifier
                    .sizeIn(minWidth = 44.dp, minHeight = 36.dp)
                    .semantics { contentDescription = nextCd }
            ) {
                Text(
                    ">",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (periodOffset > 0) palette.primaryText else palette.mutedText
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        val chartMax = when (selectedTab) {
            0 -> (chartValues.maxOrNull() ?: 0).coerceAtLeast(1000)
            else -> maxOf(chartValues.maxOrNull() ?: 0, state.dailyGoal, 1000)
        }
        SwissBarChart(
            values = chartValues,
            maxValue = chartMax,
            barLabels = barLabels,
            xAxisTicks = xAxisTicks,
            periodLabel = "${tabTitles[selectedTab]} $periodRangeLabel",
            goalValue = if (selectedTab == 0) null else state.dailyGoal,
            selectedIndexOverride = if (selectedTab == 0) null else selectedBarIndex,
            onBarSelected = if (selectedTab == 0) {
                null
            } else {
                { idx ->
                    val chosen = idx?.let { windowDates.getOrNull(it)?.toString() }
                    onSelectDrillDownDate(chosen)
                }
            }
        )

        Spacer(modifier = Modifier.height(24.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MetricStatCard(
                value = String.format(locale, "%,d", primaryAvgValue),
                unitLabel = primaryAvgLabel,
                modifier = Modifier.weight(1f)
            )
            MetricStatCard(
                value = String.format(locale, "%,d", bestDay),
                unitLabel = stringResource(R.string.history_personal_best),
                modifier = Modifier.weight(1f)
            )
        }

        if (drillDownDate != null && (selectedTab != 0 || drillDownDate != active24hDateStr)) {
            Spacer(modifier = Modifier.height(20.dp))
            DayDrillDownCard(
                dateStr = drillDownDate,
                record = recordsByDate[drillDownDate],
                hourlyRecords = if (drillDownDate == state.currentDate) {
                    state.selectedDrillDownHourly.ifEmpty { state.hourlyToday }
                } else {
                    state.selectedDrillDownHourly
                },
                unitSystem = state.unitSystem,
                locale = locale,
                onDismiss = { onSelectDrillDownDate(null) }
            )
        }

        Spacer(modifier = Modifier.height(28.dp))
        Text(
            text = stringResource(R.string.history_streaks_insights),
            style = MaterialTheme.typography.labelSmall,
            color = palette.primaryText
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MetricStatCard(
                value = stringResource(R.string.history_streak_days, state.currentStreakDays),
                unitLabel = stringResource(R.string.history_current_streak),
                modifier = Modifier.weight(1f)
            )
            MetricStatCard(
                value = stringResource(R.string.history_streak_days, state.longestStreakDays),
                unitLabel = stringResource(R.string.history_longest_streak),
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MetricStatCard(
                value = stringResource(
                    R.string.history_goal_hit_rate_value,
                    goalHitPair.first,
                    goalHitPair.second
                ),
                unitLabel = stringResource(R.string.history_goal_hit_rate),
                modifier = Modifier.weight(1f)
            )
            MetricStatCard(
                value = String.format(locale, "%,d", lifetimeSteps),
                unitLabel = stringResource(R.string.history_lifetime_steps),
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = stringResource(R.string.history_heatmap_title),
            style = MaterialTheme.typography.labelSmall,
            color = palette.primaryText
        )
        Spacer(modifier = Modifier.height(10.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.border)
        ) {
            ConsistencyHeatmap(
                ratiosByDate = heatmapRatios,
                endDate = today,
                weeks = HEATMAP_WEEKS,
                selectedDate = parsedDrillDownDate,
                onDateSelected = { clickedDate ->
                    val clickedIso = clickedDate.toString()
                    onSelectDrillDownDate(if (clickedIso == state.selectedDrillDownDate) null else clickedIso)
                },
                modifier = Modifier.padding(14.dp)
            )
        }
    }
}

@Composable
private fun DayDrillDownCard(
    dateStr: String,
    record: DailyStepEntity?,
    hourlyRecords: List<HourlyStepEntity>,
    unitSystem: UnitSystem,
    locale: Locale,
    onDismiss: () -> Unit
) {
    val palette = LocalStepPalette.current
    val formattedDate = remember(dateStr, locale) {
        runCatching { LocalDate.parse(dateStr) }
            .getOrNull()
            ?.format(DateTimeFormatter.ofPattern("EEE, MMM d", locale))
            ?.uppercase(locale)
            ?: dateStr
    }

    val steps = record?.steps ?: 0
    val distanceKm = ((record?.distanceMeters ?: 0f).coerceAtLeast(0f)) / 1000f
    val isImperial = unitSystem == UnitSystem.IMPERIAL
    val displayDistance = if (isImperial) StepCalculationEngine.kmToMiles(distanceKm) else distanceKm
    val distanceUnit = stringResource(if (isImperial) R.string.metric_unit_mi else R.string.metric_unit_km)
    val calories = (record?.caloriesKcal ?: 0f).coerceAtLeast(0f)
    val activeMinutes = ((record?.activeDurationSeconds ?: 0L).coerceAtLeast(0L) / 60L).toInt()

    val hourlyValues = remember(hourlyRecords) {
        (0..23).map { hour -> hourlyRecords.firstOrNull { it.hour == hour }?.steps ?: 0 }
    }
    val hourlyLabels = remember(locale) {
        (0..23).map { hour -> String.format(locale, "%02d:00", hour) }
    }
    val hourlyTicks = remember {
        listOf(0 to "0h", 6 to "6h", 12 to "12h", 18 to "18h", 23 to "23h")
    }
    val hasHourlySteps = hourlyValues.any { it > 0 }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.65f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = formattedDate,
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.primaryText
                )
                TextButton(
                    onClick = onDismiss,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.history_drilldown_close),
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.mutedText
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DrillDownMetric(
                    value = String.format(locale, "%,d", steps),
                    label = stringResource(R.string.history_drilldown_steps),
                    modifier = Modifier.weight(1f)
                )
                DrillDownMetric(
                    value = String.format(locale, "%.2f", displayDistance),
                    label = distanceUnit,
                    modifier = Modifier.weight(1f)
                )
                DrillDownMetric(
                    value = String.format(locale, "%.0f", calories),
                    label = stringResource(R.string.metric_unit_kcal),
                    modifier = Modifier.weight(1f)
                )
                DrillDownMetric(
                    value = "$activeMinutes",
                    label = stringResource(R.string.metric_unit_mins),
                    modifier = Modifier.weight(1f)
                )
            }

            if (hasHourlySteps) {
                SwissBarChart(
                    values = hourlyValues,
                    maxValue = (hourlyValues.maxOrNull() ?: 0).coerceAtLeast(100),
                    barLabels = hourlyLabels,
                    xAxisTicks = hourlyTicks,
                    periodLabel = formattedDate
                )
            } else {
                Text(
                    text = stringResource(R.string.history_drilldown_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.mutedText
                )
            }
        }
    }
}

@Composable
private fun DrillDownMetric(
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    val palette = LocalStepPalette.current
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = palette.primaryText,
            maxLines = 1
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = palette.mutedText,
            maxLines = 1
        )
    }
}

/**
 * Computes the true daily average across completed days within the [windowDays] window,
 * counting skipped days (missing rows) as 0 steps while excluding today's still-incomplete row
 * whenever at least one completed prior day exists.
 */
internal fun calculateWindowDailyAverage(
    today: LocalDate,
    windowDays: Int,
    recordsByDate: Map<String, DailyStepEntity>,
    earliestRecordDateStr: String,
    todaySteps: Int
): Int = StepAnalyticsEngine.calculateWindowDailyAverage(
    today = today,
    startDate = today.minusDays((windowDays - 1).toLong()),
    endDate = today,
    recordsByDate = recordsByDate,
    earliestRecordDateStr = earliestRecordDateStr,
    todaySteps = todaySteps
)
