package com.nutritrack.app.ui.templates

import com.nutritrack.shared.templates.TemplateSchedule
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The days a template or a copy goes to, as the user chooses them (S5-03 part 2): one day, days tapped in a
 * calendar, or weekdays from a date for some weeks or until a date. Nothing is written while something is missing.
 */
class DaysChoiceTest {
    /** A Wednesday. */
    private val start = LocalDate(2026, 12, 23)

    @Test
    fun itOpensOnOneDayTheStartAndAddsToWhatIsThere() {
        val choice = DaysChoice(start)
        assertEquals(DaysMode.ONE, choice.mode)
        assertNull(choice.missing)
        assertEquals(listOf(start), choice.schedule?.dates())
        assertFalse(choice.replace)
    }

    @Test
    fun severalDaysAreTheOnesTappedInDateOrder() {
        val choice = DaysChoice(start)
        choice.mode = DaysMode.SEVERAL
        assertEquals(DaysChoice.Missing.DAYS, choice.missing)
        assertNull(choice.schedule)

        choice.toggle(LocalDate(2026, 12, 30))
        choice.toggle(LocalDate(2026, 12, 24))
        choice.toggle(LocalDate(2026, 12, 26))
        assertEquals(
            listOf(LocalDate(2026, 12, 24), LocalDate(2026, 12, 26), LocalDate(2026, 12, 30)),
            choice.schedule?.dates(),
        )
        // A second tap takes the day out again.
        choice.toggle(LocalDate(2026, 12, 26))
        assertEquals(listOf(LocalDate(2026, 12, 24), LocalDate(2026, 12, 30)), choice.schedule?.dates())
    }

    @Test
    fun theCalendarMovesByMonthsAcrossTheYear() {
        val choice = DaysChoice(start)
        assertEquals(LocalDate(2026, 12, 1), choice.month)
        choice.showMonth(1)
        assertEquals(LocalDate(2027, 1, 1), choice.month)
        choice.showMonth(-2)
        assertEquals(LocalDate(2026, 11, 1), choice.month)
    }

    @Test
    fun byWeekdayStartsWithTheStartDaysWeekdayForFourWeeks() {
        val choice = DaysChoice(start)
        choice.mode = DaysMode.WEEKDAYS
        assertEquals(setOf(DayOfWeek.WEDNESDAY), choice.weekdays)
        assertNull(choice.missing)
        assertEquals(
            listOf(LocalDate(2026, 12, 23), LocalDate(2026, 12, 30), LocalDate(2027, 1, 6), LocalDate(2027, 1, 13)),
            choice.schedule?.dates(),
        )
        assertTrue(choice.schedule is TemplateSchedule.Weeks)
    }

    @Test
    fun everyMondayForFourWeeksIsTheNextFourMondays() {
        val choice = DaysChoice(start)
        choice.mode = DaysMode.WEEKDAYS
        choice.toggle(DayOfWeek.WEDNESDAY)
        assertEquals(DaysChoice.Missing.WEEKDAY, choice.missing)
        choice.toggle(DayOfWeek.MONDAY)
        assertEquals(
            listOf(LocalDate(2026, 12, 28), LocalDate(2027, 1, 4), LocalDate(2027, 1, 11), LocalDate(2027, 1, 18)),
            choice.schedule?.dates(),
        )
    }

    @Test
    fun theNumberOfWeeksIsDigitsOnlyAndMustBeThere() {
        val choice = DaysChoice(start)
        choice.mode = DaysMode.WEEKDAYS
        choice.typeWeeks("")
        assertEquals(DaysChoice.Missing.WEEKS, choice.missing)
        assertNull(choice.schedule)
        choice.typeWeeks("0")
        assertEquals(DaysChoice.Missing.WEEKS, choice.missing)
        choice.typeWeeks("2 w.")
        assertEquals("2", choice.weeksText)
        assertEquals(listOf(LocalDate(2026, 12, 23), LocalDate(2026, 12, 30)), choice.schedule?.dates())
        // No more digits than a number of weeks has: the 366-day limit refuses the rest anyway.
        choice.typeWeeks("12345")
        assertEquals("123", choice.weeksText)
    }

    @Test
    fun untilADateTakesTheWeekdaysOfTheRangeBothEndsIncluded() {
        val choice = DaysChoice(start)
        choice.mode = DaysMode.WEEKDAYS
        choice.untilDate = true
        // The end offered first is four weeks from the start, as "for 4 weeks" is.
        assertEquals(LocalDate(2027, 1, 19), choice.until)
        choice.toggle(DayOfWeek.FRIDAY)
        choice.until = LocalDate(2027, 1, 1)
        assertEquals(
            listOf(LocalDate(2026, 12, 23), LocalDate(2026, 12, 25), LocalDate(2026, 12, 30), LocalDate(2027, 1, 1)),
            choice.schedule?.dates(),
        )
        assertTrue(choice.schedule is TemplateSchedule.Weekdays)

        choice.until = LocalDate(2026, 12, 22)
        assertEquals(DaysChoice.Missing.RANGE, choice.missing)
        assertNull(choice.schedule)
    }

    @Test
    fun aLongRangeIsHandedOnWholeSoThatTheLimitCanRefuseIt() {
        val choice = DaysChoice(start)
        choice.mode = DaysMode.WEEKDAYS
        DayOfWeek.entries.forEach { if (it != DayOfWeek.WEDNESDAY) choice.toggle(it) }
        choice.typeWeeks("60")
        // 420 days: more than fit. The schedule says so by being longer than the limit; nothing is cut short here.
        assertTrue(choice.schedule!!.dates().size > TemplateSchedule.MAX_DAYS)
    }

    @Test
    fun aMonthIsRowsOfSevenWithGapsForTheOtherMonths() {
        // December 2026 starts on a Tuesday; the week starts on Sunday.
        val sundayFirst = (0..6).map { day(2026, 11, 29, it) }
        val weeks = monthWeeks(LocalDate(2026, 12, 1), sundayFirst)
        assertEquals(5, weeks.size)
        assertTrue(weeks.all { it.size == 7 })
        assertEquals(listOf(null, null, 1, 2, 3, 4, 5), weeks.first().map { it?.day })
        assertEquals(listOf(27, 28, 29, 30, 31, null, null), weeks.last().map { it?.day })
        assertEquals((1..31).toList(), weeks.flatten().filterNotNull().map { it.day })

        // The same month with the week starting on Monday.
        val mondayFirst = (0..6).map { day(2026, 11, 30, it) }
        assertEquals(listOf(null, 1, 2, 3, 4, 5, 6), monthWeeks(LocalDate(2026, 12, 1), mondayFirst).first().map { it?.day })

        // February 2026 starts on a Sunday and has exactly four weeks.
        val february = monthWeeks(LocalDate(2026, 2, 1), (0..6).map { day(2026, 2, 1, it) })
        assertEquals(4, february.size)
        assertTrue(february.flatten().none { it == null })
    }

    @Test
    fun aWeekGoesOntoWholeWeeksAndNothingElse() {
        val choice = DaysChoice(start, weeksOnly = true)
        assertEquals(DaysMode.WEEKS, choice.mode)
        // Nothing is chosen at first: a copied week never lands by itself.
        assertEquals(DaysChoice.Missing.WEEK_STARTS, choice.missing)
        assertNull(choice.targets)
        assertNull(choice.schedule)

        choice.toggleWeek(LocalDate(2027, 1, 3))
        choice.toggleWeek(LocalDate(2026, 12, 27))
        assertNull(choice.missing)
        // The first day of each week, in date order; the days themselves come from what is copied.
        assertEquals(listOf(LocalDate(2026, 12, 27), LocalDate(2027, 1, 3)), choice.targets)
        assertNull(choice.schedule)

        // A second tap takes the week out again.
        choice.toggleWeek(LocalDate(2026, 12, 27))
        assertEquals(listOf(LocalDate(2027, 1, 3)), choice.targets)
        choice.toggleWeek(LocalDate(2027, 1, 3))
        assertEquals(DaysChoice.Missing.WEEK_STARTS, choice.missing)
    }

    @Test
    fun theTargetsOfDaysAreTheDaysOfTheSchedule() {
        val choice = DaysChoice(start)
        assertEquals(listOf(start), choice.targets)
        choice.mode = DaysMode.SEVERAL
        assertNull(choice.targets)
        choice.toggle(LocalDate(2026, 12, 30))
        choice.toggle(LocalDate(2026, 12, 24))
        assertEquals(listOf(LocalDate(2026, 12, 24), LocalDate(2026, 12, 30)), choice.targets)
        assertFalse(choice.weeksOnly)
    }

    private fun day(year: Int, month: Int, day: Int, plus: Int): LocalDate = LocalDate(year, month, day).plus(plus, DateTimeUnit.DAY)
}
