package com.nutritrack.shared.food.search

import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.support.TestFoods.hit
import kotlin.test.Test
import kotlin.test.assertEquals

class StateDiversifierTest {
    private val ranked = listOf(
        hit(1, "Chicken breast, roasted", FoodSource.FDC_FNDDS, PrepState.COOKED, 165.0),
        hit(2, "Chicken breast, baked", FoodSource.FDC_FNDDS, PrepState.COOKED, 160.0),
        hit(3, "Chicken breast, grilled", FoodSource.FDC_FNDDS, PrepState.COOKED, 151.0),
        hit(4, "Chicken breast, raw", FoodSource.FDC_SR_LEGACY, PrepState.RAW, 120.0),
        hit(5, "Chicken breast, nfs", FoodSource.FDC_FNDDS, PrepState.UNKNOWN, 150.0),
    )

    @Test
    fun bringsARawVariantOntoTheFirstPage() {
        val result = StateDiversifier.diversify(ranked, 3, null)
        assertEquals(listOf(1L, 2L, 4L), result.take(3).map { it.food.id })
        assertEquals(5, result.size)
    }

    @Test
    fun leavesTheOrderAloneWhenAStateWasRequestedOrThePageIsMixed() {
        assertEquals(ranked, StateDiversifier.diversify(ranked, 3, PrepState.COOKED))
        assertEquals(ranked, StateDiversifier.diversify(ranked, 4, null))
        assertEquals(ranked, StateDiversifier.diversify(ranked, 10, null))
    }
}
