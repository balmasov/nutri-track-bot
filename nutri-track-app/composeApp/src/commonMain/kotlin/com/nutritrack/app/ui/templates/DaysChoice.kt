package com.nutritrack.app.ui.templates

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nutritrack.shared.templates.TemplateSchedule
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/** How the days are chosen. [WEEKS]: whole weeks, for a week that is copied onto other weeks (the only mode then). */
internal enum class DaysMode { ONE, SEVERAL, WEEKDAYS, WEEKS }

/**
 * Where a template, or a copy, goes (S5-03): the days, and what happens to the entries those days have. The screen
 * keeps it while the user chooses; [schedule] is what the diary is given.
 *
 * @param start the day everything opens on: the one day, the calendar's month, the first day of "every Monday"
 * @param weeksOnly what is written is a week (S5-03 part 3: "Copy week"): whole weeks are chosen, nothing else
 */
internal class DaysChoice(start: LocalDate, val weeksOnly: Boolean = false) {
    var mode by mutableStateOf(if (weeksOnly) DaysMode.WEEKS else DaysMode.ONE)

    /** [DaysMode.WEEKS]: the first day of every chosen week. */
    var weekStarts by mutableStateOf(emptySet<LocalDate>())
        private set

    /** [DaysMode.ONE]. */
    var one by mutableStateOf(start)

    /** [DaysMode.SEVERAL]: the days tapped in the calendar, and the month it shows (its first day). */
    var several by mutableStateOf(emptySet<LocalDate>())
        private set
    var month by mutableStateOf(LocalDate(start.year, start.month, 1))
        private set

    /** [DaysMode.WEEKDAYS]: which weekdays, from when, and until a date or for a number of weeks. */
    var weekdays by mutableStateOf(setOf(start.dayOfWeek))
        private set
    var from by mutableStateOf(start)
    var untilDate by mutableStateOf(false)
    var until by mutableStateOf(start.plus(DEFAULT_WEEKS * DAYS_IN_WEEK - 1, DateTimeUnit.DAY))
    var weeksText by mutableStateOf(DEFAULT_WEEKS.toString())
        private set

    /** The entries a day already has are deleted first; otherwise the new ones are added to them (the default). */
    var replace by mutableStateOf(false)

    fun toggle(date: LocalDate) {
        several = if (date in several) several - date else several + date
    }

    fun toggle(day: DayOfWeek) {
        weekdays = if (day in weekdays) weekdays - day else weekdays + day
    }

    /** [first]: the first day of the week, as the calendar shows weeks. */
    fun toggleWeek(first: LocalDate) {
        weekStarts = if (first in weekStarts) weekStarts - first else weekStarts + first
    }

    fun showMonth(offset: Int) {
        month = month.plus(offset, DateTimeUnit.MONTH)
    }

    /** Digits only, and no more of them than any number of weeks worth typing has. */
    fun typeWeeks(text: String) {
        weeksText = text.filter { it.isDigit() }.take(WEEKS_DIGITS)
    }

    val weeks: Int? get() = weeksText.toIntOrNull()?.takeIf { it > 0 }

    /** Why there is no [schedule] yet. */
    enum class Missing { DAYS, WEEKDAY, WEEKS, RANGE, WEEK_STARTS }

    val missing: Missing?
        get() = when (mode) {
            DaysMode.ONE -> null
            DaysMode.WEEKS -> Missing.WEEK_STARTS.takeIf { weekStarts.isEmpty() }
            DaysMode.SEVERAL -> Missing.DAYS.takeIf { several.isEmpty() }
            DaysMode.WEEKDAYS -> when {
                weekdays.isEmpty() -> Missing.WEEKDAY
                untilDate && until < from -> Missing.RANGE
                !untilDate && weeks == null -> Missing.WEEKS
                else -> null
            }
        }

    /**
     * Where a copy goes; null while something is [missing]. For a week: the first day of each chosen week. For
     * anything else: the days of [schedule], and no more of them than can be refused as too many.
     */
    val targets: List<LocalDate>?
        get() = if (missing != null) null else if (mode == DaysMode.WEEKS) weekStarts.sorted() else schedule?.dates()

    /** The days as chosen so far; null while something is [missing], and for whole weeks ([targets] has those). */
    val schedule: TemplateSchedule?
        get() = if (missing != null) null else when (mode) {
            DaysMode.WEEKS -> null
            DaysMode.ONE -> TemplateSchedule.Dates(listOf(one))
            DaysMode.SEVERAL -> TemplateSchedule.Dates(several)
            DaysMode.WEEKDAYS -> if (untilDate) {
                TemplateSchedule.Weekdays(weekdays, from, until)
            } else {
                TemplateSchedule.Weeks(weekdays, from, weeks ?: 0)
            }
        }

    companion object {
        const val DEFAULT_WEEKS = 4
        private const val DAYS_IN_WEEK = 7
        private const val WEEKS_DIGITS = 3
    }
}
