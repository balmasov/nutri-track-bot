package com.nutritrack.shared.recipe

import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.assertClose
import com.nutritrack.shared.support.testCore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days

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
}
