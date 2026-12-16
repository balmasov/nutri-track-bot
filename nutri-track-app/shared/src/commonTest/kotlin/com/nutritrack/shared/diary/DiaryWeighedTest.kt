package com.nutritrack.shared.diary

import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.diary.model.Units
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.food.rawcooked.WeighedAs
import com.nutritrack.shared.food.rawcooked.YieldFactor
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.assertClose
import com.nutritrack.shared.support.testCore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.days

/** S3-01 part 1: a single food logged by its dry/raw or cooked weight, and what happens to such an entry later. */
class DiaryWeighedTest {
    private val clock = MutableClock()
    private val core = testCore(clock).also(Fixtures::seed)
    private val diary = core.diary

    private fun log(foodId: Long, grams: Double, weighedAs: WeighedAs) =
        diary.logWeighed(assertNotNull(diary.weighed(foodId, grams, weighedAs)), Meal.LUNCH).entries.single()

    @Test
    fun riceWeighedRawIsLoggedWithItsCookedEquivalent() {
        val e = log(Fixtures.RICE_RAW, 70.0, WeighedAs.RAW)
        assertEquals(Fixtures.RICE_RAW, e.foodId)
        assertClose(70.0, e.grams)
        val w = assertNotNull(e.weighed)
        assertEquals(PrepState.RAW, w.state)
        assertClose(196.0, w.otherGrams)
        assertClose(2.8, w.factor)
        assertEquals(YieldFactor.Source.REFERENCE, w.source)
        assertClose(255.5, e.kcal) // 70 g of raw rice
    }

    @Test
    fun cookedWeightLogsTheCookedFoodWithTheRawValues() {
        // Opened on either food of the pair: the cooked buckwheat is what was weighed.
        val e = log(Fixtures.BUCKWHEAT_DRY, 260.0, WeighedAs.COOKED)
        assertEquals(Fixtures.BUCKWHEAT_COOKED, e.foodId)
        assertEquals("Buckwheat groats, roasted, cooked", e.description)
        assertClose(260.0, e.grams)
        assertEquals(PrepState.COOKED, e.weighed?.state)
        assertClose(100.0, e.weighed?.otherGrams)
        assertClose(346.0, e.kcal) // 100 g dry, not 260 g × the cooked food's 92 kcal
        assertClose(11.73, e.protein)
    }

    @Test
    fun grainsAreDryAndEverythingElseIsRaw() {
        assertEquals(PrepState.DRY, log(Fixtures.BUCKWHEAT_COOKED, 70.0, WeighedAs.RAW).weighed?.state)
        assertEquals(PrepState.RAW, log(Fixtures.CHICKEN_ROASTED, 150.0, WeighedAs.RAW).weighed?.state)
    }

    @Test
    fun aFoodWithoutAPairConvertsOnlyWithTheUsersFactor() {
        assertNull(diary.weighed(Fixtures.SALMON_RAW, 80.0, WeighedAs.COOKED)) // no factor: weigh it once
        assertNotNull(core.myYields.setTyped(Fixtures.SALMON_RAW, 0.8))
        val e = log(Fixtures.SALMON_RAW, 80.0, WeighedAs.COOKED)
        assertEquals(Fixtures.SALMON_RAW, e.foodId) // the only food there is
        assertEquals(PrepState.COOKED, e.weighed?.state)
        assertClose(100.0, e.weighed?.otherGrams)
        assertClose(142.0, e.kcal)
        assertEquals(YieldFactor.Source.MANUAL, e.weighed?.source)
    }

    @Test
    fun measuredBeatsTypedBeatsReference() {
        assertEquals(YieldFactor.Source.REFERENCE, diary.weighed(Fixtures.RICE_RAW, 100.0, WeighedAs.RAW)?.factor?.source)
        core.myYields.setTyped(Fixtures.RICE_RAW, 3.0)
        val typed = assertNotNull(diary.weighed(Fixtures.RICE_RAW, 100.0, WeighedAs.RAW))
        assertEquals(YieldFactor.Source.MANUAL, typed.factor.source)
        assertClose(300.0, typed.cookedGrams)
        clock.advance(1.days)
        assertNotNull(core.myYields.addMeasured(Fixtures.RICE_RAW, 70.0, 175.0)) // "Enter both weights": ×2.5
        val measured = assertNotNull(diary.weighed(Fixtures.RICE_COOKED, 250.0, WeighedAs.COOKED))
        assertEquals(YieldFactor.Source.MEASURED, measured.factor.source)
        assertClose(100.0, measured.rawGrams)
    }

    @Test
    fun anImplausiblePairOfWeightsIsNotSaved() {
        assertNull(core.myYields.addMeasured(Fixtures.SALMON_RAW, 100.0, 600.0)) // ×6
        assertNull(core.myYields.addMeasured(Fixtures.SALMON_RAW, 100.0, 10.0)) // ×0.1
        assertNull(core.myYields.addMeasured(Fixtures.SALMON_RAW, 0.0, 10.0))
        assertNull(core.myYields.setTyped(Fixtures.SALMON_RAW, 5.5))
        assertNull(diary.weighed(Fixtures.SALMON_RAW, 100.0, WeighedAs.RAW))
    }

    @Test
    fun ouncesAreGramsByTheTimeTheyConvert() {
        val grams = Units.toGrams(2.5, com.nutritrack.shared.diary.model.DisplayUnit.OZ)
        val e = log(Fixtures.RICE_RAW, grams, WeighedAs.RAW)
        assertClose(70.9, e.grams)
        assertClose(198.4, e.weighed?.otherGrams)
    }

    @Test
    fun repeatKeepsTheStateAndTheAmountWithTodaysFactor() {
        val first = log(Fixtures.RICE_COOKED, 200.0, WeighedAs.COOKED)
        core.myYields.setTyped(Fixtures.RICE_RAW, 2.5)
        val again = assertNotNull(diary.repeat(first.id, Meal.DINNER)).entries.single()
        assertEquals(Fixtures.RICE_COOKED, again.foodId)
        assertClose(200.0, again.grams)
        assertEquals(PrepState.COOKED, again.weighed?.state)
        assertClose(80.0, again.weighed?.otherGrams)
        assertEquals(YieldFactor.Source.MANUAL, again.weighed?.source)
        // Recent offers it on the cooked state with the cooked grams.
        val recent = diary.recent().first()
        assertEquals(WeighedAs.COOKED, recent.weighedAs)
        assertEquals(PrepState.COOKED, recent.weighedState)
        assertClose(200.0, recent.grams)
    }

    @Test
    fun repeatWithoutAFactorAnyMoreUsesTheOneItWasLoggedWith() {
        core.myYields.setTyped(Fixtures.SALMON_RAW, 0.8)
        val first = log(Fixtures.SALMON_RAW, 80.0, WeighedAs.COOKED)
        core.myYields.delete(Fixtures.SALMON_RAW)
        val again = assertNotNull(diary.repeat(first.id, Meal.DINNER)).entries.single()
        assertClose(100.0, again.weighed?.otherGrams)
        assertClose(0.8, again.weighed?.factor)
    }

    @Test
    fun editingChangesTheStateNotTheNumberAndUndoPutsItBack() {
        val cooked = log(Fixtures.RICE_COOKED, 200.0, WeighedAs.COOKED)
        val raw = assertNotNull(diary.changeWeighed(cooked.id, 200.0, WeighedAs.RAW))
        assertEquals(Fixtures.RICE_RAW, raw.foodId)
        assertEquals("Rice, white, long-grain, regular, raw, enriched", raw.description)
        assertClose(200.0, raw.grams)
        assertEquals(PrepState.RAW, raw.weighed?.state)
        assertClose(560.0, raw.weighed?.otherGrams)
        assertClose(730.0, raw.kcal)
        assertEquals(cooked, diary.revert(cooked))
    }

    @Test
    fun anEditUsesTheFactorOfTheDayOfTheEdit() {
        val e = log(Fixtures.RICE_RAW, 100.0, WeighedAs.RAW)
        core.myYields.setTyped(Fixtures.RICE_RAW, 3.0)
        val edited = assertNotNull(diary.changeWeighed(e.id, 100.0, WeighedAs.RAW))
        assertClose(300.0, edited.weighed?.otherGrams)
        assertEquals(YieldFactor.Source.MANUAL, edited.weighed?.source)
        assertClose(e.kcal!!, edited.kcal) // the same raw grams: the same values
    }

    @Test
    fun stepsCopiesAndSavedMealsKeepItRight() {
        val e = log(Fixtures.RICE_COOKED, 200.0, WeighedAs.COOKED)
        // +/- steps scale the other state's grams with the snapshot.
        val more = assertNotNull(diary.adjustGrams(e.id, 100.0))
        assertClose(300.0, more.grams)
        assertClose(e.weighed!!.otherGrams * 1.5, more.weighed?.otherGrams, 1e-6)
        // A copy keeps the snapshot, the state and the factor.
        val copy = assertNotNull(diary.copyEntries(listOf(e.id), diary.today())).entries.single()
        assertEquals(more.weighed, copy.weighed)
        // A saved meal keeps the raw food and raw grams, which is what the values are.
        val meal = assertNotNull(diary.saveAsMeal(listOf(e.id), "Rice"))
        val logged = assertNotNull(diary.logSavedMeal(meal.id, Meal.DINNER)).entries.single()
        assertEquals(Fixtures.RICE_RAW, logged.foodId)
        assertClose(more.weighed!!.otherGrams, logged.grams)
        assertClose(more.kcal!!, logged.kcal, 0.5) // the raw grams are kept to 0.1 g
    }
}
