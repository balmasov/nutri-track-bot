package com.nutritrack.shared.food.search

import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.support.TestFoods
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertSame

class FoodMatchPickerTest {
    @Test
    fun singleHitOrBetterBucketIsConfident() {
        val kefir = hit(1, PrepState.UNKNOWN, FoodHit.ALIAS_EXACT)
        assertSame(kefir, FoodMatchPicker.pick(listOf(kefir), null))
        val other = hit(2, PrepState.UNKNOWN, FoodHit.NAME)
        assertSame(kefir, FoodMatchPicker.pick(listOf(kefir, other), null))
    }

    @Test
    fun tiesAreAmbiguousUnlessTheRequestedStateIsUnique() {
        val cooked = hit(1, PrepState.COOKED, FoodHit.ALIAS_EXACT)
        val dry = hit(2, PrepState.DRY, FoodHit.ALIAS_EXACT)
        val unknown = hit(3, PrepState.UNKNOWN, FoodHit.ALIAS_EXACT)
        assertNull(FoodMatchPicker.pick(listOf(cooked, dry, unknown), null))
        assertSame(cooked, FoodMatchPicker.pick(listOf(cooked, dry, unknown), PrepState.COOKED))
        // "raw" also accepts dry foods, and two cooked variants stay ambiguous
        assertSame(dry, FoodMatchPicker.pick(listOf(dry, cooked), PrepState.RAW))
        val cooked2 = hit(4, PrepState.COOKED, FoodHit.ALIAS_EXACT)
        assertNull(FoodMatchPicker.pick(listOf(cooked, cooked2), PrepState.COOKED))
        assertNull(FoodMatchPicker.pick(emptyList(), null))
    }

    private fun hit(id: Long, state: PrepState, match: Int) =
        FoodHit(TestFoods.food(id, "food $id", FoodSource.FDC_SR_LEGACY, state), match)
}
