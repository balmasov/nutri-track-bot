package com.nutritrack.shared.barcode

import com.nutritrack.shared.barcode.BarcodeLookupService.FoundOff
import com.nutritrack.shared.barcode.BarcodeLookupService.FoundUserProduct
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.diary.model.Units
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.OffProduct
import com.nutritrack.shared.food.product.ProductRef
import com.nutritrack.shared.label.LabelInput
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.assertClose
import com.nutritrack.shared.support.testCore
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * S3-01 part 3: an Open Food Facts product picked as a recipe ingredient is copied into the user's products (the
 * tables of Add from label) with its barcode and the origin "off"; picked again, the copy is reused.
 */
class OffIngredientTest {
    private val clock = MutableClock()
    private val core = testCore(clock).also(Fixtures::seed).also {
        it.offProducts.upsert(listOf(NUTELLA))
    }

    @Test
    fun pickingAnOpenFoodFactsProductCopiesItIntoTheUsersProducts() {
        val id = assertNotNull(core.userProducts.ingredientFood(ProductRef.off(NUTELLA.code)))
        val food = assertNotNull(core.foods.findById(id))
        assertEquals(FoodSource.USER, food.source)
        assertEquals("Nutella", food.name)
        assertEquals("Ferrero", food.brand)
        assertEquals("g", food.basisUnit)
        assertEquals(NUTELLA.per100, food.per100) // fibre, sugars and sodium too: a copy, not a new estimate

        val product = assertNotNull(core.catalog.find(ProductRef.food(id)))
        assertTrue(product.copiedFromOff)
        val serving = assertNotNull(product.serving)
        assertClose(15.0, serving.size)
        assertEquals("g", serving.unit)
        assertClose(539.0 * 0.15, serving.perServing.kcal)
        assertClose(400.0, product.packageSize)

        val mine = core.myProducts.list().single()
        assertEquals(id, mine.foodId)
        assertEquals("3017620422003", mine.gtin)
        assertTrue(mine.fromOpenFoodFacts)

        // The Open Food Facts row stays as it was (ODbL data is kept apart; the copy is the user's).
        assertNotNull(core.offProducts.find(NUTELLA.code))
    }

    @Test
    fun pickingItAgainReusesTheCopy() {
        val first = core.userProducts.ingredientFood(ProductRef.off(NUTELLA.code))
        val again = core.userProducts.ingredientFood(ProductRef.off(NUTELLA.code))
        assertEquals(first, again)
        assertEquals(1, core.myProducts.list().size)
    }

    @Test
    fun theBarcodeLookupFindsTheCopyFirst() = runTest {
        assertIs<FoundOff>(core.barcodes.lookup("3017620422003"))
        val id = core.userProducts.ingredientFood(ProductRef.off(NUTELLA.code))
        assertEquals(id, assertIs<FoundUserProduct>(core.barcodes.lookup("3017620422003")).food.id)
    }

    @Test
    fun aProductTypedFromTheLabelWithThatBarcodeIsUsedAsItIs() {
        val typed = assertIs<UserProductService.Saved>(
            core.userProducts.submit(
                UserProductService.LabelProduct(
                    "3017620422003", "My Nutella", null, UserProductService.Basis.PER_100,
                    LabelInput.Values(539.0, 6.3, 30.9, 57.5),
                ),
                userConfirmed = true,
            ),
        )
        assertEquals(typed.foodId, core.userProducts.ingredientFood(ProductRef.off(NUTELLA.code)))
        assertFalse(core.myProducts.list().single().fromOpenFoodFacts)
    }

    @Test
    fun aFoodIsItsOwnIngredientAndAnUnknownProductIsNone() {
        assertEquals(Fixtures.RICE_COOKED, core.userProducts.ingredientFood(ProductRef.food(Fixtures.RICE_COOKED)))
        assertNull(core.userProducts.ingredientFood(ProductRef.off("4006040000000")))
    }

    @Test
    fun withoutAServingTheCopyKeepsItsPackage() {
        core.offProducts.upsert(listOf(NUTELLA.copy(code = "4000000000001", servingSize = null, servingQuantity = null)))
        val id = assertNotNull(core.userProducts.ingredientFood(ProductRef.off("4000000000001")))
        val product = assertNotNull(core.catalog.find(ProductRef.food(id)))
        assertNull(product.serving)
        assertClose(400.0, product.packageSize)
    }

    @Test
    fun theCopyIsARecipeIngredientInGrams() {
        val id = assertNotNull(core.userProducts.ingredientFood(ProductRef.off(NUTELLA.code)))
        core.recipes.start("Crêpes")
        val ingredient = assertNotNull(core.recipes.addIngredient(id, 30.0))
        assertClose(539.0, ingredient.per100.kcal)
        assertEquals("Nutella", ingredient.foodName)
    }

    @Test
    fun aDrinkIsMeasuredInMillilitresAndItsCopyNeedsTheWeightOfAServing() {
        // Open Food Facts: "1 portion (330 ml)", serving quantity 330, values per 100 ml (part 2: never a density).
        core.offProducts.upsert(listOf(COLA))
        val product = assertNotNull(core.catalog.find(ProductRef.off(COLA.code)))
        assertTrue(product.volume)
        assertEquals("ml", assertNotNull(product.serving).unit)
        assertNull(product.gramsPerBasisUnit)
        val logged = core.diary.logProduct(product, null, 1.0, Meal.SNACK).entries.single()
        assertEquals(Units.ML, logged.amountUnit)
        assertClose(330.0, logged.grams)

        val id = assertNotNull(core.userProducts.ingredientFood(ProductRef.off(COLA.code)))
        val copy = assertNotNull(core.catalog.find(ProductRef.food(id)))
        assertTrue(copy.volume)
        assertEquals(emptyList(), core.foods.portions(id)) // a portion is a weight
        core.recipes.start("Cake")
        assertNull(assertNotNull(core.recipes.addIngredient(id, 100.0)).per100.kcal) // unknown until weighed
        core.servingWeights.save(id, 340.0)
        assertClose(44.0 * 330.0 / 340.0, core.recipes.ingredients(assertNotNull(core.recipes.current()).id).single().per100.kcal)
    }

    @Test
    fun aDrinkWhoseServingPrintsItsWeightKeepsIt() {
        core.offProducts.upsert(listOf(COLA.copy(code = "4000000000002", servingSize = "1 tbsp (15 g / 14 ml)", servingQuantity = 14.0)))
        assertClose(15.0, assertNotNull(core.catalog.find(ProductRef.off("4000000000002"))).servingGrams)
        val id = assertNotNull(core.userProducts.ingredientFood(ProductRef.off("4000000000002")))
        assertClose(15.0, assertNotNull(core.catalog.find(ProductRef.food(id))).servingGrams)
    }

    @Test
    fun theOriginComesBackWithTheBackup() {
        val id = assertNotNull(core.userProducts.ingredientFood(ProductRef.off(NUTELLA.code)))
        val phone = testCore(clock)
        phone.backup.restore(phone.backup.read(core.backup.exportJson()))
        val restored = phone.myProducts.list().single()
        assertTrue(restored.fromOpenFoodFacts)
        assertNotEquals(0L, restored.foodId)
        assertTrue(assertNotNull(phone.catalog.find(ProductRef.food(restored.foodId))).copiedFromOff)
        assertEquals(id, restored.foodId)
    }

    private companion object {
        val NUTELLA = OffProduct(
            "3017620422003", "Nutella", "Ferrero", Nutrients(539.0, 6.3, 30.9, 57.5, 3.4, 56.3, 42.0),
            "15 g", 15.0, "en:france", null, "dump", 400.0,
        )
        val COLA = OffProduct(
            "5449000000996", "Coca-Cola Original", "Coca-Cola", Nutrients(44.0, 0.0, 0.0, 10.9),
            "1 portion (330 ml)", 330.0, "en:belgium", null, "dump", 330.0,
        )
    }
}
