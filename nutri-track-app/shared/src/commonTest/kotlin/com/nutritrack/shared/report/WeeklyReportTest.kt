package com.nutritrack.shared.report

import com.nutritrack.shared.diary.input.ParsedInput
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.testCore
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/** UX foundation 3.7 and 8.3 "Report" (U17). */
class WeeklyReportTest {
    // Wed, Dec 2 2026, noon in New York
    private val clock = MutableClock(Instant.parse("2026-12-02T17:00:00Z"))
    private val core = testCore(clock).also(Fixtures::seed)
    private val sunday = LocalDate(2026, 11, 29)

    @Test
    fun averagesAreOverTheDaysWithEntriesAndAnEmptyDayIsEmpty() {
        core.diary.logQuickAdd(ParsedInput.QuickAdd(1800.0, 100.0, 60.0, 200.0), Meal.LUNCH, LocalDate(2026, 11, 30))
        core.diary.logQuickAdd(ParsedInput.QuickAdd(2200.0, 120.0, 80.0, 240.0), Meal.LUNCH, LocalDate(2026, 12, 2))
        val week = core.report.week(sunday)

        assertEquals(7, week.days.size)
        assertEquals(sunday, week.start)
        assertEquals(LocalDate(2026, 12, 5), week.end)
        assertEquals(2, week.daysWithEntries)
        assertNull(week.days[0].total) // Sunday: nothing logged, not 0 kcal
        assertFalse(week.days[0].logged)
        assertEquals(1800.0, week.days[1].total?.kcal)
        // 2 logged days, not 7: (1800 + 2200) / 2
        assertEquals(2000.0, week.kcal)
        assertEquals(110.0, week.protein)
        assertEquals(70.0, week.fat)
        assertEquals(220.0, week.carbs)
        assertFalse(week.incomplete)
        assertEquals(2200.0, week.maxKcal)
    }

    @Test
    fun anEmptyWeekHasNoAveragesAndAMissingValueMakesThemIncomplete() {
        val empty = core.report.week(LocalDate(2026, 11, 1))
        assertEquals(0, empty.daysWithEntries)
        assertNull(empty.kcal)
        assertNull(empty.protein)
        assertNull(empty.maxKcal)
        assertFalse(empty.incomplete)

        core.diary.logQuickAdd(ParsedInput.QuickAdd(500.0, null, null, null), Meal.LUNCH, LocalDate(2026, 12, 1))
        core.diary.logFood(Fixtures.RICE_COOKED, 150.0, Meal.DINNER, LocalDate(2026, 12, 3))
        val week = core.report.week(sunday)
        assertTrue(week.incomplete)
        // protein is known on one day only: the average is over that day
        val rice = assertNotNull(core.diary.day(LocalDate(2026, 12, 3)).single().protein)
        assertEquals(rice, week.protein)
    }

    @Test
    fun theGoalLineIsTheKcalGoal() {
        assertNull(core.report.week(sunday).goalKcal)
        core.goals.setKcal(2100.0)
        assertEquals(2100.0, core.report.week(sunday).goalKcal)
    }

    @Test
    fun theWeekStartsOnTheGivenFirstDay() {
        val wednesday = LocalDate(2026, 12, 2)
        assertEquals(LocalDate(2026, 11, 29), WeeklyReportService.weekStart(wednesday, DayOfWeek.SUNDAY))
        assertEquals(LocalDate(2026, 11, 30), WeeklyReportService.weekStart(wednesday, DayOfWeek.MONDAY))
        assertEquals(LocalDate(2026, 11, 28), WeeklyReportService.weekStart(wednesday, DayOfWeek.SATURDAY))
        assertEquals(wednesday, WeeklyReportService.weekStart(wednesday, DayOfWeek.WEDNESDAY))
    }
}
