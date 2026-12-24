package com.nutritrack.shared.diary

import com.nutritrack.shared.diary.DiaryService.EntryEdit
import com.nutritrack.shared.diary.DiaryService.EntryEdit.Amount
import com.nutritrack.shared.diary.input.ParsedInput
import com.nutritrack.shared.diary.model.DiaryEntry
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.OffProduct
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.food.product.ProductRef
import com.nutritrack.shared.food.rawcooked.WeighedAs
import com.nutritrack.shared.food.rawcooked.YieldFactor
import com.nutritrack.shared.recipe.RecipeService
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.assertClose
import com.nutritrack.shared.support.testCore
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/** S5-03 part 1: everything the edit sheet can change about a diary entry, in one step and with one Undo. */
class DiaryEditTest {
    // 12:00 in New York on Wed, Dec 2 2026
    private val clock = MutableClock(Instant.parse("2026-12-02T17:00:00Z"))
    private val core = testCore(clock).also(Fixtures::seed)
    private val diary = core.diary
    private val today = LocalDate(2026, 12, 2)

    private fun rice(grams: Double = 150.0, meal: Meal = Meal.LUNCH): DiaryEntry =
        diary.logFood(Fixtures.RICE_COOKED, grams, meal).entries.single()

    private fun edited(e: DiaryEntry, edit: EntryEdit): DiaryEntry {
        assertEquals(e, diary.edit(e.id, edit), "edit returns the entry as it was")
        return assertNotNull(diary.entry(e.id))
    }

    private val uuid = Regex("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")

    @Test
    fun everyEntryHasItsOwnNameAndIsTheUsers() {
        val a = rice()
        val b = rice()
        val quick = diary.logQuickAdd(ParsedInput.QuickAdd(350.0, 20.0, null, null), Meal.LUNCH).entries.single()
        for (e in listOf(a, b, quick)) {
            assertTrue(uuid.matches(e.uid), e.uid)
            assertNull(e.author)
            assertFalse(e.edited)
        }
        assertEquals(3, setOf(a.uid, b.uid, quick.uid).size)
        assertEquals(a, diary.byUid(a.uid)?.first)
        assertNull(diary.byUid("00000000-0000-4000-8000-000000000000"))
    }

    @Test
    fun aNewAmountScalesWhatWasLogged() {
        val e = rice(150.0)
        val more = edited(e, EntryEdit(amount = Amount(300.04)))
        assertEquals(300.0, more.grams)
        assertClose(390.0, more.kcal)
        assertClose(2 * e.protein!!, more.protein)
        assertFalse(more.edited)
        // What does not change: the name, the day, when it was logged, the batch.
        assertEquals(e.copy(grams = more.grams, kcal = more.kcal, protein = more.protein, fat = more.fat, carbs = more.carbs), more)
    }

    @Test
    fun theAmountAndTheMealChangeInOneStepAndOneUndoPutsBothBack() {
        val e = rice(150.0)
        val changed = edited(e, EntryEdit(meal = Meal.DINNER, amount = Amount(200.0)))
        assertEquals(Meal.DINNER, changed.meal)
        assertEquals(200.0, changed.grams)
        assertEquals(e, diary.revert(e))
    }

    @Test
    fun anotherFoodKeepsTheMealTheTimeAndTheGrams() {
        val e = rice(150.0, Meal.BREAKFAST)
        clock.advance(3.hours)
        val banana = assertNotNull(core.catalog.find(ProductRef.food(Fixtures.BANANA_SR)))
        val changed = edited(e, EntryEdit(food = ProductRef.food(Fixtures.BANANA_SR)))
        assertEquals(Fixtures.BANANA_SR, changed.foodId)
        assertEquals(banana.diaryName(), changed.description)
        assertEquals(150.0, changed.grams)
        assertEquals(Meal.BREAKFAST, changed.meal)
        assertEquals(today, changed.localDate)
        assertEquals(e.createdAt, changed.createdAt)
        assertEquals(e.batchId, changed.batchId)
        assertEquals(e.uid, changed.uid)
        assertEquals(e.id, changed.id)
        // The snapshot is the new food's.
        assertClose(banana.forGrams(150.0).kcal!!, changed.kcal)
        assertClose(banana.forGrams(150.0).carbs!!, changed.carbs)
        assertEquals(banana.source.dbValue, changed.source)
        assertEquals(listOf(changed), diary.day(today))
        // One Undo: the rice is back, with its values.
        assertEquals(e, diary.revert(e))
    }

    @Test
    fun anotherFoodWithAnotherAmountAtOnce() {
        val e = rice(150.0)
        val changed = edited(e, EntryEdit(food = ProductRef.food(Fixtures.BANANA_SR), amount = Amount(120.0), meal = Meal.SNACK))
        val banana = assertNotNull(core.catalog.find(ProductRef.food(Fixtures.BANANA_SR)))
        assertEquals(120.0, changed.grams)
        assertEquals(Meal.SNACK, changed.meal)
        assertClose(banana.forGrams(120.0).kcal!!, changed.kcal)
    }

    @Test
    fun aPackagedProductInItsPlaceByServingsOrByGrams() {
        val e = rice(150.0)
        // 2 servings: the label's values, and the grams of 2 servings.
        val bars = edited(e, EntryEdit(food = ProductRef.food(Fixtures.GRANOLA), amount = Amount(102.0, servings = 2.0)))
        assertEquals(Fixtures.GRANOLA, bars.foodId)
        assertEquals(2.0, bars.servings)
        assertEquals(102.0, bars.grams)
        assertEquals(460.0, bars.kcal)
        assertEquals("Nature Valley Crunchy Granola, Oats & Honey", bars.description)
        // Back to grams: per 100 g, and no servings.
        val grams = edited(bars, EntryEdit(amount = Amount(51.0)))
        assertNull(grams.servings)
        assertClose(230.0, grams.kcal) // the snapshot is scaled: half of 460
        // An Open Food Facts product: it stays in its own table.
        core.offProducts.upsert(listOf(OffProduct("3017620422003", "Nutella", "Ferrero", Nutrients(539.0, 6.3, 30.9, 57.5),
            "15 g", 15.0, "en:france", null, "api", 400.0)))
        val nutella = edited(grams, EntryEdit(food = ProductRef.off("3017620422003"), amount = Amount(30.0)))
        assertNull(nutella.foodId)
        assertEquals("3017620422003", nutella.offCode)
        assertEquals("Ferrero Nutella", nutella.description)
        assertClose(161.7, nutella.kcal)
        assertEquals("off", nutella.source)
        assertEquals(e, diary.revert(e))
    }

    @Test
    fun aRecipeInItsPlaceAndAFoodInPlaceOfARecipe() {
        val recipes = core.recipes
        recipes.start("Rice pot")
        recipes.addIngredient(Fixtures.RICE_RAW, 100.0)
        recipes.finishIngredients()
        val pot = assertNotNull(recipes.finishCooking(290.0))
        val e = rice(150.0)
        val changed = edited(e, EntryEdit(recipeId = pot.recipeId))
        assertNull(changed.foodId)
        assertEquals(pot.id, changed.recipeVersionId)
        assertEquals("Rice pot", changed.description)
        assertEquals(150.0, changed.grams)
        assertClose(365.0 * 150.0 / 290.0, changed.kcal)
        assertEquals("user", changed.source)
        // And back to a food.
        val back = edited(changed, EntryEdit(food = ProductRef.food(Fixtures.RICE_COOKED)))
        assertEquals(Fixtures.RICE_COOKED, back.foodId)
        assertNull(back.recipeVersionId)
        assertClose(195.0, back.kcal)
        // A recipe that was never cooked cannot be logged.
        recipes.start("Soup")
        val soup = assertNotNull(recipes.current())
        assertNull(diary.edit(e.id, EntryEdit(recipeId = soup.recipeId)))
    }

    @Test
    fun valuesTypedByHandMarkTheEntryAndResetPutsTheFoodsValuesBack() {
        val e = rice(150.0)
        val typed = edited(e, EntryEdit(values = Nutrients(210.0, 4.0, 0.5, 46.0)))
        assertTrue(typed.edited)
        assertEquals(210.0, typed.kcal)
        assertEquals(4.0, typed.protein)
        assertEquals(0.5, typed.fat)
        assertEquals(46.0, typed.carbs)
        assertEquals(Fixtures.RICE_COOKED, typed.foodId) // still that food
        assertEquals(150.0, typed.grams)
        // They follow the amount.
        val more = edited(typed, EntryEdit(amount = Amount(300.0)))
        assertTrue(more.edited)
        assertClose(420.0, more.kcal)
        assertClose(92.0, more.carbs)
        // A change of the meal alone leaves them.
        val moved = edited(more, EntryEdit(meal = Meal.DINNER))
        assertEquals(more.copy(meal = Meal.DINNER), moved)
        // Reset: the food's values for the amount it has now.
        val reset = edited(moved, EntryEdit(reset = true))
        assertFalse(reset.edited)
        assertEquals(300.0, reset.grams)
        assertClose(390.0, reset.kcal)
        assertClose(2 * e.protein!!, reset.protein)
        assertEquals(Meal.DINNER, reset.meal)
        // The whole of it undone in one step.
        assertEquals(moved, diary.revert(moved))
    }

    @Test
    fun aValueTheLabelDoesNotGiveCanBeLeftEmpty() {
        val e = rice(150.0)
        val typed = edited(e, EntryEdit(values = Nutrients(200.0, null, null, null)))
        assertTrue(typed.edited)
        assertEquals(200.0, typed.kcal)
        assertNull(typed.protein)
        assertNull(typed.fat)
    }

    @Test
    fun anotherFoodTakesTheHandTypedValuesAwayUnlessTheyAreTypedAgain() {
        val e = edited(rice(150.0), EntryEdit(values = Nutrients(210.0, 4.0, 0.5, 46.0)))
        val banana = assertNotNull(core.catalog.find(ProductRef.food(Fixtures.BANANA_SR)))
        val changed = edited(e, EntryEdit(food = ProductRef.food(Fixtures.BANANA_SR)))
        assertFalse(changed.edited)
        assertClose(banana.forGrams(150.0).kcal!!, changed.kcal)
        val both = edited(changed, EntryEdit(food = ProductRef.food(Fixtures.RICE_COOKED), values = Nutrients(111.0, 1.0, 1.0, 1.0)))
        assertTrue(both.edited)
        assertEquals(111.0, both.kcal)
        assertEquals(Fixtures.RICE_COOKED, both.foodId)
    }

    @Test
    fun aQuickAddIsItsValuesAndIsNeverMarked() {
        val quick = diary.logQuickAdd(ParsedInput.QuickAdd(350.0, 20.0, null, null), Meal.LUNCH).entries.single()
        val typed = edited(quick, EntryEdit(values = Nutrients(400.0, 25.0, 10.0, null), meal = Meal.DINNER))
        assertFalse(typed.edited)
        assertEquals(400.0, typed.kcal)
        assertEquals(10.0, typed.fat)
        assertNull(typed.carbs)
        assertNull(typed.grams)
        assertEquals(Meal.DINNER, typed.meal)
        assertTrue(typed.quickAdd)
        // It becomes a food with an amount when one is chosen for it.
        val food = edited(typed, EntryEdit(food = ProductRef.food(Fixtures.RICE_COOKED), amount = Amount(100.0)))
        assertEquals(Fixtures.RICE_COOKED, food.foodId)
        assertClose(130.0, food.kcal)
        assertFalse(food.quickAdd)
        // Without an amount it cannot: there is nothing to take the values for.
        assertNull(diary.edit(quick.id, EntryEdit(food = ProductRef.food(Fixtures.BANANA_SR), amount = Amount(0.0))))
        assertEquals(quick, diary.revert(quick))
    }

    @Test
    fun aWeighedEntryIsConvertedWithTheFactorInUseNow() {
        val e = diary.logWeighed(assertNotNull(diary.weighed(Fixtures.RICE_RAW, 100.0, WeighedAs.RAW)), Meal.LUNCH).entries.single()
        assertClose(280.0, e.weighed?.otherGrams)
        core.myYields.setTyped(Fixtures.RICE_RAW, 3.0)
        // Only the meal: it keeps the factor it was logged with.
        val moved = edited(e, EntryEdit(meal = Meal.DINNER, weighedAs = WeighedAs.RAW, amount = Amount(100.0)))
        assertEquals(e.copy(meal = Meal.DINNER), moved)
        // Another amount: today's factor.
        val more = edited(moved, EntryEdit(amount = Amount(200.0), weighedAs = WeighedAs.RAW))
        assertClose(600.0, more.weighed?.otherGrams)
        assertEquals(YieldFactor.Source.MANUAL, more.weighed?.source)
        assertClose(730.0, more.kcal)
        // The other state: 200 g were the cooked weight. The cooked food, with the dry food's values.
        val cooked = edited(more, EntryEdit(weighedAs = WeighedAs.COOKED))
        assertEquals(Fixtures.RICE_COOKED, cooked.foodId)
        assertEquals(200.0, cooked.grams)
        assertEquals(PrepState.COOKED, cooked.weighed?.state)
        assertClose(66.7, cooked.weighed?.otherGrams)
        assertClose(365.0 * 200.0 / 3.0 / 100.0, cooked.kcal, 0.5)
        assertEquals(moved, diary.revert(moved))
    }

    @Test
    fun handTypedValuesDoNotSurviveAnotherStateOfTheFood() {
        val e = diary.logWeighed(assertNotNull(diary.weighed(Fixtures.RICE_RAW, 100.0, WeighedAs.RAW)), Meal.LUNCH).entries.single()
        val typed = edited(e, EntryEdit(values = Nutrients(300.0, 6.0, 1.0, 70.0), weighedAs = WeighedAs.RAW))
        assertTrue(typed.edited)
        assertEquals(e.weighed, typed.weighed)
        // More of it, still dry: scaled, and the cooked grams follow.
        val more = edited(typed, EntryEdit(amount = Amount(200.0), weighedAs = WeighedAs.RAW))
        assertTrue(more.edited)
        assertClose(600.0, more.kcal)
        assertClose(560.0, more.weighed?.otherGrams)
        // 200 g cooked is another amount of food: the food's values again.
        val cooked = edited(more, EntryEdit(weighedAs = WeighedAs.COOKED))
        assertFalse(cooked.edited)
        assertClose(365.0 * 200.0 / 2.8 / 100.0, cooked.kcal, 0.5)
    }

    @Test
    fun anEntryLoggedAsTheFoodIsCanBeSaidToBeTheOtherWeight() {
        // 200 g of "rice, cooked" logged as it is; in fact the 200 g were dry.
        val e = rice(200.0)
        assertNull(e.weighed)
        // Its own state changes nothing about how it was logged.
        assertEquals(e, edited(e, EntryEdit(weighedAs = WeighedAs.COOKED)))
        assertEquals(e, edited(e, EntryEdit(weighedAs = WeighedAs.COOKED, reset = true)))
        val dry = edited(e, EntryEdit(weighedAs = WeighedAs.RAW))
        assertEquals(Fixtures.RICE_RAW, dry.foodId)
        assertEquals(200.0, dry.grams)
        assertClose(730.0, dry.kcal)
        assertClose(560.0, dry.weighed?.otherGrams)
        assertEquals(e, diary.revert(e))
    }

    @Test
    fun anotherFoodIsWeighedTheWayTheSheetSays() {
        val e = rice(200.0)
        // Buckwheat, 200 g cooked: the cooked food with the dry food's values, as from the amount sheet.
        val logged = diary.logWeighed(assertNotNull(diary.weighed(Fixtures.BUCKWHEAT_DRY, 200.0, WeighedAs.COOKED)), Meal.DINNER).entries.single()
        val changed = edited(e, EntryEdit(food = ProductRef.food(Fixtures.BUCKWHEAT_DRY), weighedAs = WeighedAs.COOKED))
        assertEquals(Fixtures.BUCKWHEAT_COOKED, changed.foodId)
        assertEquals(logged.weighed, changed.weighed)
        assertClose(logged.kcal!!, changed.kcal)
        assertEquals(logged.description, changed.description)
        // Salmon has no factor: by its own values in its own state, and not at all in the other.
        val salmon = edited(changed, EntryEdit(food = ProductRef.food(Fixtures.SALMON_RAW), weighedAs = WeighedAs.RAW))
        assertEquals(Fixtures.SALMON_RAW, salmon.foodId)
        assertNull(salmon.weighed)
        assertClose(284.0, salmon.kcal)
        assertNull(diary.edit(salmon.id, EntryEdit(food = ProductRef.food(Fixtures.SALMON_RAW), weighedAs = WeighedAs.COOKED)))
        assertNull(diary.edit(salmon.id, EntryEdit(weighedAs = WeighedAs.COOKED)))
        assertEquals(salmon, diary.entry(salmon.id))
    }

    @Test
    fun whatCannotBeSavedChangesNothing() {
        val e = rice(150.0)
        assertNull(diary.edit(e.id, EntryEdit(amount = Amount(0.0))))
        assertNull(diary.edit(e.id, EntryEdit(amount = Amount(-5.0))))
        assertNull(diary.edit(e.id, EntryEdit(food = ProductRef.food(987_654_321L))))
        assertNull(diary.edit(e.id, EntryEdit(food = ProductRef.off("3017620422003"))), "a product this phone does not have")
        assertNull(diary.edit(e.id, EntryEdit(recipeId = 4242L)))
        assertNull(diary.edit(987_654L, EntryEdit(meal = Meal.DINNER)))
        assertEquals(e, diary.entry(e.id))
        diary.delete(e.id)
        assertNull(diary.edit(e.id, EntryEdit(meal = Meal.DINNER)), "a deleted entry is not edited")
    }

    @Test
    fun thePreviewIsExactlyWhatIsSaved() {
        val e = rice(150.0)
        val edit = EntryEdit(food = ProductRef.food(Fixtures.GRANOLA), amount = Amount(76.5, 1.5), meal = Meal.SNACK,
            values = Nutrients(300.0, 5.0, 9.0, 40.0))
        val plan = assertNotNull(diary.planEdit(e, edit))
        assertEquals(345.0, assertNotNull(diary.planEdit(e, edit.copy(values = null))).nutrients.kcal)
        val saved = edited(e, edit)
        assertEquals(plan.nutrients, saved.nutrients)
        assertEquals(plan.description, saved.description)
        assertEquals(plan.grams, saved.grams)
        assertEquals(plan.servings, saved.servings)
        assertEquals(plan.meal, saved.meal)
        assertTrue(saved.edited)
        // An edit that changes nothing is not a change.
        assertEquals(saved, edited(saved, EntryEdit()))
    }

    @Test
    fun anEntryOfSomeoneElseBecomesTheUsersWhenTheUserChangesIt() {
        val coach = "coach-device-id"
        val logged = diary.logEntries(listOf(DiaryService.productEntry(
            assertNotNull(core.catalog.find(ProductRef.food(Fixtures.RICE_COOKED))), 150.0, null, Meal.LUNCH, null,
        ).copy(author = coach, uid = "11111111-2222-4333-8444-555555555555")), today)
        val e = logged.entries.single()
        assertEquals(coach, e.author)
        assertEquals("11111111-2222-4333-8444-555555555555", e.uid)
        // Another meal: still theirs.
        assertEquals(coach, edited(e, EntryEdit(meal = Meal.DINNER)).author)
        // Another amount: the user's, with the same name.
        val mine = edited(assertNotNull(diary.entry(e.id)), EntryEdit(amount = Amount(100.0)))
        assertNull(mine.author)
        assertEquals(e.uid, mine.uid)
        // Undo gives it back as it was.
        assertEquals(coach, diary.revert(e)?.author)
        // And the other way round: a change made for someone else carries their name.
        val theirs = assertNotNull(diary.edit(e.id, EntryEdit(amount = Amount(120.0)), author = coach)).let { assertNotNull(diary.entry(e.id)) }
        assertEquals(coach, theirs.author)
        // The name is found also after the entry was deleted: "gone" is not "never there".
        diary.delete(e.id)
        assertEquals(true, diary.byUid(e.uid)?.second)
    }

    @Test
    fun clearingAMealDeletesItsEntriesOnlyAndUndoBringsThemBack() {
        val lunch = listOf(rice(150.0), rice(100.0))
        val dinner = rice(200.0, Meal.DINNER)
        val yesterdayLunch = diary.logFood(Fixtures.RICE_COOKED, 50.0, Meal.LUNCH, LocalDate(2026, 12, 1)).entries.single()
        assertEquals(lunch, diary.clearMeal(today, Meal.LUNCH))
        assertEquals(listOf(dinner), diary.day(today))
        assertEquals(listOf(yesterdayLunch), diary.day(LocalDate(2026, 12, 1)))
        assertEquals(emptyList(), diary.clearMeal(today, Meal.LUNCH))
        diary.revert(lunch)
        assertEquals(lunch + dinner, diary.day(today))
    }

    @Test
    fun aCopyIsANewEntryOfTheUsersAndKeepsTheHandTypedValues() {
        val typed = edited(rice(150.0), EntryEdit(values = Nutrients(210.0, 4.0, 0.5, 46.0)))
        val copy = assertNotNull(diary.copyEntries(listOf(typed.id), LocalDate(2026, 12, 3))).entries.single()
        assertNotEquals(typed.uid, copy.uid)
        assertTrue(uuid.matches(copy.uid))
        assertTrue(copy.edited)
        assertEquals(210.0, copy.kcal)
        val again = assertNotNull(diary.repeat(typed.id, Meal.DINNER)).entries.single()
        assertNotEquals(typed.uid, again.uid)
        // "Again" is with the values the user typed, not the food's.
        assertTrue(again.edited)
        assertEquals(210.0, again.kcal)
        assertEquals(Meal.DINNER, again.meal)
        // Without typed values it is logged from the food, as before.
        assertClose(195.0, assertNotNull(diary.repeat(rice(150.0).id, Meal.DINNER)).entries.single().kcal)
    }
}
