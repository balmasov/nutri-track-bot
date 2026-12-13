package com.nutritrack.app.ui.recipes

import com.nutritrack.app.ui.components.AmountFieldState
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.Units
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Step 3 of the recipe builder: the pot is subtracted, and a reading that is not above it is an error. */
class CookedWeightFormTest {
    private val pot = CookedWeightForm("Borscht", "Big red pot", 1240.0, hasIngredients = true, unit = DisplayUnit.G)
    private val noPot = CookedWeightForm("Borscht", null, null, hasIngredients = true, unit = DisplayUnit.G)

    @Test
    fun thePotIsSubtractedFromTheScaleReading() {
        assertEquals(CookedWeightForm.Reading.Food(2340.0), pot.read(3580.0))
        assertEquals(2340.0, pot.foodGrams(3580.0))
    }

    @Test
    fun withoutAPotTheReadingIsTheFood() {
        assertEquals(CookedWeightForm.Reading.Food(2340.0), noPot.read(2340.0))
    }

    @Test
    fun aReadingThatIsNotAboveTheEmptyPotCannotBeSaved() {
        assertEquals(CookedWeightForm.Reading.NotAbovePot(1240.0), pot.read(900.0))
        // The empty pot itself leaves no food either.
        assertEquals(CookedWeightForm.Reading.NotAbovePot(1240.0), pot.read(1240.0))
        assertNull(pot.foodGrams(900.0))
        assertNull(pot.foodGrams(1240.0))
        assertEquals(0.5, assertNotNull(pot.foodGrams(1240.5)), 1e-9)
    }

    @Test
    fun theErrorWaitsUntilSaveIsAskedFor() {
        // "358" on the way to "3,580" is below the pot, and is not an error yet.
        assertNull(pot.potError(358.0, saveAsked = false))
        assertEquals(1240.0, pot.potError(358.0, saveAsked = true))
        assertNull(pot.potError(3580.0, saveAsked = true))
        assertNull(noPot.potError(5.0, saveAsked = true))
    }

    @Test
    fun nothingTypedIsNeitherFoodNorAnError() {
        assertEquals(CookedWeightForm.Reading.Empty, pot.read(null))
        assertEquals(CookedWeightForm.Reading.Empty, pot.read(0.0))
        assertEquals(CookedWeightForm.Reading.Empty, noPot.read(0.0))
        assertNull(pot.potError(null, saveAsked = true))
        assertNull(pot.foodGrams(null))
    }

    @Test
    fun aReadingInOuncesIsSubtractedInGrams() {
        // Both separators are accepted: 126,28 oz on the scale.
        val typed = AmountFieldState("126,28")
        val food = assertNotNull(pot.foodGrams(typed.grams(DisplayUnit.OZ)))
        assertEquals(126.28 * Units.GRAMS_PER_OUNCE - 1240.0, food, 1e-6)
        // 40 oz is 1,134 g, less than the pot.
        assertEquals(1240.0, pot.potError(AmountFieldState("40").grams(DisplayUnit.OZ), saveAsked = true))
    }
}
