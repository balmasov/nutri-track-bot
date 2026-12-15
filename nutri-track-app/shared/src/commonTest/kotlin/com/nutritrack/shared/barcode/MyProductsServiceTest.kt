package com.nutritrack.shared.barcode

import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.product.ProductRef
import com.nutritrack.shared.label.LabelInput
import com.nutritrack.shared.label.ServingInput
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.testCore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/** UX foundation 8.3 "Recipes and my data": My products. */
class MyProductsServiceTest {
    private val clock = MutableClock(Instant.parse("2026-12-02T17:00:00Z"))
    private val core = testCore(clock).also(Fixtures::seed)
    private val trailMix = UserProductService.LabelProduct(
        gtin = "0012345678905", name = "Trail mix", serving = ServingInput.Serving(40.0, "g", "1/4 cup (40g)"),
        basis = UserProductService.Basis.PER_SERVING, values = LabelInput.Values(200.0, 12.0, 18.0, 6.0),
    )

    private companion object {
        const val GTIN = "12345678905"
    }

    private fun add(): Long = assertIs<UserProductService.Saved>(core.userProducts.submit(trailMix)).foodId

    @Test
    fun theListHasTheLabelProductsWithBarcodeServingAndValues() {
        assertTrue(core.myProducts.list().isEmpty())
        val id = add()
        val p = core.myProducts.list().single()
        assertEquals(id, p.foodId)
        assertEquals("Trail mix", p.name)
        assertEquals("12345678905", p.gtin) // normalized, as stored
        assertEquals(40.0, p.servingSize)
        assertEquals("1/4 cup (40g)", p.servingText)
        assertEquals(500.0, p.per100.kcal!!, 0.001) // 200 kcal per 40 g
    }

    @Test
    fun anEditChangesTheProductInPlaceAndTheDiaryKeepsItsSnapshot() {
        val id = add()
        val entry = core.diary.logFood(id, 40.0, Meal.SNACK).entries.single()
        assertEquals(200.0, entry.kcal!!, 0.01)

        val edited = trailMix.copy(name = "Trail mix, salted", serving = null, basis = UserProductService.Basis.PER_100,
            values = LabelInput.Values(450.0, 10.0, 20.0, 60.0))
        // 4·10 + 9·20 + 4·60 = 460 against 450: passes the check
        val outcome = assertIs<MyProductsService.Edited>(core.myProducts.edit(id, edited))
        val p = assertNotNull(core.myProducts.get(id))
        assertEquals("Trail mix, salted", p.name)
        assertEquals(450.0, p.per100.kcal)
        assertNull(p.servingSize) // no serving now: no "1 serving" portion either
        assertNull(core.catalog.find(ProductRef.food(id))?.serving)
        // the same row: the barcode still finds it, the diary entry did not change
        assertEquals(id, core.foods.findUserProduct(GTIN)?.id)
        assertEquals(200.0, core.diary.entry(entry.id)?.kcal!!, 0.01)
        // a repeat logs the new values
        assertEquals(180.0, core.diary.repeat(entry.id, Meal.SNACK)?.entries?.single()?.kcal!!, 0.01)

        // Undo: the old name, serving and values
        core.myProducts.restore(outcome.previous)
        val back = assertNotNull(core.myProducts.get(id))
        assertEquals("Trail mix", back.name)
        assertEquals(40.0, back.servingSize)
        assertEquals(200.0, core.catalog.find(ProductRef.food(id))?.serving?.perServing?.kcal!!, 0.01)
    }

    @Test
    fun valuesThatDoNotAddUpNeedAConfirmation() {
        val id = add()
        val wrong = trailMix.copy(values = LabelInput.Values(600.0, 12.0, 18.0, 6.0))
        assertIs<MyProductsService.NeedsCheck>(core.myProducts.edit(id, wrong))
        assertEquals(500.0, core.myProducts.get(id)?.per100?.kcal!!, 0.001)
        assertIs<MyProductsService.Edited>(core.myProducts.edit(id, wrong, userConfirmed = true))
        assertIs<MyProductsService.NotFound>(core.myProducts.edit(Fixtures.RICE_COOKED, trailMix))
    }

    @Test
    fun deleteHidesTheProductButKeepsTheDiaryAndUndoBringsItBack() {
        val id = add()
        val entry = core.diary.logFood(id, 40.0, Meal.SNACK).entries.single()
        assertFalse(core.myProducts.delete(Fixtures.RICE_COOKED)) // not the user's
        assertTrue(core.myProducts.delete(id))
        assertTrue(core.myProducts.list().isEmpty())
        assertNull(core.foods.findUserProduct(GTIN))
        assertEquals(id, core.diary.entry(entry.id)?.foodId)
        assertEquals(200.0, core.diary.entry(entry.id)?.kcal!!, 0.01)

        core.myProducts.undelete(id)
        assertEquals(id, core.foods.findUserProduct(GTIN)?.id)
        assertEquals(1, core.myProducts.list().size)
    }
}
