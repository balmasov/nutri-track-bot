package com.nutritrack.shared.food.search

import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.support.TestFoods.hit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NearDuplicateCollapserTest {
    @Test
    fun collapsesSameNameWithin3PercentKeepingHigherConfidenceAtTheBetterPosition() {
        val collapsed = NearDuplicateCollapser.collapse(listOf(
            hit(1, "Bananas, raw", FoodSource.FDC_SR_LEGACY, PrepState.RAW, 89.0),
            hit(2, "Apples, raw", FoodSource.FDC_SR_LEGACY, PrepState.RAW, 52.0),
            hit(3, "Banana, raw", FoodSource.FDC_FOUNDATION, PrepState.RAW, 90.0)))
        assertEquals(listOf(3L, 2L), collapsed.map { it.food.id })
    }

    @Test
    fun keepsTheFirstOfEqualConfidence() {
        val collapsed = NearDuplicateCollapser.collapse(listOf(
            hit(10, "Sour cream, light", FoodSource.FDC_FNDDS, PrepState.UNKNOWN, 136.0),
            hit(11, "Sour cream, light", FoodSource.FDC_SR_LEGACY, PrepState.UNKNOWN, 138.0)))
        assertEquals(listOf(10L), collapsed.map { it.food.id })
    }

    @Test
    fun keepsBothWhenEnergyDiffersMoreThan3Percent() {
        val collapsed = NearDuplicateCollapser.collapse(listOf(
            hit(1, "Sour cream, light", FoodSource.FDC_FNDDS, PrepState.UNKNOWN, 136.0),
            hit(2, "Sour cream, light", FoodSource.FDC_SR_LEGACY, PrepState.UNKNOWN, 150.0)))
        assertEquals(2, collapsed.size)
    }

    @Test
    fun differentNamesAreNotDuplicates() {
        val collapsed = NearDuplicateCollapser.collapse(listOf(
            hit(1, "Rice, white, cooked", FoodSource.FDC_FNDDS, PrepState.COOKED, 130.0),
            hit(2, "Rice, brown, cooked", FoodSource.FDC_FNDDS, PrepState.COOKED, 130.0)))
        assertEquals(2, collapsed.size)
    }

    @Test
    fun normalizedNameIgnoresOrderPunctuationAndPlurals() {
        assertEquals(NearDuplicateCollapser.normalizedName("Tomato, raw, red ripe"),
            NearDuplicateCollapser.normalizedName("Tomatoes, red, ripe, raw"))
        assertEquals(NearDuplicateCollapser.normalizedName("Cherry, sweet"), NearDuplicateCollapser.normalizedName("Cherries, sweet"))
        assertTrue(NearDuplicateCollapser.kcalClose(100.0, 103.0))
        assertFalse(NearDuplicateCollapser.kcalClose(100.0, 104.0))
        assertFalse(NearDuplicateCollapser.kcalClose(null, 104.0))
    }
}
