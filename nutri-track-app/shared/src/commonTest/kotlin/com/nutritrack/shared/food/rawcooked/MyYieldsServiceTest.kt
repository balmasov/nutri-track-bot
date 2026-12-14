package com.nutritrack.shared.food.rawcooked

import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.testCore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/** UX foundation 8.3 "Recipes and my data": My yields. */
class MyYieldsServiceTest {
    private val clock = MutableClock(Instant.parse("2026-12-02T17:00:00Z"))
    private val core = testCore(clock).also(Fixtures::seed)
    private val my = core.myYields

    private fun measured(factor: Double) {
        core.recipes.start("Buckwheat")
        core.recipes.addIngredient(Fixtures.BUCKWHEAT_DRY, 100.0)
        core.recipes.finishIngredients()
        assertNotNull(core.recipes.finishCooking(factor * 100.0))
        clock.advance(1.days)
    }

    @Test
    fun theListHasEveryFoodWithAFactorOfTheUsersAndItsSource() {
        assertTrue(my.list().isEmpty())
        assertNotNull(my.setTyped(Fixtures.RICE_RAW, 2.8))
        clock.advance(1.days)
        measured(2.4)
        measured(2.6)
        val list = my.list()
        assertEquals(listOf(Fixtures.BUCKWHEAT_DRY, Fixtures.RICE_RAW), list.map { it.foodId }) // latest change first
        val buckwheat = list[0]
        assertEquals(YieldFactor.Source.MEASURED, buckwheat.factor.source)
        assertEquals(2, buckwheat.measuredCount)
        assertEquals(2.5, buckwheat.factor.factor, 0.001) // the median of 2.4 and 2.6
        val rice = list[1]
        assertEquals(YieldFactor.Source.MANUAL, rice.factor.source)
        assertTrue(rice.typedInUse)
        assertEquals(2.8, rice.typed)
    }

    @Test
    fun aTypedFactorIsUsedOnlyWithoutMeasuredCooks() {
        measured(2.5)
        val before = assertNotNull(my.setTyped(Fixtures.BUCKWHEAT_DRY, 3.0))
        val y = assertNotNull(my.get(Fixtures.BUCKWHEAT_DRY))
        assertEquals(3.0, y.typed)
        assertFalse(y.typedInUse)
        assertEquals(2.5, y.factor.factor, 0.001)
        assertNull(my.setTyped(Fixtures.BUCKWHEAT_DRY, 40.0)) // not a cooking yield
        // Undo of the edit
        my.restore(before)
        assertNull(my.get(Fixtures.BUCKWHEAT_DRY)?.typed)
    }

    @Test
    fun deleteForgetsTheFoodsFactorsAndUndoPutsThemBack() {
        measured(2.5)
        my.setTyped(Fixtures.BUCKWHEAT_DRY, 3.0)
        val target = assertNotNull(core.yields.target(Fixtures.BUCKWHEAT_DRY))
        val snapshot = assertNotNull(my.delete(Fixtures.BUCKWHEAT_DRY))
        assertNull(my.get(Fixtures.BUCKWHEAT_DRY))
        // without the user's factors: the reference yield of the pair, if any
        assertTrue(core.yields.factor(target)?.source != YieldFactor.Source.MEASURED)
        assertNull(my.delete(Fixtures.BUCKWHEAT_DRY))

        my.restore(snapshot)
        val back = assertNotNull(my.get(Fixtures.BUCKWHEAT_DRY))
        assertEquals(1, back.measuredCount)
        assertEquals(3.0, back.typed)
        assertEquals(YieldFactor.Source.MEASURED, core.yields.factor(target)?.source)
    }
}
