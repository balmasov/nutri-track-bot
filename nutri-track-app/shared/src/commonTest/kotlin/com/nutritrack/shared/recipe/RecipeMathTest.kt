package com.nutritrack.shared.recipe

import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.support.assertClose
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame

class RecipeMathTest {
    private val buckwheat = Nutrients(346.0, 11.7, 2.7, 75.0)
    private val chicken = Nutrients(120.0, 22.5, 2.6, 0.0)
    private val oil = Nutrients(884.0, 0.0, 100.0, 0.0)
    private val water = Nutrients(0.0, 0.0, 0.0, 0.0)
    private val pot = listOf(
        RecipeMath.Ingredient(1, 200.0, buckwheat, PrepState.DRY),
        RecipeMath.Ingredient(2, 400.0, chicken, PrepState.RAW),
        RecipeMath.Ingredient(3, 15.0, oil, PrepState.UNKNOWN),
        RecipeMath.Ingredient(4, 500.0, water, PrepState.UNKNOWN),
    )

    @Test
    fun totalsAreTheSumOfIngredientsByRawGrams() {
        val totals = RecipeMath.totals(pot)
        assertClose(2 * 346 + 4 * 120 + 0.15 * 884, totals.kcal)
        assertClose(2 * 11.7 + 4 * 22.5, totals.protein)
        assertClose(2 * 2.7 + 4 * 2.6 + 15, totals.fat)
        assertClose(150.0, totals.carbs)
    }

    @Test
    fun theEnergySoFarLeavesUnknownValuesOutAndSaysSo() {
        assertEquals(RecipeMath.Partial(2 * 346 + 4 * 120 + 0.15 * 884, atLeast = false), RecipeMath.kcalSoFar(pot))
        val unknown = RecipeMath.Ingredient(5, 300.0, Nutrients(null, 1.0, 1.0, 1.0), PrepState.RAW)
        // One food without calories: the others are counted, and the sum is "at least".
        assertEquals(RecipeMath.Partial(2 * 346.0, atLeast = true),
            RecipeMath.kcalSoFar(listOf(pot[0], unknown)))
        // Nothing known is unknown, never 0; and so is an empty pot.
        assertEquals(RecipeMath.Partial(null, atLeast = false), RecipeMath.kcalSoFar(listOf(unknown)))
        assertEquals(RecipeMath.Partial(null, atLeast = false), RecipeMath.kcalSoFar(emptyList()))
        // Water is a known 0, not a missing value.
        assertEquals(RecipeMath.Partial(0.0, atLeast = false), RecipeMath.kcalSoFar(listOf(pot[3])))
        // The stored totals of the same pot stay unknown.
        assertNull(RecipeMath.totals(listOf(pot[0], unknown)).kcal)
    }

    @Test
    fun aReadingNotAboveTheTareHasNoCookedWeight() {
        assertEquals(2340.0, RecipeMath.cookedWeightOrNull(3580.0, 1240.0))
        assertEquals(3580.0, RecipeMath.cookedWeightOrNull(3580.0, null)) // no pot: the reading is the food
        assertNull(RecipeMath.cookedWeightOrNull(1240.0, 1240.0)) // the empty pot
        assertNull(RecipeMath.cookedWeightOrNull(1100.0, 1240.0))
        assertNull(RecipeMath.cookedWeightOrNull(0.0, null))
        assertFailsWith<IllegalArgumentException> { RecipeMath.cookedWeight(1240.0, 1240.0) }
        assertEquals(2340.0, RecipeMath.cookedWeight(3580.0, 1240.0))
    }

    @Test
    fun aMissingValueOfOneIngredientMakesTheTotalUnknownNotZero() {
        val noCarbs = Nutrients(100.0, 1.0, 1.0, null)
        val totals = RecipeMath.totals(listOf(RecipeMath.Ingredient(1, 100.0, buckwheat, PrepState.DRY),
            RecipeMath.Ingredient(2, 100.0, noCarbs, PrepState.RAW)))
        assertNull(totals.carbs)
        assertClose(446.0, totals.kcal)
    }

    @Test
    fun rawTotalLeavesOutZeroCalorieIngredients() {
        assertEquals(615.0, RecipeMath.rawTotal(pot))
        assertNull(RecipeMath.rawTotal(listOf(RecipeMath.Ingredient(4, 500.0, water, PrepState.UNKNOWN))))
    }

    @Test
    fun cookedWeightSubtractsTheTare() {
        assertEquals(1600.0, RecipeMath.cookedWeight(2850.0, 1250.0))
        assertEquals(1600.0, RecipeMath.cookedWeight(1600.0, null))
        assertFailsWith<IllegalArgumentException> { RecipeMath.cookedWeight(1200.0, 1250.0) }
        assertFailsWith<IllegalArgumentException> { RecipeMath.cookedWeight(1250.0, 1250.0) }
    }

    @Test
    fun per100CookedIsTotalsOverCookedWeight() {
        val per100 = RecipeMath.per100Cooked(Nutrients(1600.0, 80.0, 40.0, 200.0), 1600.0)
        assertClose(100.0, per100.kcal)
        assertClose(5.0, per100.protein)
        assertClose(2.5, per100.fat)
        assertClose(12.5, per100.carbs)
    }

    @Test
    fun rawEquivalentIsTheOriginalBotFormula() {
        // README: 150 g raw rice became 370 g; 45 g raw = 111 g cooked
        assertClose(111.0, RecipeMath.cookedGramsForRaw(45.0, 150.0, 370.0))
        assertClose(75.25, RecipeMath.cookedGramsForRaw(35.0, 200.0, 430.0))
    }

    @Test
    fun rawEquivalentPortionHasTheSameShareOfTotals() {
        val totals = RecipeMath.totals(pot)
        val raw = RecipeMath.rawTotal(pot) ?: error("raw total")
        val cooked = 1600.0
        val portion = RecipeMath.portion(totals, RecipeMath.cookedGramsForRaw(70.0, raw, cooked), cooked)
        assertClose((totals.kcal ?: error("kcal")) * 70 / raw, portion.kcal)
    }

    @Test
    fun cookedPortionAndFractionsOfThePot() {
        val totals = Nutrients(1600.0, 80.0, 40.0, 200.0)
        assertClose(250.0, RecipeMath.portion(totals, 250.0, 1600.0).kcal)
        assertEquals(400.0, RecipeMath.fractionGrams(0.25, 1600.0))
        assertClose(400.0, RecipeMath.portion(totals, RecipeMath.fractionGrams(0.25, 1600.0), 1600.0).kcal)
        assertClose(80.0 / 3, RecipeMath.portion(totals, RecipeMath.fractionGrams(1.0 / 3, 1600.0), 1600.0).protein)
        assertEquals(totals.scale(1.0), RecipeMath.portion(totals, RecipeMath.fractionGrams(1.0, 1600.0), 1600.0))
    }

    @Test
    fun portionsKeepFullPrecision() {
        assertEquals(1000.0 / 3, RecipeMath.portion(Nutrients(1000.0, null, null, null), 1.0, 3.0).kcal)
    }

    @Test
    fun singleFoodIgnoresWaterAndCookedFoods() {
        val b = RecipeMath.Ingredient(1, 100.0, buckwheat, PrepState.DRY)
        val w = RecipeMath.Ingredient(4, 300.0, water, PrepState.UNKNOWN)
        assertSame(b, RecipeMath.singleFood(listOf(b, w)))
        assertNull(RecipeMath.singleFood(pot))
        assertNull(RecipeMath.singleFood(listOf(RecipeMath.Ingredient(5, 100.0, buckwheat, PrepState.COOKED))))
        assertClose(2.8, RecipeMath.yield(280.0, 100.0))
    }
}
