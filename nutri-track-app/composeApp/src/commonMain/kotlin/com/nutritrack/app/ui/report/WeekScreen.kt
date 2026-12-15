package com.nutritrack.app.ui.report

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.ic_chevron_left
import com.nutritrack.app.resources.ic_chevron_right
import com.nutritrack.app.resources.ic_info
import com.nutritrack.app.resources.macro_carbs
import com.nutritrack.app.resources.macro_fat
import com.nutritrack.app.resources.macro_protein
import com.nutritrack.app.resources.report_average
import com.nutritrack.app.resources.report_chart_goal
import com.nutritrack.app.resources.report_days
import com.nutritrack.app.resources.report_days_with_entries
import com.nutritrack.app.resources.report_empty_week
import com.nutritrack.app.resources.report_goal_line
import com.nutritrack.app.resources.report_incomplete
import com.nutritrack.app.resources.report_kcal_per_day
import com.nutritrack.app.resources.report_next_week
import com.nutritrack.app.resources.report_no_entries
import com.nutritrack.app.resources.report_open_day
import com.nutritrack.app.resources.report_prev_week
import com.nutritrack.app.resources.report_week_range
import com.nutritrack.app.resources.report_week_spoken
import com.nutritrack.app.ui.components.NutriListRow
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.format.SpokenUnit
import com.nutritrack.app.ui.format.spokenQuantity
import com.nutritrack.app.ui.theme.tabular
import com.nutritrack.shared.report.WeekDay
import com.nutritrack.shared.report.WeekReport
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * The Report tab: one week (UX foundation 3.7, U17). Daily kcal bars with the goal line, the averages over the
 * days with entries, and "Days with entries: N of 7". An empty day is a dot, never a zero bar. Every bar, and every
 * row of the day list below it (the chart's text equivalent), opens that day in the Diary.
 *
 * Bars have one colour: over the goal is not "bad" and under it is not "good" (UX foundation 7).
 *
 * @param report the week, null while it loads
 * @param onNextWeek null on the current week (nothing to see after it)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WeekScreen(
    report: WeekReport?,
    start: LocalDate,
    end: LocalDate,
    today: LocalDate,
    onPreviousWeek: () -> Unit,
    onNextWeek: (() -> Unit)?,
    onOpenDay: (LocalDate) -> Unit,
) {
    val format = LocalFormatters.current
    val dates = format.dates
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onPreviousWeek) {
                            Icon(painterResource(Res.drawable.ic_chevron_left), stringResource(Res.string.report_prev_week))
                        }
                        val spoken = stringResource(Res.string.report_week_spoken, dates.longDate(start), dates.longDate(end))
                        Text(
                            stringResource(Res.string.report_week_range, dates.shortDate(start), dates.shortDate(end)),
                            modifier = Modifier.padding(horizontal = 4.dp).semantics {
                                contentDescription = spoken
                                heading()
                                liveRegion = LiveRegionMode.Polite
                            },
                        )
                        IconButton(onClick = { onNextWeek?.invoke() }, enabled = onNextWeek != null) {
                            Icon(painterResource(Res.drawable.ic_chevron_right), stringResource(Res.string.report_next_week))
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        if (report == null) return@Scaffold
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = innerPadding.calculateTopPadding(), bottom = innerPadding.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "chart") { ChartCard(report, today, onOpenDay) }
            item(key = "averages") { AveragesCard(report) }
            item(key = "days-heading") {
                Text(
                    stringResource(Res.string.report_days),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { heading() },
                )
            }
            report.days.forEach { day ->
                item(key = "day-${day.date}") { DayRow(day, today, onOpenDay) }
            }
        }
    }
}

@Composable
private fun ChartCard(report: WeekReport, today: LocalDate, onOpenDay: (LocalDate) -> Unit) {
    val format = LocalFormatters.current
    val goal = report.goalKcal
    // The scale leaves room above the highest bar and the goal line.
    val top = maxOf(report.maxKcal ?: 0.0, goal ?: 0.0).takeIf { it > 0 }?.let { it * SCALE_HEADROOM }
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(Res.string.report_kcal_per_day),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            if (goal != null) {
                val spokenGoal = stringResource(Res.string.report_chart_goal, spokenQuantity(goal, SpokenUnit.KCAL))
                Text(
                    stringResource(Res.string.report_goal_line, format.kcalWithUnit(goal)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.End).semantics { contentDescription = spokenGoal },
                )
            }
            BoxWithConstraints(Modifier.fillMaxWidth().height(CHART_HEIGHT)) {
                val height = maxHeight
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    report.days.forEach { day ->
                        val kcal = day.total?.kcal
                        val description = barDescription(day)
                        Box(
                            Modifier.weight(1f).fillMaxHeight()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(role = Role.Button, onClickLabel = stringResource(Res.string.report_open_day)) {
                                    onOpenDay(day.date)
                                }
                                .semantics { contentDescription = description },
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            when {
                                kcal != null && top != null -> Box(
                                    Modifier.width(BAR_WIDTH)
                                        .height(height * (kcal / top).toFloat().coerceIn(MIN_BAR_FRACTION, 1f))
                                        .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                        .background(MaterialTheme.colorScheme.primary),
                                )
                                // A logged day without kcal values, or an empty day: a dot, not a zero bar.
                                day.logged -> Box(Modifier.padding(bottom = 2.dp).size(DOT).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                                day.date <= today -> Box(
                                    Modifier.padding(bottom = 2.dp).size(DOT).clip(CircleShape).background(MaterialTheme.colorScheme.outlineVariant),
                                )
                            }
                        }
                    }
                }
                if (goal != null && top != null) {
                    val lineColor = MaterialTheme.colorScheme.onSurfaceVariant
                    val y = height * (1 - (goal / top).toFloat())
                    Canvas(Modifier.fillMaxWidth().height(1.dp).offset(y = y)) {
                        drawLine(
                            color = lineColor,
                            start = Offset(0f, 0f),
                            end = Offset(size.width, 0f),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx())),
                        )
                    }
                }
            }
            // Weekday names under the bars; today's in bold. The bars carry the spoken day, so these are hidden from
            // a screen reader. Seven share the width, so their font scale is capped (as the navigation labels'): at
            // 200 % "Mon" would break in the middle. The day list below shows the same days at full size.
            val density = LocalDensity.current
            val capped = remember(density) { Density(density.density, density.fontScale.coerceAtMost(MAX_AXIS_FONT_SCALE)) }
            CompositionLocalProvider(LocalDensity provides capped) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    report.days.forEach { day ->
                        Text(
                            format.dates.weekdayShort(day.date),
                            modifier = Modifier.weight(1f).clearAndSetSemantics {},
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (day.date == today) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun barDescription(day: WeekDay): String {
    val spokenDate = LocalFormatters.current.dates.spokenDate(day.date)
    val kcal = day.total?.kcal
    val value = when {
        kcal != null -> spokenQuantity(kcal, SpokenUnit.KCAL, maxFractionDigits = 0)
        day.logged -> "–"
        else -> stringResource(Res.string.report_no_entries)
    }
    return "$spokenDate: $value"
}

@Composable
private fun AveragesCard(report: WeekReport) {
    val format = LocalFormatters.current
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (report.daysWithEntries == 0) {
                Text(stringResource(Res.string.report_empty_week), style = MaterialTheme.typography.bodyLarge)
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(Res.string.report_average), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Text(format.kcalWithUnit(report.kcal), style = MaterialTheme.typography.titleMedium.tabular)
                }
                MacroLine(stringResource(Res.string.macro_protein), format.macroWithUnit(report.protein))
                if (!report.lite) {
                    MacroLine(stringResource(Res.string.macro_fat), format.macroWithUnit(report.fat))
                    MacroLine(stringResource(Res.string.macro_carbs), format.macroWithUnit(report.carbs))
                }
            }
            Text(
                stringResource(Res.string.report_days_with_entries, report.daysWithEntries),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (report.incomplete) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(painterResource(Res.drawable.ic_info), contentDescription = null, modifier = Modifier.size(20.dp))
                    Text(
                        stringResource(Res.string.report_incomplete),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun MacroLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium.tabular)
    }
}

/** One row per day: the chart as text, and the way to open the day. */
@Composable
private fun DayRow(day: WeekDay, today: LocalDate, onOpenDay: (LocalDate) -> Unit) {
    val format = LocalFormatters.current
    val total = day.total
    NutriListRow(
        headline = format.dates.dayTitle(day.date),
        supporting = if (total == null && day.date <= today) stringResource(Res.string.report_no_entries) else null,
        value = total?.let { format.kcalWithUnit(it.kcal) },
        onClick = { onOpenDay(day.date) },
    )
}

private val CHART_HEIGHT = 160.dp
private val BAR_WIDTH = 20.dp
private val DOT = 6.dp
private const val SCALE_HEADROOM = 1.1
private const val MIN_BAR_FRACTION = 0.02f
private const val MAX_AXIS_FONT_SCALE = 1.3f
