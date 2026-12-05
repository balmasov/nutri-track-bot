package com.nutritrack.shared.food.off

import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.assertClose
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class OffProductParserTest {
    private fun parse(json: String, origin: String = "dump") = OffProductParser.parse(Json.parseToJsonElement(json), origin)

    @Test
    fun parsesTheDocumentedNutrimentFields() {
        val p = assertNotNull(parse("""
            {"code":"0000105000042","product_name":"Lagg's, herbal tea, peppermint","brands":"Lagg's",
             "countries_tags":["en:united-states"],"serving_size":"1.61 ONZ (45 g)","serving_quantity":45,
             "product_quantity":"425","product_quantity_unit":"g","last_modified_t":1700000000,
             "nutriments":{"energy-kcal_100g":12,"proteins_100g":0,"fat_100g":0.5,"carbohydrates_100g":1.47,
                           "sodium_100g":0.004,"sugars_100g":"1.1"}}"""))
        assertEquals("105000042", p.code)
        assertEquals(12.0, p.per100.kcal)
        assertEquals(0.0, p.per100.protein)
        assertEquals(1.1, p.per100.sugars)
        assertNull(p.per100.fiber)
        assertClose(4.0, p.per100.sodiumMg)
        assertEquals(45.0, p.servingQuantity)
        assertEquals(425.0, p.packageQuantity)
        assertEquals(1700000000L, p.lastModifiedT)
        assertTrue(OffProductParser.soldInUs(p))
    }

    @Test
    fun convertsKilojoulesWhenKcalIsMissing() {
        val p = assertNotNull(parse("""
            {"code":"4006040002005","product_name_en":"Rye bread","product_name":"Roggenbrot",
             "countries_tags":["en:germany"],"nutriments":{"energy-kj_100g":836.8}}""", "api"))
        assertClose(200.0, p.per100.kcal, 0.01)
        assertEquals("Rye bread", p.productName)
        assertNull(p.packageQuantity)
        assertFalse(OffProductParser.soldInUs(p))
    }

    @Test
    fun rejectsProductsWithoutBarcodeOrEnergy() {
        assertNull(parse("""{"code":"","nutriments":{"energy-kcal_100g":100}}"""))
        assertNull(parse("""{"code":"0000105000011","nutriments":{"energy-kcal":280}}"""))
        assertNull(parse("""{"code":"0000105000011","nutriments":{"energy-kcal_100g":"NaN"}}"""))
    }

    @Test
    fun rejectsPhysicallyImpossibleValues() {
        // real dump row: 176.71 kcal per 15 g serving entered as per-100 g value
        assertNull(parse("""{"code":"0041190047864","nutriments":{"energy-kcal_100g":1180}}"""))
        assertNull(parse("""{"code":"0041190047864","nutriments":{"energy-kcal_100g":400,"fat_100g":60,"carbohydrates_100g":60}}"""))
    }

    @Test
    fun rateLimiterAllowsTenPerMinute() = runTest {
        val clock = MutableClock()
        val limiter = SlidingWindowRateLimiter(10, 1.minutes, clock)
        repeat(10) { assertTrue(limiter.tryAcquire()) }
        assertFalse(limiter.tryAcquire())
        clock.advance(61.seconds)
        assertTrue(limiter.tryAcquire())
    }
}
