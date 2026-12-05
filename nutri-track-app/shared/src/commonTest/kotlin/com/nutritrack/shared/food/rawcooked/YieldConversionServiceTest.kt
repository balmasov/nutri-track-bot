package com.nutritrack.shared.food.rawcooked

import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.assertClose
import com.nutritrack.shared.support.testCore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.days

class YieldConversionServiceTest {
    private val clock = MutableClock()
    private val core = testCore(clock).also(Fixtures::seed)
    private val yields = core.yields

    @Test
    fun theReferenceYieldConvertsBothWays() {
        val target = assertNotNull(yields.target(Fixtures.RICE_COOKED))
        assertEquals(Fixtures.RICE_RAW, target.rawFoodId)
        assertEquals(Fixtures.RICE_COOKED, target.cooked?.id)
        val conversion = assertNotNull(yields.convert(target, 70.0, PrepState.RAW))
        assertEquals(YieldFactor.Source.REFERENCE, conversion.factor.source)
        assertEquals("fdc_sr_legacy:water_balance", conversion.factor.referenceSource)
        assertClose(196.0, conversion.cookedGrams)
        assertClose(255.5, conversion.total.kcal) // the energy of 70 g raw rice
    }

    @Test
    fun theUsersOwnFactorWinsOverTheReference() {
        val target = assertNotNull(yields.target(Fixtures.BUCKWHEAT_DRY))
        yields.saveManual(target, 2.9)
        assertEquals(YieldFactor.Source.MANUAL, yields.factor(target)?.source)
        assertClose(100.0, yields.convert(target, 290.0, PrepState.COOKED)?.rawGrams)
        clock.advance(1.days)
        core.yieldRepository.saveMeasured(Fixtures.BUCKWHEAT_DRY, 2.5, clock.now(), recipeVersionId = versionForTest())
        assertEquals(YieldFactor.Source.MEASURED, yields.factor(target)?.source)
        assertFailsWith<IllegalArgumentException> { yields.saveManual(target, 12.0) }
    }

    @Test
    fun aFoodWithoutAPairUsesOnlyTheUsersFactor() {
        val target = assertNotNull(yields.target(Fixtures.SALMON_RAW))
        assertNull(target.cooked)
        assertNull(yields.convert(target, 100.0, PrepState.RAW)) // weigh it once
        yields.saveManual(target, 0.8)
        assertClose(80.0, yields.convert(target, 100.0, PrepState.RAW)?.cookedGrams)
        assertNull(yields.target(999))
    }

    @Test
    fun referenceConversionWithAMethod() {
        val roasted = assertNotNull(core.rawCooked.convert(Fixtures.CHICKEN_RAW, 100.0, PrepState.RAW, PrepState.COOKED, "roasted"))
        assertClose(72.7, roasted.toGrams)
        assertNull(core.rawCooked.convert(Fixtures.CHICKEN_RAW, 100.0, PrepState.RAW, PrepState.COOKED, "boiled"))
        assertEquals(RawCookedService.Variants(Fixtures.RICE_RAW, Fixtures.RICE_COOKED), core.rawCooked.variants(Fixtures.RICE_COOKED))
        assertFailsWith<IllegalArgumentException> {
            core.rawCooked.convert(Fixtures.RICE_RAW, 1.0, PrepState.AS_SOLD, PrepState.COOKED)
        }
    }

    /** A measured yield points at the recipe version it came from. */
    private fun versionForTest(): Long {
        core.recipes.start("Buckwheat")
        core.recipes.addIngredient(Fixtures.BUCKWHEAT_DRY, 100.0)
        core.recipes.finishIngredients()
        return assertNotNull(core.recipes.finishCooking(250.0)).id
    }
}
