package com.nutritrack.shared.label

import com.nutritrack.shared.barcode.UserProductService
import com.nutritrack.shared.label.LabelField.CARBS
import com.nutritrack.shared.label.LabelField.FAT
import com.nutritrack.shared.label.LabelField.KCAL
import com.nutritrack.shared.label.LabelField.PROTEIN
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** "Add from label" in the user's language: label order, the default basis, servings as printed. */
class LabelLayoutTest {
    @Test
    fun usLabelOrderAndPerServing() {
        for (tag in listOf("en", "en-US", "EN")) {
            assertEquals(listOf(KCAL, FAT, CARBS, PROTEIN), LabelLayout.order(tag))
            assertEquals(UserProductService.Basis.PER_SERVING, LabelLayout.defaultBasis(tag))
        }
    }

    @Test
    fun russianLabelOrderAndPer100Grams() {
        for (tag in listOf("ru", "ru-RU")) {
            assertEquals(listOf(PROTEIN, FAT, CARBS, KCAL), LabelLayout.order(tag))
            assertEquals(UserProductService.Basis.PER_100, LabelLayout.defaultBasis(tag))
        }
    }

    @Test
    fun servingsAsPrintedOnUsAndRussianLabels() {
        assertEquals(40.0, ServingInput.parse("1/4 cup (40g)")?.size)
        assertEquals(ServingInput.Serving(236.6, "ml", "8 fl oz"), ServingInput.parse("8 fl oz"))
        assertEquals(ServingInput.Serving(30.0, "g", "30 g"), ServingInput.parse("30 g"))
        assertEquals(ServingInput.Serving(28.5, "g", "28,5 г"), ServingInput.parse("28,5 г"))
        assertEquals(ServingInput.Serving(240.0, "ml", "1 стакан (240 мл)"), ServingInput.parse("1 стакан (240 мл)"))
        assertEquals(ServingInput.Serving(25.0, "g", "1 батончик 25 грамм"), ServingInput.parse("1 батончик 25 грамм"))
        assertNull(ServingInput.parse("1 стакан"))
    }

    @Test
    fun theMismatchWarningStartsAboveFifteenPercentOrTwentyKcal() {
        // The example of the UX text: 104 kcal from the macros, 120 on the label. 16 kcal is within the 20 kcal
        // minimum, so this one is not warned about; 99 is.
        assertTrue(AtwaterCheck.check(120.0, 6.0, 4.0, 11.0).passed) // 24 + 44 + 36 = 104
        assertTrue(AtwaterCheck.check(120.0, 0.0, 0.0, 25.0).passed) // 100: exactly 20 off
        assertFalse(AtwaterCheck.check(120.0, 0.0, 0.0, 24.75).passed) // 99
        // Above 133 kcal the 15 % is the larger margin: 400 kcal may be 340 to 460.
        assertTrue(AtwaterCheck.check(400.0, 0.0, 0.0, 85.0).passed) // 340
        assertFalse(AtwaterCheck.check(400.0, 0.0, 0.0, 84.75).passed) // 339
        assertTrue(AtwaterCheck.check(400.0, 0.0, 0.0, 115.0).passed) // 460
        assertFalse(AtwaterCheck.check(400.0, 0.0, 0.0, 115.25).passed) // 461
    }
}
