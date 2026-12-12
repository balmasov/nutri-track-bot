package com.nutritrack.app.ui.format

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/** Dates and times for display, written the way [conventions] say. Pure code, no platform formatter. */
class DateFormatter(private val conventions: FormatConventions) {

    /** "Dec 5" / "5 дек." */
    fun shortDate(date: LocalDate): String = dayAndMonth(date, conventions.monthsShort)

    /** "December 5" / "5 декабря" */
    fun longDate(date: LocalDate): String = dayAndMonth(date, conventions.monthsInDate)

    /** "December 5, 2026" / "5 декабря 2026 г." */
    fun longDateWithYear(date: LocalDate): String =
        if (conventions.dayBeforeMonth) "${longDate(date)} ${date.year}${NBSP}г." else "${longDate(date)}, ${date.year}"

    /** A calendar header: "December 2026" / "Декабрь 2026". */
    fun monthHeader(date: LocalDate): String = "${conventions.monthsStandalone[date.month.ordinal]} ${date.year}"

    /** "Sat" / "сб" */
    fun weekdayShort(day: DayOfWeek): String = conventions.weekdaysShort[day.ordinal]

    fun weekdayShort(date: LocalDate): String = weekdayShort(date.dayOfWeek)

    /** The seven days in the order a week strip shows them: Sunday first in English, Monday first in Russian. */
    fun weekDays(): List<DayOfWeek> {
        val days = DayOfWeek.entries
        val start = conventions.firstDayOfWeek.ordinal
        return List(days.size) { days[(start + it) % days.size] }
    }

    /** "1:05 PM" / "13:05" */
    fun time(time: LocalTime): String {
        val minutes = time.minute.toString().padStart(2, '0')
        if (conventions.uses24Hour) return "${time.hour.toString().padStart(2, '0')}:$minutes"
        val hour = when (val h = time.hour % HALF_DAY_HOURS) {
            0 -> HALF_DAY_HOURS
            else -> h
        }
        val marker = if (time.hour < HALF_DAY_HOURS) conventions.am else conventions.pm
        return "$hour:$minutes$NBSP$marker"
    }

    private fun dayAndMonth(date: LocalDate, months: List<String>): String {
        val month = months[date.month.ordinal]
        return if (conventions.dayBeforeMonth) "${date.day}$NBSP$month" else "$month$NBSP${date.day}"
    }

    private companion object {
        const val HALF_DAY_HOURS = 12
    }
}
