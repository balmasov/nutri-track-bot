package com.nutritrack.shared.diary

import com.nutritrack.shared.barcode.UserProductService
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.label.LabelInput
import com.nutritrack.shared.label.ServingInput
import com.nutritrack.shared.diary.model.Units
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.food.product.ProductRef
import com.nutritrack.shared.food.product.ServingWeights
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.TestFoods
import com.nutritrack.shared.support.assertClose
import com.nutritrack.shared.support.testCore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * S3-01 part 2 (issue #32): a product measured by volume. FDC Branded maple syrup: values per 100 ml, a 60 ml label
 * serving ("4 Tbsp", 210 kcal). Its amounts are millilitres, never grams, and nothing guesses its weight.
 */
class DiaryVolumeTest {
    private val clock = MutableClock()
    private val core = testCore(clock).also(Fixtures::seed).also {
        it.referenceData.transaction {
            food(TestFoods.food(MAPLE, "100% Pure Vermont Maple Syrup", FoodSource.FDC_BRANDED, PrepState.AS_SOLD,
                Nutrients(350.0, 0.0, 0.0, 88.33), brand = "Butternut Mountain Farm", basisUnit = "ml"))
            brandedServing(MAPLE, 60.0, "ml", "4 Tbsp", Nutrients(210.0, 0.0, 0.0, 53.0), packageSize = 946.0)
        }
    }
    private val diary = core.diary
    private val maple get() = assertNotNull(core.catalog.find(ProductRef.food(MAPLE)))

    @Test
    fun oneServingIsLoggedAsSixtyMillilitres() {
        val e = diary.logProduct(maple, null, 1.0, Meal.BREAKFAST).entries.single()
        assertClose(60.0, e.grams)
        assertEquals(Units.ML, e.amountUnit)
        assertEquals(true, e.volume)
        assertClose(1.0, e.servings)
        assertClose(210.0, e.kcal) // the label's own per-serving values
    }

    @Test
    fun millilitresAreLoggedWithThePer100MlValues() {
        val e = diary.logProduct(maple, 30.0, null, Meal.BREAKFAST).entries.single()
        assertClose(30.0, e.grams)
        assertEquals(Units.ML, e.amountUnit)
        assertClose(105.0, e.kcal)
    }

    @Test
    fun foodsMeasuredByWeightStayInGrams() {
        val e = diary.logFood(Fixtures.RICE_COOKED, 150.0, Meal.LUNCH).entries.single()
        assertEquals(Units.G, e.amountUnit)
        assertEquals(false, e.volume)
    }

    @Test
    fun repeatCopyAndStepsKeepTheUnit() {
        val e = diary.logProduct(maple, null, 1.0, Meal.BREAKFAST).entries.single()
        val again = assertNotNull(diary.repeat(e.id, Meal.SNACK)).entries.single()
        assertEquals(Units.ML, again.amountUnit)
        assertClose(1.0, again.servings)
        val copied = assertNotNull(diary.copyEntries(listOf(e.id), diary.today())).entries.single()
        assertEquals(Units.ML, copied.amountUnit)
        val stepped = assertNotNull(diary.adjustGrams(e.id, 15.0))
        assertClose(75.0, stepped.grams)
        assertEquals(Units.ML, stepped.amountUnit)
    }

    @Test
    fun recentRemembersTheServingsAndTheUnit() {
        diary.logProduct(maple, null, 1.0, Meal.BREAKFAST)
        val c = diary.recent().single { it.foodId == MAPLE }
        assertClose(60.0, c.grams)
        assertClose(1.0, c.servings)
        assertEquals(Units.ML, c.amountUnit)
    }

    @Test
    fun theLastAmountOfAProduct() {
        assertNull(diary.lastAmount(ProductRef.food(MAPLE)))
        diary.logProduct(maple, 45.0, null, Meal.BREAKFAST)
        val last = assertNotNull(diary.lastAmount(ProductRef.food(MAPLE)))
        assertClose(45.0, last.grams)
        assertNull(last.servings)
        assertEquals(Units.ML, last.amountUnit)
    }

    @Test
    fun aVolumeHasNoWeightUntilTheServingIsWeighed() {
        assertNull(maple.gramsPerBasisUnit)
        assertNull(maple.servingGrams)
        core.servingWeights.save(MAPLE, 80.0)
        assertClose(80.0, maple.servingGrams)
        assertClose(80.0 / 60.0, maple.gramsPerBasisUnit)
        assertEquals(ServingWeights.Source.USER, core.servingWeights.of(MAPLE)?.source)
        assertClose(1.0, core.catalog.find(ProductRef.food(Fixtures.RICE_RAW))?.gramsPerBasisUnit)
    }

    @Test
    fun aRecipeCountsAVolumeOnlyWithTheServingsWeight() {
        core.recipes.start("Pancakes")
        val unknown = assertNotNull(core.recipes.addIngredient(MAPLE, 80.0))
        assertNull(unknown.per100.kcal) // per 100 ml values are not per 100 g: unknown, never guessed

        core.servingWeights.save(MAPLE, 80.0) // one 60 ml serving weighs 80 g
        val known = core.recipes.ingredients(unknown.versionId).single()
        assertClose(262.5, known.per100.kcal) // 350 kcal per 100 ml = 262.5 kcal per 100 g
        assertClose(210.0, known.per100.forGrams(80.0).kcal) // 80 g = one serving
    }

    @Test
    fun aLabelThatPrintsBothKeepsTheVolumeAndItsWeight() {
        val saved = assertIs<UserProductService.Saved>(core.userProducts.submit(UserProductService.LabelProduct(
            gtin = "0012345678905", name = "Olive oil spray", serving = assertNotNull(ServingInput.parse("1 tbsp (15 g / 14 ml)")),
            basis = UserProductService.Basis.PER_SERVING, values = LabelInput.Values(120.0, 14.0, 0.0, 0.0),
        )))
        val oil = assertNotNull(core.catalog.find(ProductRef.food(saved.foodId)))
        assertEquals("ml", oil.basisUnit)
        assertClose(15.0, oil.servingGrams)
        assertEquals(ServingWeights.Source.LABEL, core.servingWeights.of(saved.foodId)?.source)
        // No "1 serving" portion with 14 "grams": a portion is a weight.
        assertEquals(emptyList(), core.foods.portions(saved.foodId))
    }

    private companion object {
        const val MAPLE = 102L
    }
}
