package com.nutritrack.app.ui.report

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.core.rememberDataVersion
import com.nutritrack.app.ui.diary.epochDay
import com.nutritrack.app.ui.diary.epochDayToDate
import com.nutritrack.app.ui.diary.rememberToday
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.navigation.ReportGraph
import com.nutritrack.shared.report.WeekReport
import com.nutritrack.shared.report.WeeklyReportService
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable

/** The first screen of the Report tab: the week. */
@Serializable
data object ReportHome

/**
 * Every screen of the Report tab.
 *
 * @param onOpenDay shows a day in the Diary tab (a bar or a day row of the week)
 */
@Suppress("UNUSED_PARAMETER") // navController: used as soon as the tab has a second screen
fun NavGraphBuilder.reportGraph(navController: NavHostController, onOpenDay: (LocalDate) -> Unit = {}) {
    navigation<ReportGraph>(startDestination = ReportHome) {
        composable<ReportHome> {
            val app = LocalAppCore.current
            val firstDay = LocalFormatters.current.dates.weekDays().first()
            // The week shown: CURRENT follows today (a new week begins by itself), otherwise the epoch day of its start.
            var selection by rememberSaveable { mutableIntStateOf(CURRENT) }
            val today = rememberToday().value ?: return@composable
            val currentWeek = WeeklyReportService.weekStart(today, firstDay)
            val start = if (selection == CURRENT) currentWeek else WeeklyReportService.weekStart(epochDayToDate(selection.toLong()), firstDay)
            val version by rememberDataVersion()
            val report by produceState<WeekReport?>(null, start, version) { value = app.io { report.week(start) } }
            fun show(week: LocalDate) {
                selection = if (week >= currentWeek) CURRENT else week.epochDay()
            }
            WeekScreen(
                report = report?.takeIf { it.start == start },
                start = start,
                end = start.plus(WeeklyReportService.DAYS_IN_WEEK - 1, DateTimeUnit.DAY),
                today = today,
                onPreviousWeek = { show(start.minus(WeeklyReportService.DAYS_IN_WEEK, DateTimeUnit.DAY)) },
                onNextWeek = if (start < currentWeek) {
                    { show(start.plus(WeeklyReportService.DAYS_IN_WEEK, DateTimeUnit.DAY)) }
                } else {
                    null
                },
                onOpenDay = onOpenDay,
            )
        }
    }
}

private const val CURRENT = Int.MIN_VALUE
