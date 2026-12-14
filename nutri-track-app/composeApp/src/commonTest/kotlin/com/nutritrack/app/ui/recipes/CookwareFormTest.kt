package com.nutritrack.app.ui.recipes

import com.nutritrack.app.ui.components.AmountFieldState
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.Units
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** A pot being added or changed on the Cookware tab. */
class CookwareFormTest {
    @Test
    fun aPotNeedsANameAndAnEmptyWeight() {
        assertTrue(CookwareForm(null, "Big red pot", 1240.0).canSave)
        assertFalse(CookwareForm(null, "   ", 1240.0).canSave)
        assertFalse(CookwareForm(null, "Big red pot", null).canSave)
        // A pot that weighs nothing subtracts nothing.
        assertFalse(CookwareForm(null, "Big red pot", 0.0).canSave)
    }

    @Test
    fun theNameIsSavedWithoutSpacesAroundIt() {
        assertEquals("Frying pan", CookwareForm(7, "  Frying pan ", 890.0).trimmedName)
    }

    @Test
    fun theNameFieldKeepsOneShortLine() {
        assertEquals("Big red pot", CookwareForm.cleanName("Big\nred pot"))
        assertEquals(CookwareForm.NAME_MAX, CookwareForm.cleanName("x".repeat(100)).length)
    }

    @Test
    fun anEmptyWeightInOuncesIsKeptInGrams() {
        val tare = assertNotNull(AmountFieldState("43,74").grams(DisplayUnit.OZ))
        assertEquals(43.74 * Units.GRAMS_PER_OUNCE, tare, 1e-9)
        assertTrue(CookwareForm(null, "Big red pot", tare).canSave)
    }
}
