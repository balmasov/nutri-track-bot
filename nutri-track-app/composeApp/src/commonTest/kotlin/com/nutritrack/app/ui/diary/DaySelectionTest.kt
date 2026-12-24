package com.nutritrack.app.ui.diary

import com.nutritrack.shared.diary.model.DiaryEntry
import com.nutritrack.shared.diary.model.Meal
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

/** Selecting entries of a day is a mode of its own: how it starts, what a tap does in it, and that only Back, ✕ or an action end it. */
class DaySelectionTest {
    private fun entry(id: Long) = DiaryEntry(
        id = id, localDate = LocalDate(2026, 12, 23), meal = Meal.LUNCH, foodId = null, recipeVersionId = null, savedMealId = null,
        description = "Entry $id", grams = 100.0, kcal = 100.0, protein = null, fat = null, carbs = null, source = "user", batchId = 0,
        createdAt = Instant.fromEpochMilliseconds(0),
    )

    @Test
    fun aDayStartsWithNothingBeingSelected() {
        assertFalse(DaySelection.OFF.on)
        assertEquals(emptySet(), DaySelection.OFF.ids)
    }

    @Test
    fun aLongPressStartsSelectingWithThatEntry() {
        val selection = DaySelection.OFF.toggled(7)
        assertTrue(selection.on)
        assertEquals(setOf(7L), selection.ids)
    }

    @Test
    fun selectInTheDayMenuStartsSelectingWithNothingSelected() {
        assertTrue(DaySelection.STARTED.on)
        assertEquals(emptySet(), DaySelection.STARTED.ids)
        assertEquals(setOf(3L), DaySelection.STARTED.toggled(3).ids)
    }

    @Test
    fun aTapSelectsAndTakesOutAgain() {
        val two = DaySelection.STARTED.toggled(1).toggled(2)
        assertEquals(setOf(1L, 2L), two.ids)
        assertEquals(setOf(2L), two.toggled(1).ids)
    }

    @Test
    fun takingTheLastOneOutKeepsSelecting() {
        val none = DaySelection.OFF.toggled(7).toggled(7)
        assertTrue(none.on, "only Back, ✕ or an action end selecting")
        assertEquals(emptySet(), none.ids)
    }

    @Test
    fun anEntryThatLeftTheDayIsNotSelectedAnyMore() {
        // Deleted on the user's other phone, or by a coach, while it was ticked here.
        val selection = DaySelection.STARTED.toggled(1).toggled(2).toggled(3)
        assertEquals(setOf(1L, 3L), selection.of(listOf(entry(1), entry(3), entry(4))))
        assertEquals(emptySet(), selection.of(emptyList()))
    }
}
