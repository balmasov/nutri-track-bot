package com.nutritrack.shared.food.rawcooked

import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.support.TestFoods
import com.nutritrack.shared.support.assertClose
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class YieldFactorsTest {
    private val nov10 = Instant.parse("2026-11-10T18:00:00Z")
    private val nov12 = Instant.parse("2026-11-12T18:00:00Z")
    private val nov20 = Instant.parse("2026-11-20T18:00:00Z")
    private val manual = YieldFactors.Stored(2.8, nov20)
    private val reference = YieldFactors.Reference(2.6, "fdc_sr_legacy:water_balance")

    @Test
    fun measuredWinsOverManualAndReference() {
        val factor = assertNotNull(YieldFactors.choose(listOf(YieldFactors.Stored(2.7, nov12)), manual, reference))
        assertEquals(YieldFactor.Source.MEASURED, factor.source)
        assertEquals(2.7, factor.factor)
        assertEquals(nov12, factor.at)
        assertEquals(1, factor.measurements)
    }

    @Test
    fun medianOfTheLastThreeMeasurements() {
        val measured = listOf(
            YieldFactors.Stored(2.5, nov10),
            YieldFactors.Stored(3.4, nov12),
            YieldFactors.Stored(2.7, nov20),
            YieldFactors.Stored(2.9, Instant.parse("2026-11-01T00:00:00Z")), // older than the last 3
        )
        val factor = assertNotNull(YieldFactors.choose(measured, null, null))
        assertEquals(2.7, factor.factor)
        assertEquals(3, factor.measurements)
        assertEquals(nov20, factor.at)
        val even = assertNotNull(YieldFactors.choose(listOf(YieldFactors.Stored(2.6, nov10), YieldFactors.Stored(2.8, nov12)), null, null))
        assertClose(2.7, even.factor)
    }

    @Test
    fun manualThenReferenceThenNothing() {
        val m = assertNotNull(YieldFactors.choose(emptyList(), manual, reference))
        assertEquals(YieldFactor.Source.MANUAL, m.source)
        assertEquals(2.8, m.factor)
        assertEquals(nov20, m.at)
        val r = assertNotNull(YieldFactors.choose(emptyList(), null, reference))
        assertEquals(YieldFactor.Source.REFERENCE, r.source)
        assertEquals("fdc_sr_legacy:water_balance", r.referenceSource)
        assertNull(YieldFactors.choose(emptyList(), null, null))
    }

    @Test
    fun plausibleFactors() {
        assertTrue(YieldFactors.plausible(2.8))
        assertTrue(YieldFactors.plausible(0.7))
        assertFalse(YieldFactors.plausible(0.1))
        assertFalse(YieldFactors.plausible(28.0))
    }

    @Test
    fun conversionsBothWaysUseTheRawFoodsEnergy() {
        val dry = TestFoods.food(1, "Buckwheat groats, roasted, dry", FoodSource.FDC_SR_LEGACY, PrepState.DRY,
            Nutrients(346.0, 11.7, 2.7, 75.0))
        val cooked = TestFoods.food(2, "Buckwheat groats, roasted, cooked", FoodSource.FDC_SR_LEGACY, PrepState.COOKED,
            Nutrients(92.0, 3.4, 0.6, 19.9))
        val target = YieldConversionService.Target(dry, cooked)
        val factor = YieldFactor(2.8, YieldFactor.Source.MEASURED, nov12, 1, null)
        val toCooked = YieldConversionService.convert(target, factor, 70.0, PrepState.DRY)
        assertClose(196.0, toCooked.cookedGrams)
        assertEquals(70.0, toCooked.rawGrams)
        assertFalse(toCooked.fromCooked)
        assertClose(242.2, toCooked.total.kcal)
        val toDry = YieldConversionService.convert(target, factor, 196.0, PrepState.COOKED)
        assertClose(70.0, toDry.rawGrams)
        assertTrue(toDry.fromCooked)
        assertClose(242.2, toDry.total.kcal)
    }
}
