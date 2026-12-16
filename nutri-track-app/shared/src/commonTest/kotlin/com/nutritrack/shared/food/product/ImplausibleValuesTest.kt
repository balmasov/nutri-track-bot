package com.nutritrack.shared.food.product

import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** "These values look wrong" (UX 8.3): the physical limits for everyone but the user, the Atwater check for OFF data. */
class ImplausibleValuesTest {
    private fun product(source: FoodSource, per100: Nutrients) = Product(
        if (source == FoodSource.OFF) ProductRef.off("3017620422003") else ProductRef.food(1), "Product", null, source,
        source.confidence, PrepState.AS_SOLD, "g", per100, null, null,
    )

    private fun off(kcal: Double?, protein: Double?, fat: Double?, carbs: Double?) =
        ImplausibleValues.of(product(FoodSource.OFF, Nutrients(kcal, protein, fat, carbs)))

    @Test
    fun openFoodFactsDataMustAddUpByTheAtwaterFactors() {
        assertFalse(off(539.0, 6.3, 30.9, 57.5)) // a hazelnut spread: 4×6.3 + 9×30.9 + 4×57.5 = 533
        assertTrue(off(300.0, 2.0, 1.0, 15.0)) // kJ typed as kcal: the macros give 77
        assertTrue(off(54.0, 6.3, 30.9, 57.5)) // a digit lost
        assertFalse(off(15.0, 0.0, 0.0, 0.0)) // within 20 kcal
        assertFalse(off(0.0, 0.0, 0.0, 0.0)) // water
        assertFalse(off(300.0, null, 1.0, 15.0)) // a value unknown: nothing to compare
        assertTrue(off(1200.0, null, null, null)) // the limits still apply
    }

    @Test
    fun brandedLabelDataIsHeldOnlyToTheLimits() {
        // A beer: alcohol has energy the general factors don't count (43 kcal from 3.6 g carbs).
        assertFalse(ImplausibleValues.of(product(FoodSource.FDC_BRANDED, Nutrients(43.0, 0.5, 0.0, 3.6))))
        assertTrue(ImplausibleValues.of(product(FoodSource.FDC_BRANDED, Nutrients(950.0, 0.0, 100.0, 0.0))))
    }

    @Test
    fun theUsersOwnProductsNeverLookWrong() {
        assertFalse(ImplausibleValues.of(product(FoodSource.USER, Nutrients(2000.0, 6.0, 12.0, 18.0))))
    }
}
