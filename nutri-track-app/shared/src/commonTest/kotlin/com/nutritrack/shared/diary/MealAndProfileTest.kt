package com.nutritrack.shared.diary

import com.nutritrack.shared.diary.model.DiaryEntry
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.diary.model.Totals
import com.nutritrack.shared.diary.model.Units
import com.nutritrack.shared.diary.model.UserProfile
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.assertClose
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class MealAndProfileTest {
    @Test
    fun defaultMealByLocalTime() {
        val cases = mapOf(
            "00:00" to Meal.BREAKFAST, "10:29" to Meal.BREAKFAST, "10:30" to Meal.LUNCH, "14:59" to Meal.LUNCH,
            "15:00" to Meal.DINNER, "20:59" to Meal.DINNER, "21:00" to Meal.SNACK, "23:59" to Meal.SNACK,
        )
        for ((time, meal) in cases) assertEquals(meal, Meal.forLocalTime(LocalTime.parse(time)), time)
    }

    @Test
    fun dayBoundaryFollowsTheUsersTimeZone() {
        // 23:30 in Los Angeles on Dec 2 is already Dec 3 in New York.
        val clock = MutableClock(Instant.parse("2026-12-03T07:30:00Z"))
        val pacific = UserProfile.defaults(TimeZone.of("America/Los_Angeles"))
        val eastern = UserProfile.defaults(TimeZone.of("America/New_York"))
        assertEquals(LocalDate(2026, 12, 2), pacific.today(clock))
        assertEquals(Meal.SNACK, pacific.defaultMeal(clock))
        assertEquals(LocalDate(2026, 12, 3), eastern.today(clock))
        assertEquals(Meal.BREAKFAST, eastern.defaultMeal(clock))
    }

    @Test
    fun languageOverrideWinsOverTheDevice() {
        val auto = UserProfile.defaults(TimeZone.UTC)
        assertEquals("ru", auto.language("ru"))
        assertEquals("ru", auto.language("ru-RU"))
        assertEquals("en", auto.language("de"))
        assertEquals("en", auto.language(null))
        assertEquals("ru", auto.copy(lang = "ru").language("en"))
    }

    @Test
    fun unitConversion() {
        assertClose(141.7475, Units.ouncesToGrams(5.0))
        assertClose(1.0, Units.gramsToOunces(28.3495), 1e-12)
        assertClose(236.588, Units.fluidOuncesToMl(8.0))
        assertClose(2.5, Units.fromGrams(Units.toGrams(2.5, DisplayUnit.OZ), DisplayUnit.OZ), 1e-12)
        assertEquals(60.0, Units.toGrams(60.0, DisplayUnit.G))
    }

    @Test
    fun totalsSumSnapshotsAndFlagUnknownValues() {
        val oatmeal = entry(228.0, 8.0, 4.0, 40.0)
        val quickAdd = entry(350.0, null, null, null)
        val totals = Totals.of(listOf(oatmeal, quickAdd))
        assertEquals(578.0, totals.kcal)
        assertEquals(8.0, totals.protein)
        assertTrue(totals.incomplete)
        assertFalse(Totals.of(listOf(oatmeal)).incomplete)
        assertNull(Totals.of(emptyList()).kcal)
    }

    private fun entry(kcal: Double?, protein: Double?, fat: Double?, carbs: Double?) = DiaryEntry(
        1, LocalDate(2026, 12, 2), Meal.LUNCH, null, null, null, "x", null, kcal, protein, fat, carbs, "user", 1,
        Instant.fromEpochMilliseconds(0),
    )
}
