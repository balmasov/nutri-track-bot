package com.nutritrack.app.ui.recipes

import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.recipe.RecipeIngredient
import com.nutritrack.shared.recipe.RecipeService
import com.nutritrack.shared.recipe.VersionStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Step 1 of the recipe builder: the running total, the raw ⇄ cooked switch, what the buttons do, the next step. */
class RecipeBuilderStateTest {
    private fun state(
        vararg ingredients: RecipeIngredient,
        status: VersionStatus = VersionStatus.DRAFT,
        counterparts: Map<Long, PrepState> = emptyMap(),
    ) = RecipeBuilderState.of(RecipeFixtures.unfinished(status), ingredients.toList(), counterparts, DisplayUnit.G)

    // --- running totals ----------------------------------------------------------------------------------------

    @Test
    fun theRunningTotalIsTheRawWeightAndTheEnergyOfTheIngredients() {
        val state = state(RecipeFixtures.buckwheat, RecipeFixtures.chicken)
        assertEquals(900.0, state.rawTotalGrams)
        assertEquals(1758.0, assertNotNull(state.kcal.value), 1e-9)
        assertFalse(state.kcal.atLeast)
        assertEquals(1038.0, assertNotNull(state.lines[0].kcal), 1e-9)
        assertEquals(720.0, assertNotNull(state.lines[1].kcal), 1e-9)
    }

    @Test
    fun waterDoesNotCountTowardTheRawWeight() {
        val state = state(RecipeFixtures.buckwheat, RecipeFixtures.water)
        assertEquals(300.0, state.rawTotalGrams)
        assertTrue(state.hasUncounted)
        assertTrue(state.lines[0].inRawWeight)
        assertFalse(state.lines[1].inRawWeight)
        // Its energy is known to be zero, so the total is exact.
        assertEquals(1038.0, assertNotNull(state.kcal.value), 1e-9)
        assertFalse(state.kcal.atLeast)
        assertFalse(state(RecipeFixtures.buckwheat).hasUncounted)
    }

    @Test
    fun anIngredientWithoutACalorieValueMakesTheTotalAtLeast() {
        val state = state(RecipeFixtures.chicken, RecipeFixtures.spice)
        assertEquals(720.0, assertNotNull(state.kcal.value), 1e-9)
        assertTrue(state.kcal.atLeast)
        // Unknown is not zero: the line has no value, and the food still weighs something raw.
        assertNull(state.lines[1].kcal)
        assertTrue(state.lines[1].inRawWeight)
        assertEquals(610.0, state.rawTotalGrams)
    }

    @Test
    fun nothingKnownIsUnknownNotZero() {
        val onlyUnknown = state(RecipeFixtures.spice)
        assertNull(onlyUnknown.kcal.value)
        assertFalse(onlyUnknown.kcal.atLeast)
        val empty = state()
        assertNull(empty.kcal.value)
        assertNull(empty.rawTotalGrams)
    }

    // --- raw ⇄ cooked ------------------------------------------------------------------------------------------

    @Test
    fun theRawCookedSwitchIsShownOnlyForAFoodWithAPair() {
        val state = state(RecipeFixtures.buckwheat, RecipeFixtures.chicken, counterparts = mapOf(101L to PrepState.COOKED))
        assertTrue(state.lines[0].canSwitch)
        assertEquals(PrepState.COOKED, state.lines[0].switchTo)
        assertFalse(state.lines[1].canSwitch)
        assertNull(state.lines[1].switchTo)
    }

    // --- buttons and errors ------------------------------------------------------------------------------------

    @Test
    fun anEmptyDraftCannotStartCookingButCanBeWeightOnly() {
        val empty = state()
        assertFalse(empty.canStartCooking)
        assertTrue(empty.offersWeightOnly)
        val filled = state(RecipeFixtures.buckwheat)
        assertTrue(filled.canStartCooking)
        assertFalse(filled.offersWeightOnly)
        assertFalse(filled.cooking)
    }

    @Test
    fun whileItCooksTheAmountsCanChangeButThePotIsNotEmptied() {
        val one = state(RecipeFixtures.buckwheat, status = VersionStatus.COOKING)
        assertTrue(one.cooking)
        assertFalse(one.canStartCooking)
        assertFalse(one.offersWeightOnly)
        assertFalse(one.canRemove(one.lines[0]))
        val two = state(RecipeFixtures.buckwheat, RecipeFixtures.chicken, status = VersionStatus.COOKING)
        assertTrue(two.canRemove(two.lines[0]))
        // A draft can lose its last ingredient: it is not waiting for a weight yet.
        val draft = state(RecipeFixtures.buckwheat)
        assertTrue(draft.canRemove(draft.lines[0]))
    }

    // --- step transitions --------------------------------------------------------------------------------------

    @Test
    fun startCookingLeadsToThePotAndWithoutIngredientsToTheRawWeight() {
        assertEquals(BuilderStep.POT, BuilderStep.afterIngredients(RecipeService.Next.COOKWARE))
        assertEquals(BuilderStep.RAW_WEIGHT, BuilderStep.afterIngredients(RecipeService.Next.RAW_WEIGHT))
        // The version was saved or discarded meanwhile: there is nowhere to go.
        assertNull(BuilderStep.afterIngredients(null))
    }

    @Test
    fun anUnfinishedVersionIsTakenUpWhereItWaits() {
        assertEquals(BuilderStep.INGREDIENTS, BuilderStep.resume(VersionStatus.DRAFT))
        assertEquals(BuilderStep.COOKED_WEIGHT, BuilderStep.resume(VersionStatus.COOKING))
    }

    @Test
    fun cookAgainOpensNoScreenUnlessTheRecipeIsWeightOnly() {
        assertNull(BuilderStep.afterCookAgain(RecipeFixtures.unfinished(VersionStatus.COOKING)))
        // A weight-only recipe has nothing to copy: the domain makes a draft that needs this pot's raw weight.
        assertEquals(BuilderStep.RAW_WEIGHT, BuilderStep.afterCookAgain(RecipeFixtures.unfinished(VersionStatus.DRAFT)))
    }
}
