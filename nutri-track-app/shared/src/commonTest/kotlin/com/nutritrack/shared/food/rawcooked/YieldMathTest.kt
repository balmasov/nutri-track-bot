package com.nutritrack.shared.food.rawcooked

import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.support.assertClose
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class YieldMathTest {
    @Test
    fun gramsBetweenStates() {
        assertClose(280.0, YieldMath.cookedGrams(100.0, 2.8))
        assertClose(100.0, YieldMath.rawGrams(280.0, 2.8))
    }

    @Test
    fun cookedValuePer100IsRawValueDividedByYield() {
        val raw = Nutrients(365.0, 7.13, 0.66, 79.95, 1.3, null, 5.0)
        val cooked = YieldMath.cookedPer100(raw, 2.8)
        assertClose(130.36, cooked.kcal, 0.01)
        assertClose(2.546, cooked.protein, 0.001)
        assertNull(cooked.sugars)
        assertClose(365.0, YieldMath.rawPer100(cooked, 2.8).kcal)
    }

    @Test
    fun yieldFromWaterBalance() {
        assertEquals(2.8, YieldMath.yieldFromWater(11.62, 68.44))
        assertEquals(0.726, YieldMath.yieldFromWater(74.8, 65.3))
        assertNull(YieldMath.yieldFromWater(null, 65.3))
        assertNull(YieldMath.yieldFromWater(10.0, 100.0))
        assertNull(YieldMath.yieldFromWater(1.0, 99.0)) // 99x is implausible
    }

    @Test
    fun yieldMustBePositive() {
        assertFailsWith<IllegalArgumentException> { YieldMath.cookedGrams(100.0, 0.0) }
    }
}
