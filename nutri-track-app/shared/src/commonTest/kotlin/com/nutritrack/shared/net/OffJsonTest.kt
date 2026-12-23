package com.nutritrack.shared.net

import com.nutritrack.shared.food.model.Nutrients
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * A product read from Open Food Facts by the phone is mapped with the rules of our server's own mapping
 * (`OffProductParser`, checked by its `OffProductParserTest`): the same cases here, so both give the same row.
 */
class OffJsonTest {
    private fun parse(json: String) = OffJson.product(Json.parseToJsonElement(json))

    /** The answer of the live API for a real product, with the fields the app asks for (2026-12-23), shortened. */
    private val nutella = """
        {"brands":"Ferrero, Nutella","code":"3017620422003","countries_tags":["en:france","en:germany"],
         "last_modified_t":1797900679,
         "nutriments":{"added-sugars_100g":52.13,"carbohydrates_100g":57.5,"energy-kcal_100g":539,"energy-kj_100g":2252,
           "energy_100g":2252,"fat_100g":30.9,"fiber_100g":0,"nova-group_100g":4,"proteins_100g":6.3,"salt_100g":0.107,
           "saturated-fat_100g":10.6,"sodium_100g":0.0428,"sugars_100g":56.3},
         "nutrition_data":"on","product_name":"Nutella","product_name_en":"Nutella hazelnut spread"}
    """.trimIndent()

    @Test
    fun aRealAnswerIsMappedFieldByField() {
        val product = assertNotNull(parse(nutella))
        assertEquals("3017620422003", product.code)
        assertEquals("Nutella hazelnut spread", product.productName, "the English name when there is one")
        assertEquals("Ferrero, Nutella", product.brands)
        // Sodium is grams in the answer and milligrams in the app.
        assertEquals(Nutrients(539.0, 6.3, 30.9, 57.5, 0.0, 56.3, 42.8), product.per100.copy(sodiumMg = product.per100.sodiumMg?.let { kotlin.math.round(it * 10) / 10 }))
        assertNull(product.servingSize)
        assertNull(product.servingQuantity)
        assertNull(product.packageQuantity)
        assertEquals("en:france,en:germany", product.countriesTags)
        assertEquals(1797900679L, product.lastModifiedT)
        assertEquals("api", product.origin)
    }

    @Test
    fun energyComesFromKilocaloriesOrElseFromKilojoules() {
        assertEquals(100.0, parse("""{"code":"12345670","nutriments":{"energy-kcal_100g":100,"energy-kj_100g":999}}""")?.per100?.kcal)
        assertEquals(100.0, assertNotNull(parse("""{"code":"12345670","nutriments":{"energy-kj_100g":418.4}}""")?.per100?.kcal), 1e-9)
        // "energy_100g" alone has no unit that can be trusted: not used.
        assertNull(parse("""{"code":"12345670","nutriments":{"energy_100g":418.4}}"""))
        assertNull(parse("""{"code":"12345670","nutriments":{}}"""))
        assertNull(parse("""{"code":"12345670"}"""))
    }

    @Test
    fun withoutABarcodeThereIsNoProduct() {
        assertNull(parse("""{"nutriments":{"energy-kcal_100g":100}}"""))
        assertNull(parse("""{"code":"","nutriments":{"energy-kcal_100g":100}}"""))
        assertNull(parse("""{"code":"abc","nutriments":{"energy-kcal_100g":100}}"""))
        assertNull(parse("""{"code":"0000","nutriments":{"energy-kcal_100g":100}}"""))
        assertNull(parse("""[1,2]"""))
        assertNull(OffJson.product(null))
        // Leading zeros are not part of the code the app keeps.
        assertEquals("41143051603", parse("""{"code":"0041143051603","nutriments":{"energy-kcal_100g":100}}""")?.code)
    }

    @Test
    fun physicallyImpossibleValuesAreRefused() {
        assertNull(parse("""{"code":"12345670","nutriments":{"energy-kcal_100g":901}}"""))
        assertNull(parse("""{"code":"12345670","nutriments":{"energy-kcal_100g":-1}}"""))
        assertNull(parse("""{"code":"12345670","nutriments":{"energy-kcal_100g":400,"proteins_100g":40,"fat_100g":40,"carbohydrates_100g":26}}"""))
        assertNotNull(parse("""{"code":"12345670","nutriments":{"energy-kcal_100g":900,"fat_100g":100}}"""))
    }

    @Test
    fun numbersWrittenAsTextAreReadAndAnythingElseIsUnknown() {
        val product = assertNotNull(
            parse(
                """{"code":"12345670","product_name":"  Muesli  ","brands":"","serving_size":"45 g","serving_quantity":"45",
                   "nutriments":{"energy-kcal_100g":"370.5","proteins_100g":" 9 ","fat_100g":"n/a","carbohydrates_100g":null,
                     "sugars_100g":"NaN","fiber_100g":[1]},
                   "countries_tags":[],"last_modified_t":"soon"}""",
            ),
        )
        assertEquals(Nutrients(370.5, 9.0, null, null, null, null, null), product.per100)
        assertEquals("Muesli", product.productName)
        assertNull(product.brands)
        assertEquals("45 g", product.servingSize)
        assertEquals(45.0, product.servingQuantity)
        assertNull(product.countriesTags)
        assertNull(product.lastModifiedT)
    }

    @Test
    fun thePackageSizeCountsOnlyInGramsOrMillilitres() {
        fun size(fields: String) = parse("""{"code":"12345670","nutriments":{"energy-kcal_100g":100},$fields}""")?.packageQuantity
        assertEquals(400.0, size(""""product_quantity":400,"product_quantity_unit":"g""""))
        assertEquals(330.0, size(""""product_quantity":"330","product_quantity_unit":"ML""""))
        assertEquals(250.0, size(""""product_quantity":250"""), "no unit means grams")
        assertNull(size(""""product_quantity":1,"product_quantity_unit":"kg""""))
        assertNull(size(""""product_quantity":0,"product_quantity_unit":"g""""))
        assertNull(size(""""product_quantity":100001,"product_quantity_unit":"g""""))
    }

    @Test
    fun theProductsOwnNameIsUsedWhenThereIsNoEnglishOne() {
        assertEquals("Гречка", parse("""{"code":"12345670","product_name":"Гречка","product_name_en":" ","nutriments":{"energy-kcal_100g":330}}""")?.productName)
        assertNull(parse("""{"code":"12345670","nutriments":{"energy-kcal_100g":330}}""")?.productName)
    }
}
