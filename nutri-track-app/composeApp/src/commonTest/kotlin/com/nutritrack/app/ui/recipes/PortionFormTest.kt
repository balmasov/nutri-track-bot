package com.nutritrack.app.ui.recipes

import com.nutritrack.shared.diary.model.Meal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** The portion sheet of a recipe: cooked grams, a part of the pot, "as raw" grams. The pot: 900 g raw, 1,800 g cooked. */
class PortionFormTest {
    private val form = PortionForm(RecipeFixtures.ready())

    @Test
    fun cookedGramsAreLoggedAsTyped() {
        val portion = assertNotNull(form.portion(PortionInput.COOKED, 250.0, null))
        assertEquals(250.0, portion.cookedGrams)
        assertNull(portion.rawGrams)
        // 250 g of 1,800 g: that share of the pot's 1,758 kcal.
        val values = form.nutrients(portion, Meal.LUNCH)
        assertEquals(1758.0 * 250.0 / 1800.0, assertNotNull(values.kcal), 1e-9)
        assertEquals(170.1 * 250.0 / 1800.0, assertNotNull(values.protein), 1e-9)
    }

    @Test
    fun aPartOfThePotIsThatShareOfItsCookedWeight() {
        assertEquals(900.0, assertNotNull(form.portion(PortionInput.PART, null, PotPart.HALF.fraction)).cookedGrams, 1e-9)
        assertEquals(600.0, assertNotNull(form.portion(PortionInput.PART, null, PotPart.THIRD.fraction)).cookedGrams, 1e-9)
        val quarter = assertNotNull(form.portion(PortionInput.PART, null, PotPart.QUARTER.fraction))
        assertEquals(450.0, quarter.cookedGrams, 1e-9)
        assertEquals(1758.0 / 4, assertNotNull(form.nutrients(quarter, Meal.DINNER).kcal), 1e-9)
        // Any other part: a fifth.
        assertEquals(360.0, assertNotNull(form.portion(PortionInput.PART, null, 0.2)).cookedGrams, 1e-9)
        // A weight typed in another mode plays no part.
        assertEquals(900.0, assertNotNull(form.portion(PortionInput.PART, 250.0, 0.5)).cookedGrams, 1e-9)
    }

    @Test
    fun rawGramsAreTheSameShareOfThePot() {
        // 90 g of the 900 g that went in is a tenth of the pot: 180 g cooked.
        val portion = assertNotNull(form.portion(PortionInput.RAW, 90.0, null))
        assertEquals(180.0, portion.cookedGrams, 1e-9)
        assertEquals(90.0, portion.rawGrams)
        assertEquals(175.8, assertNotNull(form.nutrients(portion, Meal.LUNCH).kcal), 1e-9)
    }

    @Test
    fun aPartIsMoreThanNothingAndAtMostTheWholePot() {
        assertNull(form.portion(PortionInput.PART, null, null))
        assertNull(form.portion(PortionInput.PART, null, 0.0))
        assertNull(form.portion(PortionInput.PART, null, 1.5))
        assertEquals(1800.0, assertNotNull(form.portion(PortionInput.PART, null, 1.0)).cookedGrams, 1e-9)
    }

    @Test
    fun withoutAnAmountThereIsNoPortion() {
        assertNull(form.portion(PortionInput.COOKED, null, null))
        // "0" while "0.5" is being typed.
        assertNull(form.portion(PortionInput.COOKED, 0.0, null))
        assertNull(form.portion(PortionInput.RAW, 0.0, null))
        assertNull(form.portion(PortionInput.RAW, null, 0.5))
    }

    @Test
    fun asRawIsOfferedOnlyWhenThePotHasARawWeight() {
        assertEquals(PortionInput.entries, form.inputs)
        val noRaw = PortionForm(RecipeFixtures.ready(rawTotal = null))
        assertEquals(listOf(PortionInput.COOKED, PortionInput.PART), noRaw.inputs)
        assertNull(noRaw.portion(PortionInput.RAW, 90.0, null))
        assertNotNull(noRaw.portion(PortionInput.COOKED, 90.0, null))
    }

    @Test
    fun aWeightOnlyRecipeHasNoPortions() {
        val weightOnly = PortionForm(RecipeFixtures.ready(weightOnly = true))
        assertNull(weightOnly.portion(PortionInput.COOKED, 100.0, null))
        assertNull(weightOnly.portion(PortionInput.PART, null, 0.5))
        assertNull(weightOnly.portion(PortionInput.RAW, 100.0, null))
    }

    @Test
    fun aPartIsTypedAsAFractionOrADecimal() {
        assertEquals(0.2, assertNotNull(PortionForm.parsePart("1/5")), 1e-9)
        assertEquals(2.0 / 3, assertNotNull(PortionForm.parsePart("2/3")), 1e-9)
        assertEquals(0.25, PortionForm.parsePart("0.25"))
        assertEquals(0.25, PortionForm.parsePart("0,25"))
        assertEquals(0.25, PortionForm.parsePart(" 1 / 4 "))
        assertEquals(1.0, PortionForm.parsePart("1"))
    }

    @Test
    fun whatIsNotAPartOfOnePotIsRefused() {
        for (text in listOf("", "0", "0/5", "3/2", "2", "1/0", "1/", "/2", "1/2/3", "half")) {
            assertNull(PortionForm.parsePart(text), "\"$text\"")
        }
    }

    @Test
    fun thePartFieldKeepsDigitsSeparatorsAndOneSlash() {
        assertEquals("1/5", PortionForm.sanitizePart("1/5 of it"))
        assertEquals("0,25", PortionForm.sanitizePart("a0,2.5"))
        assertEquals("1/5", PortionForm.sanitizePart("1/5/7"))
        assertEquals("2/", PortionForm.sanitizePart("2/"))
    }
}
