package com.nutritrack.shared.templates

import com.nutritrack.shared.diary.DiaryService
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/**
 * The days a template, or a copy, is written to (S5-03): one date, several picked in a calendar, some weekdays from
 * a date to a date, or some weekdays for a number of weeks. All of it is calendar arithmetic on dates of the diary:
 * no clock and no time zone takes part, so a week in which the clocks change has its seven days like any other.
 */
sealed interface TemplateSchedule {
    /** The dates, each once, earliest first. Never more than [MAX_DAYS] + 1: enough to see that it is too many. */
    fun dates(): List<LocalDate>

    /** Dates picked one by one. */
    data class Dates(val picked: Collection<LocalDate>) : TemplateSchedule {
        constructor(vararg picked: LocalDate) : this(picked.toList())

        override fun dates(): List<LocalDate> = picked.distinct().sorted().take(MAX_DAYS + 1)
    }

    /** Every one of [days] ("every Monday") from [from] to [to], both included. */
    data class Weekdays(val days: Set<DayOfWeek>, val from: LocalDate, val to: LocalDate) : TemplateSchedule {
        override fun dates(): List<LocalDate> {
            if (days.isEmpty() || to < from) return emptyList()
            val result = ArrayList<LocalDate>()
            var date = from
            // Stops as soon as it is too many: a mistyped year must not build a list of ten thousand dates.
            while (date <= to && result.size <= MAX_DAYS) {
                if (date.dayOfWeek in days) result.add(date)
                date = date.plus(1, DateTimeUnit.DAY)
            }
            return result
        }
    }

    /**
     * [days] for [weeks] weeks, the first of which starts on [from]: "Monday, for 4 weeks" from a Wednesday is the
     * next four Mondays, and from a Monday that Monday and the three after it.
     */
    data class Weeks(val days: Set<DayOfWeek>, val from: LocalDate, val weeks: Int) : TemplateSchedule {
        override fun dates(): List<LocalDate> {
            if (weeks <= 0) return emptyList()
            // More weeks than could ever fit are the same "too many".
            val bounded = weeks.coerceAtMost(MAX_DAYS + 1)
            return Weekdays(days, from, from.plus(bounded * DAYS_IN_WEEK - 1, DateTimeUnit.DAY)).dates()
        }
    }

    companion object {
        /** The most days one action writes to. More is refused with a message, never cut short silently. */
        const val MAX_DAYS = DiaryService.MAX_DAYS
        private const val DAYS_IN_WEEK = 7
    }
}
