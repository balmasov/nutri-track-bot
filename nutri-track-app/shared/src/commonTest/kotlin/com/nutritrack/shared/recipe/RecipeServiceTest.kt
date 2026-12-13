package com.nutritrack.shared.recipe

import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.assertClose
import com.nutritrack.shared.support.testCore
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class RecipeServiceTest {
    private val clock = MutableClock()
    private val core = testCore(clock).also(Fixtures::seed)
    private val recipes = core.recipes

    /** 200 g dry buckwheat + 400 g raw chicken + 15 g oil + 500 g water, 1600 g cooked in a 1250 g pot. */
    private fun cookPot(): RecipeVersion {
        recipes.start("Buckwheat with chicken")
        recipes.addIngredient(Fixtures.BUCKWHEAT_DRY, 200.0)
        recipes.addIngredient(Fixtures.CHICKEN_RAW, 400.0)
        recipes.addIngredient(Fixtures.OIL, 15.0)
        recipes.addIngredient(Fixtures.WATER, 500.0)
        assertEquals(RecipeService.Next.COOKWARE, recipes.finishIngredients())
        recipes.chooseCookware(recipes.addCookware("Big pot", 1250.0))
        return assertNotNull(recipes.finishCooking(2850.0))
    }

    @Test
    fun aCookedPotHasTotalsAndValuesPer100gCooked() {
        val v = cookPot()
        assertTrue(v.ready && v.loggable)
        assertEquals(1600.0, v.cookedWeightGrams)
        assertEquals(615.0, v.rawTotalGrams) // water is not raw weight
        assertEquals(2850.0, v.grossWeightGrams)
        assertEquals(1250.0, v.tareGrams)
        val kcal = 2 * 346.0 + 4 * 120.0 + 0.15 * 884.0
        assertClose(kcal, v.totals?.kcal)
        assertClose(kcal / 16, v.per100Cooked?.kcal)
        assertNull(recipes.current())
        assertEquals(listOf("Buckwheat with chicken"), recipes.recipes().map { it.recipe.name })
    }

    @Test
    fun portionsByCookedGramsRawEquivalentOrFraction() {
        val v = cookPot()
        val kcal = assertNotNull(v.totals?.kcal)
        val cooked = recipes.log(RecipeService.cooked(v, 400.0), Meal.LUNCH).entries.single()
        assertClose(kcal / 4, cooked.kcal)
        assertEquals(v.id, cooked.recipeVersionId)
        assertEquals("user", cooked.source)
        val raw = RecipeService.raw(v, 61.5) // a tenth of the raw weight
        assertClose(160.0, raw.cookedGrams)
        assertClose(kcal / 10, recipes.log(raw, Meal.DINNER).entries.single().kcal)
        assertClose(800.0, RecipeService.fraction(v, 0.5).cookedGrams)
    }

    @Test
    fun aReadyVersionCannotBeChanged() {
        val v = cookPot()
        val ingredient = core.recipeRepository.ingredients(v.id).first()
        assertFailsWith<Exception> { core.recipeRepository.updateIngredient(v.id, ingredient.id, ingredient.foodId, 1.0) }
        assertFailsWith<Exception> { core.recipeRepository.setStatus(v.id, VersionStatus.DRAFT) }
        assertFailsWith<Exception> { core.recipeRepository.addIngredient(v.id, Fixtures.OIL, 5.0) }
        assertEquals(4, core.recipeRepository.ingredients(v.id).size)
    }

    @Test
    fun cookingAgainMakesANewVersionAndRepeatsLogTheLatestPot() {
        val v1 = cookPot()
        val entry = recipes.log(RecipeService.cooked(v1, 300.0), Meal.LUNCH).entries.single()
        val draft = assertNotNull(recipes.cookAgain(v1.recipeId))
        assertEquals(2, draft.versionNo)
        assertEquals(VersionStatus.COOKING, draft.status)
        assertEquals(4, recipes.ingredients(draft.id).size)
        val v2 = assertNotNull(recipes.finishCooking(2650.0)) // same pot remembered: 1400 g cooked
        assertEquals(1400.0, v2.cookedWeightGrams)
        // the old entry keeps its snapshot; a repeat logs this week's pot
        assertEquals(entry.kcal, core.diary.entry(entry.id)?.kcal)
        val again = assertNotNull(core.diary.repeat(entry.id, Meal.DINNER)).entries.single()
        assertEquals(v2.id, again.recipeVersionId)
        assertClose(assertNotNull(v2.totals?.kcal) * 300 / 1400, again.kcal)
        assertEquals(listOf(2, 1), recipes.versions(v1.recipeId).map { it.versionNo })
    }

    @Test
    fun editingSwitchesRawAndCookedIngredients() {
        val v1 = cookPot()
        assertNotNull(recipes.edit(v1.recipeId))
        val buckwheat = recipes.ingredients(assertNotNull(recipes.current()).id).first { it.foodId == Fixtures.BUCKWHEAT_DRY }
        assertTrue(recipes.canSwitchState(buckwheat.foodId))
        val switched = assertNotNull(recipes.switchState(buckwheat.id))
        assertEquals(Fixtures.BUCKWHEAT_COOKED, switched.foodId)
        assertEquals(PrepState.COOKED, switched.state)
        assertEquals(250.0, recipes.adjustIngredient(buckwheat.id, 50.0)?.grams)
        assertEquals(1.0, recipes.setIngredientGrams(buckwheat.id, -5.0)?.grams)
        recipes.cancel()
        assertNull(recipes.current())
        assertEquals(listOf(1), recipes.versions(v1.recipeId).map { it.versionNo })
    }

    @Test
    fun aSingleIngredientRecipeMeasuresTheYieldOfItsFood() {
        recipes.start("Buckwheat")
        recipes.addIngredient(Fixtures.BUCKWHEAT_DRY, 100.0)
        recipes.addIngredient(Fixtures.WATER, 300.0)
        recipes.finishIngredients()
        recipes.finishCooking(270.0)
        val target = assertNotNull(core.yields.target(Fixtures.BUCKWHEAT_COOKED))
        val factor = assertNotNull(core.yields.factor(target))
        assertEquals(com.nutritrack.shared.food.rawcooked.YieldFactor.Source.MEASURED, factor.source)
        assertClose(2.7, factor.factor)
    }

    @Test
    fun aWeightOnlyRecipeHasNoCalories() {
        recipes.start("Grandma's soup")
        assertEquals(RecipeService.Next.RAW_WEIGHT, recipes.finishIngredients())
        recipes.setRawWeight(1000.0)
        val v = assertNotNull(recipes.finishCooking(2300.0, ignoreCookware = true))
        assertTrue(v.weightOnly && v.ready)
        assertNull(v.totals)
        assertTrue(!v.loggable)
        assertClose(230.0, RecipeService.raw(v, 100.0).cookedGrams)
        assertFailsWith<IllegalArgumentException> { core.diary.logRecipe(v, 100.0, Meal.LUNCH) }
    }

    @Test
    fun startingAnotherRecipeAsksBeforeDroppingTheUnfinishedOne() {
        recipes.start("First")
        recipes.addIngredient(Fixtures.RICE_RAW, 100.0)
        val e = assertFailsWith<UnfinishedRecipeException> { recipes.start("Second") }
        assertEquals("First", e.unfinished.recipeName)
        assertEquals("First", recipes.current()?.recipeName) // nothing was dropped
        assertEquals(1, recipes.ingredients(assertNotNull(recipes.current()).id).size)
        recipes.start("Second", discardUnfinished = true)
        assertEquals("Second", recipes.current()?.recipeName)
        clock.advance(1.days)
        assertTrue(recipes.recipes().isEmpty()) // nothing is ready
        assertFailsWith<IllegalArgumentException> { recipes.start(" ") }
    }

    @Test
    fun theWeightMustBeMoreThanThePot() {
        recipes.start("Rice")
        recipes.addIngredient(Fixtures.RICE_RAW, 100.0)
        recipes.finishIngredients()
        recipes.chooseCookware(recipes.addCookware("Pan", 900.0))
        assertFailsWith<IllegalArgumentException> { recipes.finishCooking(850.0) }
        assertNotNull(recipes.current())
        recipes.deleteCookware(assertNotNull(recipes.cookware().single()).id)
        assertEquals(emptyList(), recipes.cookware())
    }

    @Test
    fun editAndCookAgainAlsoAskBeforeDroppingTheUnfinishedOne() {
        val v = cookPot()
        recipes.start("Draft")
        assertFailsWith<UnfinishedRecipeException> { recipes.cookAgain(v.recipeId) }
        assertFailsWith<UnfinishedRecipeException> { recipes.edit(v.recipeId) }
        assertEquals("Draft", recipes.current()?.recipeName)
        val again = assertNotNull(recipes.cookAgain(v.recipeId, discardUnfinished = true))
        assertEquals(VersionStatus.COOKING, again.status)
        recipes.cancel()
        assertNull(recipes.current())
        recipes.start("Next") // nothing unfinished: no question
    }

    @Test
    fun aSingleIngredientRecipeReportsTheFactorItSaved() {
        recipes.start("Rice")
        recipes.addIngredient(Fixtures.RICE_RAW, 100.0)
        recipes.finishIngredients()
        val v = assertNotNull(recipes.finishCooking(280.0))
        val saved = assertNotNull(recipes.savedYield(v.id))
        assertEquals(Fixtures.RICE_RAW, saved.foodId)
        assertClose(2.8, saved.factor)
        assertNull(recipes.savedYield(cookPot().id)) // several ingredients: no factor
    }

    @Test
    fun cookwareCanBeRenamedAndDeletedEvenWhenAReadyVersionUsedIt() {
        val v = cookPot()
        val pot = assertNotNull(v.cookwareId)
        assertEquals(Cookware(pot, "Pot 24 cm", 1300.0), recipes.updateCookware(pot, " Pot 24 cm ", 1300.0))
        recipes.deleteCookware(pot)
        assertTrue(recipes.cookware().isEmpty())
        assertNull(recipes.cookware(pot))
        val kept = assertNotNull(recipes.version(v.id)) // the ready version is unchanged
        assertEquals(pot, kept.cookwareId)
        assertEquals(1250.0, kept.tareGrams)
        assertNull(recipes.updateCookware(pot, "Gone", 1.0))
        assertFailsWith<IllegalArgumentException> { recipes.updateCookware(pot, " ", 1.0) }
        // Cook again does not reuse a deleted pot.
        assertNull(recipes.cookAgain(v.recipeId).let { recipes.currentCookware() })
    }

    // --- app stage 2 (S2-03): what the recipe screens rely on -------------------------------------------------

    @Test
    fun cookAgainCopiesTheIngredientsAndThePotAndAmountsCanStillBeChanged() {
        val v1 = cookPot()
        val again = assertNotNull(recipes.cookAgain(v1.recipeId))
        assertEquals(VersionStatus.COOKING, again.status)
        assertEquals(v1.cookwareId, recipes.currentCookware()) // the pot of last time is chosen already
        val copied = recipes.ingredients(again.id)
        assertEquals(recipes.ingredients(v1.id).map { it.foodId to it.grams }, copied.map { it.foodId to it.grams })

        // "Amounts can be adjusted before the weight is entered": the version is cooking, not ready.
        val chicken = copied.first { it.foodId == Fixtures.CHICKEN_RAW }
        assertEquals(500.0, recipes.setIngredientGrams(chicken.id, 500.0)?.grams)
        recipes.removeIngredient(copied.first { it.foodId == Fixtures.OIL }.id)
        val v2 = assertNotNull(recipes.finishCooking(2950.0))
        assertEquals(1700.0, v2.cookedWeightGrams)
        assertEquals(700.0, v2.rawTotalGrams)
        assertClose(2 * 346.0 + 5 * 120.0, v2.totals?.kcal)
        // The first cooking is as it was.
        assertEquals(v1, recipes.version(v1.id))
        assertEquals(400.0, recipes.ingredients(v1.id).first { it.foodId == Fixtures.CHICKEN_RAW }.grams)
    }

    @Test
    fun aPartOfThePotIsThatShareOfItsCalories() {
        val v = cookPot() // 1600 g cooked
        val kcal = assertNotNull(v.totals?.kcal)
        assertClose(800.0, RecipeService.fraction(v, 1.0 / 2).cookedGrams)
        assertClose(1600.0 / 3, RecipeService.fraction(v, 1.0 / 3).cookedGrams)
        assertClose(400.0, RecipeService.fraction(v, 1.0 / 4).cookedGrams)
        assertClose(640.0, RecipeService.fraction(v, 2.0 / 5).cookedGrams) // a fraction of the user's own
        val third = recipes.log(RecipeService.fraction(v, 1.0 / 3), Meal.DINNER).entries.single()
        assertClose(kcal / 3, third.kcal)
        assertClose(1600.0 / 3, third.grams)
        assertFailsWith<IllegalArgumentException> { RecipeService.fraction(v, 0.0) }
    }

    @Test
    fun aPortionGivenAsRawGramsIsTheSameShareOfThePot() {
        val v = cookPot() // 615 g raw (water is not counted) became 1600 g cooked
        val kcal = assertNotNull(v.totals?.kcal)
        val portion = RecipeService.raw(v, 123.0) // a fifth of what went in
        assertClose(320.0, portion.cookedGrams)
        assertEquals(123.0, portion.rawGrams)
        val entry = recipes.log(portion, Meal.LUNCH).entries.single()
        assertClose(kcal / 5, entry.kcal)
        assertClose(320.0, entry.grams) // the diary keeps cooked grams
    }

    @Test
    fun aPortionIsLoggedToTheDayThatIsAskedFor() {
        val v = cookPot()
        val yesterday = LocalDate(2026, 12, 1)
        val logged = recipes.log(RecipeService.cooked(v, 250.0), Meal.DINNER, yesterday)
        assertEquals(yesterday, logged.date)
        assertEquals(listOf(v.id), core.diary.day(yesterday).map { it.recipeVersionId })
        assertTrue(core.diary.day(core.diary.today()).isEmpty())
        // Without a date it is today, as before.
        assertEquals(core.diary.today(), recipes.log(RecipeService.cooked(v, 100.0), Meal.SNACK).date)
    }

    @Test
    fun editingMakesVersionTwoAndTheDiaryEntryOfVersionOneStaysAsItWas() {
        val v1 = cookPot()
        val entry = recipes.log(RecipeService.cooked(v1, 250.0), Meal.LUNCH).entries.single()
        val draft = assertNotNull(recipes.edit(v1.recipeId))
        assertEquals(VersionStatus.DRAFT, draft.status)
        recipes.addIngredient(Fixtures.SALMON_RAW, 300.0)
        assertEquals(RecipeService.Next.COOKWARE, recipes.finishIngredients())
        val v2 = assertNotNull(recipes.finishCooking(3050.0)) // the pot of version 1 is still chosen
        assertEquals(2, v2.versionNo)
        assertEquals(1800.0, v2.cookedWeightGrams)
        assertEquals(v1, recipes.version(v1.id))
        val kept = assertNotNull(core.diary.entry(entry.id))
        assertEquals(v1.id, kept.recipeVersionId)
        assertEquals(entry.kcal, kept.kcal)
        assertEquals(v2.id, recipes.latest(v1.recipeId)?.id)
    }

    @Test
    fun aWeightOnlyRecipeGivesAYieldAndCanBeCookedAgain() {
        recipes.start("Grandma's soup")
        assertEquals(RecipeService.Next.RAW_WEIGHT, recipes.finishIngredients())
        assertEquals(VersionStatus.COOKING, recipes.setRawWeight(1000.0)?.status)
        recipes.chooseCookware(recipes.addCookware("Soup pot", 1500.0))
        val v = assertNotNull(recipes.finishCooking(3800.0))
        assertTrue(v.weightOnly && !v.loggable)
        assertEquals(2300.0, v.cookedWeightGrams)
        assertClose(2.3, RecipeMath.yield(assertNotNull(v.cookedWeightGrams), assertNotNull(v.rawTotalGrams)))
        assertNull(v.per100Cooked)
        assertNull(recipes.savedYield(v.id)) // no food to remember a factor for
        // Cook again asks for the raw weight first (it is a draft), with the same pot.
        val again = assertNotNull(recipes.cookAgain(v.recipeId))
        assertEquals(VersionStatus.DRAFT, again.status)
        assertEquals(v.cookwareId, recipes.currentCookware())
        assertEquals(RecipeService.Next.RAW_WEIGHT, recipes.finishIngredients())
    }

    @Test
    fun aReadingThatIsNotAboveTheTareIsRefusedAndNothingIsSaved() {
        recipes.start("Rice")
        recipes.addIngredient(Fixtures.RICE_RAW, 100.0)
        recipes.finishIngredients()
        recipes.chooseCookware(recipes.addCookware("Pan", 900.0))
        assertFailsWith<IllegalArgumentException> { recipes.finishCooking(900.0) } // the empty pan
        assertFailsWith<IllegalArgumentException> { recipes.finishCooking(0.0) }
        assertEquals(VersionStatus.COOKING, recipes.current()?.status)
        assertTrue(recipes.recipes().isEmpty())
        // "No pot": the same number is the food's weight.
        recipes.chooseCookware(null)
        assertEquals(900.0, recipes.finishCooking(900.0)?.cookedWeightGrams)
    }

    @Test
    fun aVersionRemembersWhenItWentToCookingAndWhenItWasReady() {
        val begun = clock.now()
        recipes.start("Borscht")
        recipes.addIngredient(Fixtures.CHICKEN_RAW, 500.0)
        val draft = assertNotNull(recipes.current())
        assertEquals(begun, draft.createdAt)
        assertNull(draft.cookingAt)
        assertNull(draft.cookingSince) // a draft is not cooking yet

        clock.advance(20.minutes) // the ingredients took a while
        recipes.finishIngredients()
        val cooking = assertNotNull(recipes.current())
        assertEquals(begun + 20.minutes, cooking.cookingSince)
        assertEquals(begun, cooking.createdAt)

        clock.advance(2.hours)
        val ready = assertNotNull(recipes.finishCooking(1400.0))
        assertEquals(begun + 20.minutes + 2.hours, ready.readyAt)
        assertEquals(begun + 20.minutes, ready.cookingAt)
        assertNull(ready.cookingSince)

        // Cook again is cooking at once.
        clock.advance(7.days)
        val again = assertNotNull(recipes.cookAgain(ready.recipeId))
        assertEquals(clock.now(), again.cookingSince)
        // A weight-only version is cooking from its raw weight on.
        recipes.cancel()
        recipes.start("Soup")
        clock.advance(5.minutes)
        assertEquals(clock.now(), recipes.setRawWeight(800.0)?.cookingSince)
    }
}
