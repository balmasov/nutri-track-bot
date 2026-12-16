package com.nutritrack.app.ui.addfood

import com.nutritrack.shared.food.model.FoodItem
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.food.rawcooked.WeighedAs
import com.nutritrack.shared.food.rawcooked.YieldConversionService
import com.nutritrack.shared.food.rawcooked.YieldFactor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The "I weighed it" part of the amount sheet (S3-01 part 1), without the screen. */
class WeighInfoTest {
    private fun food(id: Long, name: String, state: PrepState, kcal: Double) =
        FoodItem(id, FoodSource.FDC_SR_LEGACY, "$id", name, null, state, null, "g", Nutrients(kcal, 1.0, 1.0, 1.0), null, 4, true)

    private val buckwheat = YieldConversionService.Target(
        food(3, "Buckwheat groats, roasted, dry", PrepState.DRY, 346.0),
        food(4, "Buckwheat groats, roasted, cooked", PrepState.COOKED, 92.0),
    )
    private val reference = YieldFactor(2.6, YieldFactor.Source.REFERENCE, null, 0, "fdc_sr_legacy:water_balance")

    @Test
    fun grainsSayDryAndTheSwitchNeverChangesTheNumber() {
        val info = WeighInfo(buckwheat, reference, null, WeighedAs.RAW, WeighedAs.RAW)
        assertEquals(PrepState.DRY, info.uncooked)
        assertEquals(PrepState.DRY, info.state(WeighedAs.RAW))
        assertEquals(PrepState.COOKED, info.state(WeighedAs.COOKED))
        // The same 70 typed: 70 g dry ≈ 182 g cooked, or 70 g cooked ≈ 26.9 g dry.
        val dry = assertNotNull(info.convert(70.0, WeighedAs.RAW))
        assertEquals(182.0, dry.cookedGrams, 1e-9)
        assertEquals(242.2, dry.total.kcal!!, 1e-9)
        val cooked = assertNotNull(info.convert(70.0, WeighedAs.COOKED))
        assertEquals(70.0 / 2.6, cooked.rawGrams, 1e-9)
        assertNull(info.convert(null, WeighedAs.RAW))
        assertNull(info.convert(0.0, WeighedAs.RAW))
    }

    @Test
    fun anythingElseSaysRaw() {
        val salmon = YieldConversionService.Target(food(13, "Fish, salmon, raw", PrepState.RAW, 142.0), null)
        assertEquals(PrepState.RAW, WeighInfo(salmon, null, null, WeighedAs.RAW, WeighedAs.RAW).uncooked)
        val unknown = YieldConversionService.Target(food(14, "Lentils", PrepState.UNKNOWN, 116.0), null)
        assertEquals(PrepState.RAW, WeighInfo(unknown, null, null, WeighedAs.RAW, WeighedAs.RAW).uncooked)
    }

    @Test
    fun withoutAFactorOnlyTheFoodAsOpenedCanBeLogged() {
        val salmon = YieldConversionService.Target(food(13, "Fish, salmon, raw", PrepState.RAW, 142.0), null)
        val info = WeighInfo(salmon, null, null, WeighedAs.COOKED, WeighedAs.RAW)
        assertNull(info.convert(100.0, WeighedAs.COOKED))
        assertTrue(info.plainAllowed(WeighedAs.RAW)) // raw salmon by its own values
        assertFalse(info.plainAllowed(WeighedAs.COOKED)) // cooked salmon needs a factor first
        assertFalse(WeighInfo(buckwheat, reference, null, WeighedAs.RAW, WeighedAs.RAW).plainAllowed(WeighedAs.RAW))
    }
}
