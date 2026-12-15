package com.nutritrack.shared.diary

import com.nutritrack.shared.diary.input.ParsedInput
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.diary.model.Totals
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.OffProduct
import com.nutritrack.shared.food.product.ProductRef
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.assertClose
import com.nutritrack.shared.support.testCore
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class DiaryServiceTest {
    // 12:00 in New York on Wed, Dec 2 2026: lunch time
    private val clock = MutableClock(Instant.parse("2026-12-02T17:00:00Z"))
    private val core = testCore(clock).also(Fixtures::seed)
    private val diary = core.diary
    private val today = LocalDate(2026, 12, 2)

    @Test
    fun theDayAndTheDefaultMealFollowTheUsersZone() {
        assertEquals(today, diary.today())
        assertEquals(Meal.LUNCH, diary.defaultMeal())
        clock.instant = Instant.parse("2026-12-03T04:30:00Z") // 23:30 in New York
        assertEquals(today, diary.today())
        assertEquals(Meal.SNACK, diary.defaultMeal())
        assertTrue(core.profiles.followsDeviceZone())
        core.profiles.setZone("Europe/Moscow")
        assertFalse(core.profiles.followsDeviceZone())
        assertEquals(LocalDate(2026, 12, 3), diary.today())
        assertEquals(Meal.BREAKFAST, diary.defaultMeal())
        core.profiles.setDisplayUnit(com.nutritrack.shared.diary.model.DisplayUnit.OZ) // other settings keep the zone
        assertFalse(core.profiles.followsDeviceZone())
        core.profiles.setZone(null)
        assertTrue(core.profiles.followsDeviceZone())
    }

    @Test
    fun aLoggedFoodSnapshotsItsValues() {
        val logged = diary.logFood(Fixtures.BUCKWHEAT_COOKED, 210.04, Meal.LUNCH)
        val entry = logged.entries.single()
        assertEquals(today, logged.date)
        assertEquals(210.0, entry.grams)
        assertClose(193.2, entry.kcal)
        assertClose(7.098, entry.protein)
        assertEquals("fdc_sr_legacy", entry.source)
        assertEquals("Buckwheat groats, roasted, cooked", entry.description)
        assertEquals(listOf(entry), diary.day(today))
    }

    @Test
    fun labelServingsUseTheLabelValuesAndTheBrandIsInTheName() {
        val granola = assertNotNull(core.catalog.find(ProductRef.food(Fixtures.GRANOLA)))
        assertEquals("2 BARS", granola.serving?.description)
        assertEquals(253.0, granola.packageSize)
        val entry = diary.logProduct(granola, null, 1.5, Meal.SNACK).entries.single()
        assertEquals(76.5, entry.grams)
        assertEquals(1.5, entry.servings)
        assertEquals(345.0, entry.kcal) // 1.5 × 230 from the label, not 76.5 g × 471/100
        assertEquals("Nature Valley Crunchy Granola, Oats & Honey", entry.description)
        val byGrams = diary.logProduct(granola, 51.0, null, Meal.SNACK).entries.single()
        assertClose(240.21, byGrams.kcal)
        assertNull(byGrams.servings)
    }

    @Test
    fun openFoodFactsProductsStayInTheirOwnTable() {
        core.offProducts.upsert(listOf(OffProduct("3017620422003", "Nutella", "Ferrero", Nutrients(539.0, 6.3, 30.9, 57.5),
            "15 g", 15.0, "en:france", null, "api", 400.0)))
        val nutella = assertNotNull(core.catalog.find(ProductRef.off("3017620422003")))
        val entry = diary.logProduct(nutella, null, 2.0, Meal.BREAKFAST).entries.single()
        assertNull(entry.foodId)
        assertEquals("3017620422003", entry.offCode)
        assertEquals(30.0, entry.grams)
        assertClose(161.7, entry.kcal)
        assertEquals("off", entry.source)
        assertEquals("Ferrero Nutella", entry.description)
    }

    @Test
    fun quickAddHasOnlyTheTypedValues() {
        val entry = diary.logQuickAdd(ParsedInput.QuickAdd(350.0, 20.0, null, null), Meal.LUNCH).entries.single()
        assertEquals(DiaryService.QUICK_ADD_DESCRIPTION, entry.description)
        assertNull(entry.grams)
        assertNull(entry.fat)
        assertTrue(entry.quickAdd)
        val totals = Totals.of(diary.day(today))
        assertEquals(350.0, totals.kcal)
        assertTrue(totals.incomplete)
    }

    @Test
    fun undoWorksForFiveMinutes() {
        val first = diary.logFood(Fixtures.RICE_COOKED, 150.0, Meal.LUNCH)
        clock.advance(4.minutes)
        assertEquals(first.entries, diary.undo(first.batchId))
        assertEquals(emptyList(), diary.day(today))
        val second = diary.logFood(Fixtures.RICE_COOKED, 150.0, Meal.LUNCH)
        clock.advance(6.minutes)
        assertEquals(emptyList(), diary.undo(second.batchId))
        assertEquals(1, diary.day(today).size)
    }

    @Test
    fun editingTheAmountScalesTheSnapshotAndHistoryIsKept() {
        val entry = diary.logFood(Fixtures.RICE_COOKED, 200.0, Meal.LUNCH).entries.single()
        val less = assertNotNull(diary.adjustGrams(entry.id, -50.0))
        assertEquals(150.0, less.grams)
        assertClose(195.0, less.kcal)
        assertEquals(1.0, diary.adjustGrams(entry.id, -500.0)?.grams)
        assertEquals(Meal.DINNER, diary.changeMeal(entry.id, Meal.DINNER)?.meal)
        assertNotNull(diary.delete(entry.id))
        assertNull(diary.entry(entry.id))
        assertEquals(emptyList(), diary.day(today))
    }

    @Test
    fun aServingsEntryKeepsItsServingsWhenTheAmountChanges() {
        val granola = assertNotNull(core.catalog.find(ProductRef.food(Fixtures.GRANOLA)))
        val entry = diary.logProduct(granola, null, 1.0, Meal.SNACK).entries.single()
        val doubled = assertNotNull(diary.changeGrams(entry.id, 102.0))
        assertClose(2.0, doubled.servings)
        assertClose(460.0, doubled.kcal)
    }

    @Test
    fun revertUndoesAnEditAndADelete() {
        val entry = diary.logFood(Fixtures.RICE_COOKED, 150.0, Meal.LUNCH).entries.single()
        diary.changeGrams(entry.id, 300.0)
        diary.changeMeal(entry.id, Meal.DINNER)
        val back = assertNotNull(diary.revert(entry))
        assertEquals(150.0, back.grams)
        assertEquals(Meal.LUNCH, back.meal)
        assertClose(entry.kcal ?: 0.0, back.kcal)
        // a deleted entry comes back
        assertNotNull(diary.delete(entry.id))
        assertNull(diary.entry(entry.id))
        assertEquals(entry.id, diary.revert(entry)?.id)
        assertEquals(listOf(entry.id), diary.day(today).map { it.id })
    }

    @Test
    fun repeatCopyAndSavedMeals() {
        diary.logFood(Fixtures.BUCKWHEAT_COOKED, 150.0, Meal.LUNCH)
        diary.logQuickAdd(ParsedInput.QuickAdd(120.0, null, null, null), Meal.LUNCH)
        val lunch = diary.day(today)
        // a repeat logs the food again with the same amount, now
        val repeated = assertNotNull(diary.repeat(lunch[0].id, Meal.DINNER)).entries.single()
        assertEquals(Meal.DINNER, repeated.meal)
        assertEquals(150.0, repeated.grams)
        // a quick add is copied
        assertEquals(120.0, diary.repeat(lunch[1].id, Meal.SNACK)?.entries?.single()?.kcal)
        // a repeat from the diary of another day logs on that day
        val earlier = LocalDate(2026, 11, 30)
        val back = assertNotNull(diary.repeat(lunch[0].id, Meal.LUNCH, earlier))
        assertEquals(earlier, back.date)
        assertEquals(earlier, back.entries.single().localDate)
        assertEquals(earlier, diary.repeat(lunch[1].id, Meal.LUNCH, earlier)?.entries?.single()?.localDate)
        diary.undo(back.batchId)
        // yesterday's lunch to today's breakfast
        clock.advance(1.days)
        val copied = assertNotNull(diary.copyToToday(today, Meal.LUNCH, Meal.BREAKFAST))
        assertEquals(LocalDate(2026, 12, 3), copied.date)
        assertEquals(listOf(Meal.BREAKFAST, Meal.BREAKFAST), copied.entries.map { it.meal })
        assertNull(diary.copyToToday(LocalDate(2026, 11, 1), null, null))
        // a saved meal holds only foods with an amount
        assertEquals(1, diary.saveMeal(today, Meal.LUNCH, "Usual lunch"))
        val saved = diary.savedMeals().single()
        assertEquals("Usual lunch", saved.name)
        val logged = assertNotNull(diary.logSavedMeal(saved.id, Meal.LUNCH)).entries.single()
        assertEquals(saved.id, logged.savedMealId)
        assertEquals(0, diary.saveMeal(today, Meal.BREAKFAST, "Nothing"))
    }

    @Test
    fun recentAndFrequentFoods() {
        repeat(3) { diary.logFood(Fixtures.RICE_COOKED, 150.0, Meal.LUNCH) }
        diary.logFood(Fixtures.OIL, 10.0, Meal.LUNCH)
        diary.logFood(Fixtures.BUCKWHEAT_COOKED, 200.0, Meal.DINNER)
        diary.logQuickAdd(ParsedInput.QuickAdd(100.0, null, null, null), Meal.SNACK)
        assertEquals(listOf("f${Fixtures.BUCKWHEAT_COOKED}", "f${Fixtures.OIL}", "f${Fixtures.RICE_COOKED}"), diary.recent().map { it.key })
        val frequent = diary.frequent()
        assertEquals("f${Fixtures.RICE_COOKED}", frequent.first().key)
        assertEquals(3, frequent.first().count)
        // lite mode lists only energy-dense foods (olive oil, not rice)
        assertEquals(listOf("f${Fixtures.OIL}"), diary.recent(lite = true).map { it.key })
        // more than 30 days later nothing is frequent, but recent stays
        clock.advance(40.days)
        assertEquals(emptyList(), diary.frequent())
        assertEquals(3, diary.recent().size)
    }

    @Test
    fun dayTotalsForTheCalendar() {
        diary.logFood(Fixtures.RICE_COOKED, 100.0, Meal.LUNCH)
        diary.logQuickAdd(ParsedInput.QuickAdd(200.0, null, null, null), Meal.DINNER)
        diary.logFood(Fixtures.RICE_COOKED, 100.0, Meal.LUNCH, LocalDate(2026, 11, 30))
        val totals = diary.dayTotals(LocalDate(2026, 11, 29), today)
        assertEquals(listOf(LocalDate(2026, 11, 30), today), totals.map { it.date })
        assertEquals(330.0, totals[1].kcal)
        assertEquals(2, totals[1].entries)
        assertTrue(totals[1].incomplete)
        assertEquals(false, totals[0].incomplete)
    }
}
