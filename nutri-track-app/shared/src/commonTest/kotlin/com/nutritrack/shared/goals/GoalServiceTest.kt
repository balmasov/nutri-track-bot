package com.nutritrack.shared.goals

import com.nutritrack.shared.diary.input.ParsedInput
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.diary.model.UserProfile
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.assertClose
import com.nutritrack.shared.support.testCore
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class GoalServiceTest {
    private val clock = MutableClock(Instant.parse("2026-12-02T17:00:00Z"))
    private val core = testCore(clock).also(Fixtures::seed)
    private val goals = core.goals
    private val today = LocalDate(2026, 12, 2)

    @Test
    fun thereIsNoGoalUntilTheUserTypesOne() {
        assertNull(goals.get())
        val summary = goals.daySummary(today)
        assertNull(summary.goals)
        assertFalse(summary.kcal.hasGoal)
        assertNull(summary.kcal.remaining)
        assertNull(summary.kcal.goalMarkFraction)
    }

    @Test
    fun theGoalCardSetsKcalOnlyAndKeepsMacros() {
        val saved = assertNotNull(goals.setKcal(2000.0))
        assertEquals(2000.0, saved.kcal)
        assertFalse(saved.hasMacros)
        assertNull(saved.macrosKcal)
        assertEquals(clock.instant, saved.updatedAt)
        goals.save(DailyGoals.grams(2000.0, 140.0, 70.0, 200.0))
        val changed = assertNotNull(goals.setKcal(1800.0))
        assertEquals(1800.0, changed.kcal)
        assertEquals(140.0, changed.protein.grams)
    }

    @Test
    fun gramGoalsShowPercentOfTheKcalGoalAndWhatTheyAddUpTo() {
        val g = assertNotNull(goals.save(DailyGoals.grams(2000.0, 140.0, 70.0, 200.0)))
        assertEquals(MacroUnit.GRAMS, g.macroUnit)
        assertClose(1990.0, g.macrosKcal) // 560 + 630 + 800: information, not an error
        assertClose(28.0, g.protein.percent) // of the kcal goal
        assertClose(31.5, g.fat.percent)
        assertClose(40.0, g.carbs.percent)
        assertClose(99.5, g.percentTotal)
        assertEquals(Triple(140.0, 70.0, 200.0), g.typed)
    }

    @Test
    fun percentGoalsDeriveGramsFromTheKcalGoal() {
        val g = assertNotNull(goals.save(DailyGoals.percent(2000.0, 30.0, 30.0, 40.0)))
        assertEquals(MacroUnit.PERCENT, g.macroUnit)
        assertClose(150.0, g.protein.grams)
        assertClose(66.667, g.fat.grams, 0.001)
        assertClose(200.0, g.carbs.grams)
        assertClose(2000.0, g.macrosKcal)
        assertEquals(Triple(30.0, 30.0, 40.0), g.typed)
        // Without kcal, percentages have no grams.
        val noKcal = assertNotNull(goals.save(DailyGoals.percent(null, 30.0, null, null)))
        assertNull(noKcal.protein.grams)
        assertEquals(30.0, noKcal.protein.percent)
    }

    @Test
    fun everyFieldIsOptionalAndAnEmptyGoalClearsIt() {
        val proteinOnly = assertNotNull(goals.save(DailyGoals.grams(null, 120.0, null, null)))
        assertNull(proteinOnly.kcal)
        assertClose(100.0, proteinOnly.protein.percent) // no kcal goal: share of the macro energy
        assertNull(goals.save(DailyGoals.grams(null, null, null, null)))
        assertNull(goals.get())
        goals.setKcal(2100.0)
        goals.clear()
        assertNull(goals.get())
    }

    @Test
    fun onlyTyposAreRejected() {
        assertFailsWith<IllegalArgumentException> { goals.setKcal(0.0) }
        assertFailsWith<IllegalArgumentException> { goals.setKcal(200_000.0) }
        assertFailsWith<IllegalArgumentException> { goals.save(DailyGoals.percent(2000.0, 130.0, null, null)) }
        assertFailsWith<IllegalArgumentException> { goals.save(DailyGoals.grams(2000.0, -1.0, null, null)) }
        assertNotNull(goals.setKcal(900.0)) // no minimum-calorie warning by design
    }

    @Test
    fun theSummaryShowsProgressNeutrallyWhenOverTheGoal() {
        goals.save(DailyGoals.grams(2000.0, 100.0, 70.0, 250.0))
        core.diary.logQuickAdd(ParsedInput.QuickAdd(1450.0, 60.0, 50.0, 180.0), Meal.LUNCH)
        val under = goals.daySummary(today)
        assertEquals(1, under.entries)
        assertEquals(1450.0, under.kcal.consumed)
        assertEquals(550.0, under.kcal.remaining)
        assertEquals(0.0, under.kcal.over)
        assertFalse(under.kcal.isOver)
        assertEquals(1.0, under.kcal.goalMarkFraction)
        assertClose(0.725, under.kcal.filledFraction)
        assertEquals(0.0, under.kcal.overFraction)
        assertFalse(under.incomplete)

        core.diary.logQuickAdd(ParsedInput.QuickAdd(690.0, 50.0, 10.0, 60.0), Meal.DINNER)
        val over = goals.daySummary(today)
        assertEquals(2140.0, over.kcal.consumed)
        assertEquals(140.0, over.kcal.over)
        assertEquals(0.0, over.kcal.remaining)
        assertTrue(over.kcal.isOver)
        assertClose(2000.0 / 2140.0, over.kcal.goalMarkFraction) // the mark moves left
        assertClose(2000.0 / 2140.0, over.kcal.filledFraction)
        assertClose(140.0 / 2140.0, over.kcal.overFraction)
        assertClose(1.07, over.kcal.ratio)
        assertEquals(110.0, over.protein.consumed)
        assertEquals(100.0, over.protein.goal)
    }

    @Test
    fun missingValuesMakeTheTotalsAtLeast() {
        goals.setKcal(2000.0)
        core.diary.logQuickAdd(ParsedInput.QuickAdd(300.0, null, null, null), Meal.LUNCH)
        core.diary.logFood(Fixtures.RICE_COOKED, 200.0, Meal.LUNCH)
        val s = goals.daySummary(today)
        assertFalse(s.kcal.atLeast)
        assertTrue(s.protein.atLeast)
        assertTrue(s.incomplete)
        assertNull(s.protein.goal) // kcal-only goal: macro bars have no mark
        assertNull(s.protein.remaining)
    }

    @Test
    fun liteModeShowsKcalAndProteinOnly() {
        goals.save(DailyGoals.grams(2000.0, 100.0, 70.0, 250.0))
        core.profiles.setTrackingMode(UserProfile.LITE)
        val s = goals.daySummary(today)
        assertTrue(s.lite)
        assertNull(s.fat)
        assertNull(s.carbs)
        assertEquals(100.0, s.protein.goal)
        assertEquals(0, s.entries)
        assertEquals(2000.0, s.kcal.remaining) // nothing eaten yet
    }

    @Test
    fun aNegativeTotalCountsAsNothingEatenForTheBar() {
        // USDA "carbohydrate by difference" can be slightly negative; the stored total stays as it is.
        val carbs = GoalProgress(consumed = -0.43, goal = 250.0, atLeast = false)
        assertEquals(-0.43, carbs.consumed)
        assertEquals(250.0, carbs.remaining) // not 250.43 left
        assertEquals(0.0, carbs.over)
        assertEquals(0.0, carbs.ratio)
        assertEquals(0.0, carbs.filledFraction)
        assertEquals(1.0, carbs.goalMarkFraction)
    }
}
