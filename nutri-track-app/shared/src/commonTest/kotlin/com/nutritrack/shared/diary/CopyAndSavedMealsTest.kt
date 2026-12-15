package com.nutritrack.shared.diary

import com.nutritrack.shared.diary.input.ParsedInput
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.testCore
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** UX foundation 8.3 "Copy and repeat" (U8, U9): copy to any date, multi-select actions, saved meals. */
class CopyAndSavedMealsTest {
    // 12:00 in New York on Wed, Dec 2 2026
    private val clock = MutableClock(Instant.parse("2026-12-02T17:00:00Z"))
    private val core = testCore(clock).also(Fixtures::seed)
    private val diary = core.diary
    private val today = LocalDate(2026, 12, 2)
    private val yesterday = LocalDate(2026, 12, 1)
    private val lastWeek = LocalDate(2026, 11, 25)

    @Test
    fun aMealOrADayIsCopiedToAnyDateWithTheSourceSnapshots() {
        val rice = diary.logFood(Fixtures.RICE_COOKED, 150.0, Meal.BREAKFAST, yesterday).entries.single()
        diary.changeGrams(rice.id, 210.0) // the snapshot follows the amount: the copy must carry exactly this
        val source = assertNotNull(diary.entry(rice.id))
        diary.logQuickAdd(ParsedInput.QuickAdd(350.0, 20.0, null, null), Meal.BREAKFAST, yesterday)
        diary.logFood(Fixtures.OIL, 10.0, Meal.DINNER, yesterday)

        // "Copy from yesterday" on today's breakfast
        val copied = assertNotNull(diary.copy(yesterday, Meal.BREAKFAST, today, Meal.BREAKFAST))
        assertEquals(today, copied.date)
        assertEquals(2, copied.entries.size)
        val riceCopy = copied.entries.first()
        assertEquals(source.kcal, riceCopy.kcal)
        assertEquals(source.protein, riceCopy.protein)
        assertEquals(210.0, riceCopy.grams)
        assertEquals(350.0, copied.entries[1].kcal) // a quick add too: its snapshot
        assertNull(copied.entries[1].fat) // unknown stays unknown

        // "Copy to…" a date in the past, and the whole day with its meals ("Copy day from…")
        assertEquals(lastWeek, diary.copy(yesterday, Meal.DINNER, lastWeek)?.entries?.single()?.localDate)
        val day = assertNotNull(diary.copy(yesterday, null, LocalDate(2026, 12, 5)))
        assertEquals(listOf(Meal.BREAKFAST, Meal.BREAKFAST, Meal.DINNER), day.entries.map { it.meal })

        // nothing to copy, and Undo of a copy
        assertNull(diary.copy(LocalDate(2026, 10, 1), Meal.LUNCH, today))
        assertEquals(2, diary.undo(copied.batchId).size)
        assertTrue(diary.day(today).isEmpty())
    }

    @Test
    fun chosenEntriesAreCopiedMovedAndDeletedWithUndo() {
        val a = diary.logFood(Fixtures.RICE_COOKED, 150.0, Meal.LUNCH).entries.single()
        val b = diary.logFood(Fixtures.OIL, 10.0, Meal.LUNCH).entries.single()
        val c = diary.logFood(Fixtures.BUCKWHEAT_COOKED, 200.0, Meal.DINNER).entries.single()

        val copy = assertNotNull(diary.copyEntries(listOf(a.id, c.id), yesterday))
        assertEquals(listOf(Meal.LUNCH, Meal.DINNER), copy.entries.map { it.meal }) // their own meals
        assertEquals(listOf(Meal.SNACK), diary.copyEntries(listOf(b.id), yesterday, Meal.SNACK)?.entries?.map { it.meal })
        assertNull(diary.copyEntries(emptyList(), yesterday))

        // move to another day and meal: same snapshot, Undo puts them back
        val before = diary.move(listOf(a.id, b.id), lastWeek, Meal.BREAKFAST)
        assertEquals(listOf(a.id, b.id), before.map { it.id })
        assertEquals(listOf(c.id), diary.day(today).map { it.id })
        val moved = diary.day(lastWeek)
        assertEquals(listOf(Meal.BREAKFAST, Meal.BREAKFAST), moved.map { it.meal })
        assertEquals(a.kcal, moved.first().kcal)
        diary.revert(before)
        assertEquals(listOf(a.id, b.id, c.id), diary.day(today).map { it.id })
        assertEquals(listOf(Meal.LUNCH, Meal.LUNCH, Meal.DINNER), diary.day(today).map { it.meal })

        // move within the day, keeping meals when none is given
        diary.move(listOf(c.id), today, Meal.SNACK)
        assertEquals(Meal.SNACK, diary.entry(c.id)?.meal)

        // delete several, Undo
        val deleted = diary.delete(listOf(a.id, c.id))
        assertEquals(listOf(b.id), diary.day(today).map { it.id })
        diary.revert(deleted)
        assertEquals(3, diary.day(today).size)
        assertEquals(Meal.SNACK, diary.entry(c.id)?.meal)
    }

    @Test
    fun savedMealsAreSavedFromChosenEntriesLoggedOnAnyDateRenamedAndDeletedWithUndo() {
        val rice = diary.logFood(Fixtures.RICE_COOKED, 150.0, Meal.LUNCH).entries.single()
        val oil = diary.logFood(Fixtures.OIL, 10.0, Meal.LUNCH).entries.single()
        val quick = diary.logQuickAdd(ParsedInput.QuickAdd(90.0, null, null, null), Meal.LUNCH).entries.single()

        // a quick add has nothing to log again; a blank name saves nothing
        assertNull(diary.saveAsMeal(listOf(quick.id), "Coffee"))
        assertNull(diary.saveAsMeal(listOf(rice.id), "  "))
        val saved = assertNotNull(diary.saveAsMeal(listOf(rice.id, oil.id, quick.id), "  Rice bowl "))
        assertEquals("Rice bowl", saved.name)
        assertEquals(2, saved.items)

        // what it adds up to, and one tap logs it on any date
        val totals = assertNotNull(diary.savedMealTotals(saved.id))
        assertEquals(rice.kcal!! + oil.kcal!!, totals.kcal!!, 0.01)
        val logged = assertNotNull(diary.logSavedMeal(saved.id, Meal.DINNER, lastWeek))
        assertEquals(listOf(lastWeek, lastWeek), logged.entries.map { it.localDate })
        assertEquals(listOf(Meal.DINNER, Meal.DINNER), logged.entries.map { it.meal })
        assertEquals(totals.kcal!!, logged.entries.sumOf { it.kcal!! }, 0.01)

        // rename
        assertTrue(diary.renameSavedMeal(saved.id, "Lunch bowl"))
        assertFalse(diary.renameSavedMeal(saved.id, " "))
        assertEquals("Lunch bowl", diary.savedMeals().single().name)

        // delete, Undo: the same meal with its items, and the entries logged from it point at it again
        val deleted = assertNotNull(diary.deleteSavedMeal(saved.id))
        assertTrue(diary.savedMeals().isEmpty())
        assertNull(diary.day(lastWeek).first().savedMealId)
        diary.restoreSavedMeal(deleted)
        assertEquals(listOf(saved.id), diary.savedMeals().map { it.id })
        assertEquals(2, diary.savedMeals().single().items)
        assertEquals(saved.id, diary.day(lastWeek).first().savedMealId)
        assertNotNull(diary.logSavedMeal(saved.id, Meal.LUNCH))
    }

    @Test
    fun undoOfACopyStillHasItsFiveMinutes() {
        diary.logFood(Fixtures.RICE_COOKED, 150.0, Meal.LUNCH, yesterday)
        val copied = assertNotNull(diary.copy(yesterday, Meal.LUNCH, today))
        clock.advance(6.minutes)
        assertTrue(diary.undo(copied.batchId).isEmpty())
    }
}
