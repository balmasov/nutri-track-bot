package com.nutritrack.app.ui.addfood

import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.food.product.Product
import com.nutritrack.shared.food.product.ProductRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** The live values of the amount sheet. */
class AmountPreviewTest {
    private val chicken = Product(
        ProductRef.Food(13502), "Chicken, breast, boneless, skinless, raw", null, FoodSource.FDC_FOUNDATION, 5,
        PrepState.RAW, "g", Nutrients(112.0, 22.5, 1.9, null), null, null,
    )

    @Test
    fun aZeroWhileADecimalIsBeingTypedShowsNoValuesAndDoesNotFail() {
        val target = LoadedTarget(chicken, null)
        // The field holds "0" on the way to "0.5": the diary refuses an entry without an amount, so it is not asked.
        assertNull(target.preview(0.0, Meal.LUNCH))
        val half = assertNotNull(target.preview(50.0, Meal.LUNCH))
        assertEquals(56.0, assertNotNull(half.kcal), 0.05)
        assertNull(half.carbs) // unknown stays unknown
    }

    @Test
    fun nothingLoadedShowsNoValues() {
        assertNull(LoadedTarget(null, null).preview(100.0, Meal.LUNCH))
    }
}
