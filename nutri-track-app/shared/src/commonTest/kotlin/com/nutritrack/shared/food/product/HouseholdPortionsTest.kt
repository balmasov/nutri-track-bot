package com.nutritrack.shared.food.product

import com.nutritrack.shared.food.model.FoodPortion
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.net.ApiFoodDetail
import com.nutritrack.shared.net.ApiFoodPortion
import com.nutritrack.shared.support.ApiExamples
import com.nutritrack.shared.support.testCore
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

/** The household portions the amount sheet offers ("1 cup", UX 8.3), from the USDA portions stored with a food. */
class HouseholdPortionsTest {
    private var id = 0L
    private fun portion(description: String, grams: Double, default: Boolean = false) = FoodPortion(++id, description, grams, default)
    private fun offered(source: FoodSource, unit: String, vararg portions: FoodPortion) =
        HouseholdPortions.offered(source, unit, portions.toList()).map { it.description to it.grams }

    @Test
    fun aGenericFoodOffersItsMeasuresButNotBareWeightsOrQuantityNotSpecified() {
        // As stored on the phone for FNDDS oatmeal and SR Legacy squid (S3-02).
        assertEquals(
            listOf("1 cup, cooked" to 240.0, "1 cup, dry, yields" to 485.0),
            offered(
                FoodSource.FDC_FNDDS, "g",
                portion("1 cup, cooked", 240.0, default = true), portion("1 cup, dry, yields", 485.0),
                portion("1 oz, dry, yields", 170.0), portion("Quantity not specified", 240.0),
            ),
        )
        assertEquals(emptyList(), offered(FoodSource.FDC_SR_LEGACY, "g", portion("1 oz, boneless", 28.35), portion("3 oz", 85.0)))
        assertEquals(
            listOf("1 cup" to 185.0, "1 tbsp" to 11.6),
            offered(FoodSource.FDC_SR_LEGACY, "g", portion("1 cup", 185.0, true), portion("1 tbsp", 11.6), portion("1 CUP", 185.0)),
        )
    }

    @Test
    fun aLabelProductOrAFoodMeasuredByVolumeOffersNone() {
        // Their one portion is the label serving, offered as "serving"; and a gram portion of an ml food needs a density.
        assertEquals(emptyList(), offered(FoodSource.FDC_BRANDED, "g", portion("1 serving (1 oz. (28g/about 1 inch cube))", 28.0)))
        assertEquals(emptyList(), offered(FoodSource.USER, "g", portion("1 serving (30 g)", 30.0)))
        assertEquals(emptyList(), offered(FoodSource.FDC_SR_LEGACY, "ml", portion("1 cup", 240.0)))
    }

    @Test
    fun atMostFourAreOffered() {
        val many = (1..6).map { portion("$it pieces", it * 10.0) }.toTypedArray()
        assertEquals(HouseholdPortions.MAX, offered(FoodSource.FDC_FOUNDATION, "g", *many).size)
    }

    @Test
    fun theCatalogGivesAStoredFoodItsPortions() {
        val core = testCore()
        val json = Json { ignoreUnknownKeys = true }
        val detail = json.decodeFromString(ApiFoodDetail.serializer(), ApiExamples.FOOD_DETAIL).let {
            it.copy(food_portion = listOf(ApiFoodPortion(3, "1 cup", 164.0, 1, 1), ApiFoodPortion(3, "1 oz", 28.35, 0, 2)))
        }
        core.serverFoods.store(detail)
        val product = core.catalog.find(ProductRef.food(3))!!
        assertEquals(listOf(Product.HouseholdPortion("1 cup", 164.0)), product.portions)
    }
}
