package com.nutritrack.shared.food.model

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlausibilityTest {
    @Test
    fun pureFatIsTheEnergyLimit() {
        assertTrue(Plausibility.plausible(Nutrients(884.0, 0.0, 100.0, 0.0)))
        assertFalse(Plausibility.plausible(Nutrients(1180.0, 0.0, 10.0, 5.0)))
        assertFalse(Plausibility.plausible(Nutrients(-1.0, null, null, null)))
    }

    @Test
    fun macrosCannotExceed100GramsPer100Grams() {
        assertTrue(Plausibility.plausible(Nutrients(400.0, 10.0, 0.5, 92.0)))
        assertFalse(Plausibility.plausible(Nutrients(400.0, 30.0, 40.0, 60.0)))
        assertTrue(Plausibility.plausible(Nutrients.EMPTY))
    }
}
