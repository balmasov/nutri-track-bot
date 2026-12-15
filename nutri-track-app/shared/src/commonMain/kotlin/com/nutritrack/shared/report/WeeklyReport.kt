package com.nutritrack.shared.report

import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.diary.model.DayTotal
import com.nutritrack.shared.diary.profile.ProfileRepository
import com.nutritrack.shared.goals.GoalService
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/** One day of a week: its totals, or null when nothing was logged (an empty day is empty, not zero). */
data class WeekDay(val date: LocalDate, val total: DayTotal?) {
    val logged: Boolean get() = total != null
}

/**
 * A week for the Report tab (UX foundation 3.7, U17). The averages are over the days with entries only, and each
 * over the logged days that have that value; null when no logged day has it. [incomplete]: some logged entries lack
 * a value, so the real averages are higher. [goalKcal]: today's kcal goal, for the line on the chart. In [lite]
 * mode only kcal and protein are shown.
 */
data class WeekReport(
    val start: LocalDate,
    val days: List<WeekDay>,
    val kcal: Double?,
    val protein: Double?,
    val fat: Double?,
    val carbs: Double?,
    val incomplete: Boolean,
    val goalKcal: Double?,
    val lite: Boolean,
) {
    val end: LocalDate get() = days.last().date

    /** "Days with entries: N of 7": a count, not a streak (UX foundation 7). */
    val daysWithEntries: Int get() = days.count { it.logged }

    /** The largest daily kcal, for the scale of the chart; null when no day has kcal. */
    val maxKcal: Double? get() = days.mapNotNull { it.total?.kcal }.maxOrNull()
}

/** Weekly aggregates over the diary's day totals. */
class WeeklyReportService(
    private val diary: DiaryService,
    private val goals: GoalService,
    private val profiles: ProfileRepository,
) {
    /** The week that starts on [start] (seven days). */
    fun week(start: LocalDate): WeekReport {
        val end = start.plus(DAYS_IN_WEEK - 1, DateTimeUnit.DAY)
        val totals = diary.dayTotals(start, end).associateBy { it.date }
        val days = List(DAYS_IN_WEEK) { start.plus(it, DateTimeUnit.DAY) }.map { WeekDay(it, totals[it]) }
        val logged = days.mapNotNull { it.total }
        fun average(value: (DayTotal) -> Double?): Double? =
            logged.mapNotNull(value).takeIf { it.isNotEmpty() }?.average()
        val incomplete = logged.any { it.incomplete || it.kcal == null || it.protein == null || it.fat == null || it.carbs == null }
        return WeekReport(
            start = start,
            days = days,
            kcal = average { it.kcal },
            protein = average { it.protein },
            fat = average { it.fat },
            carbs = average { it.carbs },
            incomplete = incomplete,
            goalKcal = goals.get()?.kcal,
            lite = profiles.get().lite,
        )
    }

    companion object {
        const val DAYS_IN_WEEK = 7

        /** The first day of the week that contains [date], for a week that starts on [firstDay]. */
        fun weekStart(date: LocalDate, firstDay: DayOfWeek): LocalDate {
            val offset = (date.dayOfWeek.ordinal - firstDay.ordinal + DAYS_IN_WEEK) % DAYS_IN_WEEK
            return date.minus(offset, DateTimeUnit.DAY)
        }
    }
}
