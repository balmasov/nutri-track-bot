package com.nutritrack.shared.templates

import com.nutritrack.shared.templates.TemplateSchedule.Dates
import com.nutritrack.shared.templates.TemplateSchedule.Weekdays
import com.nutritrack.shared.templates.TemplateSchedule.Weeks
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.DayOfWeek.FRIDAY
import kotlinx.datetime.DayOfWeek.MONDAY
import kotlinx.datetime.DayOfWeek.SATURDAY
import kotlinx.datetime.DayOfWeek.SUNDAY
import kotlinx.datetime.DayOfWeek.WEDNESDAY
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** S5-03 part 2: the days a template is written to. */
class TemplateScheduleTest {
    private val everyDay = DayOfWeek.entries.toSet()

    private fun d(text: String) = LocalDate.parse(text)

    private fun dates(vararg text: String) = text.map(::d)

    @Test
    fun pickedDatesComeOnceAndInOrder() {
        assertEquals(dates("2026-12-24"), Dates(d("2026-12-24")).dates())
        assertEquals(
            dates("2026-12-24", "2026-12-31", "2027-01-02"),
            Dates(listOf(d("2027-01-02"), d("2026-12-24"), d("2026-12-31"), d("2026-12-24"))).dates(),
        )
        assertEquals(emptyList(), Dates(emptyList()).dates())
    }

    @Test
    fun everyMondayFromADateToADate() {
        // Wed, Dec 23 2026 to Sun, Jan 31 2027
        assertEquals(
            dates("2026-12-28", "2027-01-04", "2027-01-11", "2027-01-18", "2027-01-25"),
            Weekdays(setOf(MONDAY), d("2026-12-23"), d("2027-01-31")).dates(),
        )
    }

    @Test
    fun bothEndsOfTheRangeCount() {
        assertEquals(
            dates("2026-12-28", "2027-01-04"),
            Weekdays(setOf(MONDAY), d("2026-12-28"), d("2027-01-04")).dates(),
        )
        assertEquals(dates("2026-12-28"), Weekdays(setOf(MONDAY), d("2026-12-28"), d("2026-12-28")).dates())
        assertEquals(emptyList(), Weekdays(setOf(MONDAY), d("2026-12-29"), d("2027-01-03")).dates())
    }

    @Test
    fun anyWeekdaysTogether() {
        assertEquals(
            dates("2026-12-23", "2026-12-25", "2026-12-28", "2026-12-30", "2027-01-01"),
            Weekdays(setOf(MONDAY, WEDNESDAY, FRIDAY), d("2026-12-23"), d("2027-01-01")).dates(),
        )
        assertEquals(
            dates("2026-12-26", "2026-12-27", "2027-01-02", "2027-01-03"),
            Weekdays(setOf(SATURDAY, SUNDAY), d("2026-12-23"), d("2027-01-03")).dates(),
        )
    }

    @Test
    fun noWeekdayOrARangeBackwardsIsNoDay() {
        assertEquals(emptyList(), Weekdays(emptySet(), d("2026-12-23"), d("2027-01-31")).dates())
        assertEquals(emptyList(), Weekdays(everyDay, d("2027-01-31"), d("2026-12-23")).dates())
        assertEquals(emptyList(), Weeks(setOf(MONDAY), d("2026-12-23"), 0).dates())
        assertEquals(emptyList(), Weeks(setOf(MONDAY), d("2026-12-23"), -3).dates())
        assertEquals(emptyList(), Weeks(emptySet(), d("2026-12-23"), 4).dates())
    }

    @Test
    fun forNWeeksCountsFromTheStartDate() {
        // From a Wednesday: the next four Mondays.
        assertEquals(
            dates("2026-12-28", "2027-01-04", "2027-01-11", "2027-01-18"),
            Weeks(setOf(MONDAY), d("2026-12-23"), 4).dates(),
        )
        // From a Monday: that Monday and the three after it.
        assertEquals(
            dates("2026-12-28", "2027-01-04", "2027-01-11", "2027-01-18"),
            Weeks(setOf(MONDAY), d("2026-12-28"), 4).dates(),
        )
        // Two weekdays for two weeks from a Wednesday: the Wednesday comes before the Monday in each week.
        assertEquals(
            dates("2026-12-23", "2026-12-28", "2026-12-30", "2027-01-04"),
            Weeks(setOf(MONDAY, WEDNESDAY), d("2026-12-23"), 2).dates(),
        )
        assertEquals(7, Weeks(everyDay, d("2026-12-23"), 1).dates().size)
    }

    @Test
    fun aYearEndAndALeapDayAreOrdinaryDays() {
        assertEquals(
            dates("2027-12-30", "2027-12-31", "2028-01-01", "2028-01-02"),
            Weekdays(everyDay, d("2027-12-30"), d("2028-01-02")).dates(),
        )
        assertEquals(
            dates("2028-02-28", "2028-02-29", "2028-03-01"),
            Weekdays(everyDay, d("2028-02-28"), d("2028-03-01")).dates(),
        )
    }

    /**
     * The weeks in which the clocks change (US: Sun, Mar 14 and Sun, Nov 7 2027; EU: Sun, Mar 28 and Sun, Oct 31 2027)
     * have their seven days, each once: the schedule works on dates, and a day of 23 or 25 hours is one date.
     */
    @Test
    fun aWeekInWhichTheClocksChangeHasItsSevenDays() {
        for (monday in dates("2027-03-08", "2027-03-22", "2027-10-25", "2027-11-01")) {
            val week = Weeks(everyDay, monday, 1).dates()
            assertEquals(7, week.size, "$monday")
            assertEquals(7, week.toSet().size)
            assertEquals(DayOfWeek.entries, week.map { it.dayOfWeek })
        }
        // "Every Sunday" over the spring change and over the autumn one: no Sunday is missing or doubled.
        assertEquals(
            dates("2027-03-07", "2027-03-14", "2027-03-21", "2027-03-28", "2027-04-04"),
            Weekdays(setOf(SUNDAY), d("2027-03-01"), d("2027-04-04")).dates(),
        )
        assertEquals(
            dates("2027-10-24", "2027-10-31", "2027-11-07", "2027-11-14"),
            Weeks(setOf(SUNDAY), d("2027-10-24"), 4).dates(),
        )
    }

    @Test
    fun aYearOfDaysIsTheMostAndMoreIsSeenAsTooMany() {
        val year = Weekdays(everyDay, d("2027-01-01"), d("2028-01-01")).dates()
        assertEquals(TemplateSchedule.MAX_DAYS, year.size)
        assertEquals(d("2028-01-01"), year.last())

        // More than that: never a list of thousands of dates, only one more than the limit, to say "too many".
        val tooMany = Weekdays(everyDay, d("2027-01-01"), d("2099-12-31")).dates()
        assertEquals(TemplateSchedule.MAX_DAYS + 1, tooMany.size)
        assertEquals(TemplateSchedule.MAX_DAYS + 1, Weeks(everyDay, d("2027-01-01"), 53).dates().size)
        assertEquals(TemplateSchedule.MAX_DAYS + 1, Weeks(everyDay, d("2027-01-01"), Int.MAX_VALUE).dates().size)
        assertEquals(364, Weeks(everyDay, d("2027-01-01"), 52).dates().size)
        // One weekday for many years is fine as long as it is no more days than the limit.
        assertEquals(366, Weeks(setOf(MONDAY), d("2027-01-04"), 366).dates().size)
        assertTrue(Weeks(setOf(MONDAY), d("2027-01-04"), 367).dates().size > TemplateSchedule.MAX_DAYS)
        assertEquals(TemplateSchedule.MAX_DAYS + 1, Dates((0..400).map { LocalDate.fromEpochDays(21_000 + it) }).dates().size)
    }
}
