package com.nutritrack.shared.food.rawcooked

import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.support.assertClose
import kotlin.test.Test
import kotlin.test.assertEquals

class RawCookedServiceTest {
    private val rawRice = Nutrients(365.0, 7.13, 0.66, 79.95)

    @Test
    fun rawToCookedFromTheRawFood() {
        val result = RawCookedService.compute(rawRice, true, 50.0, PrepState.DRY, PrepState.COOKED, 2.8, 7,
            "fdc_sr_legacy:water_balance", 1, 2)
        assertClose(140.0, result.toGrams)
        assertClose(182.5, result.total.kcal) // energy of 50 g raw
        assertClose(130.36, result.toPer100.kcal, 0.01)
        assertEquals("fdc_sr_legacy:water_balance", result.factorSource)
        assertEquals(7, result.pairId)
    }

    @Test
    fun cookedToRawFromTheRawFoodKeepsTheSameEnergy() {
        val result = RawCookedService.compute(rawRice, true, 140.0, PrepState.COOKED, PrepState.RAW, 2.8, 7, "s", 1, 2)
        assertClose(50.0, result.toGrams)
        assertClose(182.5, result.total.kcal)
        assertClose(365.0, result.toPer100.kcal)
    }

    @Test
    fun conversionFromTheCookedFood() {
        val cookedRice = Nutrients(130.0, 2.69, 0.28, 28.17)
        val result = RawCookedService.compute(cookedRice, false, 100.0, PrepState.COOKED, PrepState.DRY, 2.6, 7, "s", 1, 2)
        assertClose(38.46, result.toGrams, 0.01)
        assertClose(130.0, result.total.kcal)
        assertClose(338.0, result.toPer100.kcal)
    }

    @Test
    fun sameStateIsIdentity() {
        val result = RawCookedService.compute(rawRice, true, 80.0, PrepState.RAW, PrepState.RAW, 2.8, 7, "s", 1, 2)
        assertEquals(80.0, result.toGrams)
        assertClose(292.0, result.total.kcal)
    }
}
