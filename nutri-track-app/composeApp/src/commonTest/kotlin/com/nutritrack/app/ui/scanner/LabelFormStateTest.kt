package com.nutritrack.app.ui.scanner

import com.nutritrack.shared.barcode.UserProductService.Basis
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.food.product.Product
import com.nutritrack.shared.food.product.ProductRef
import com.nutritrack.shared.label.LabelField
import com.nutritrack.shared.label.LabelInput
import com.nutritrack.shared.label.ServingInput
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** "Add from label": label order and basis per language, what makes it savable, the non-blocking warning. */
class LabelFormStateTest {
    private fun LabelFormState.type(kcal: String, fat: String, carbs: String, protein: String) {
        field(LabelField.KCAL).updateText(kcal)
        field(LabelField.FAT).updateText(fat)
        field(LabelField.CARBS).updateText(carbs)
        field(LabelField.PROTEIN).updateText(protein)
    }

    @Test
    fun englishIsUsLabelOrderPerServing() {
        val form = LabelFormState("12345678905", "en")
        assertEquals(listOf(LabelField.KCAL, LabelField.FAT, LabelField.CARBS, LabelField.PROTEIN), form.order)
        assertEquals(Basis.PER_SERVING, form.basis)
    }

    @Test
    fun russianIsRussianLabelOrderPer100Grams() {
        val form = LabelFormState("4600000000003", "ru")
        assertEquals(listOf(LabelField.PROTEIN, LabelField.FAT, LabelField.CARBS, LabelField.KCAL), form.order)
        assertEquals(Basis.PER_100, form.basis)
    }

    @Test
    fun savableOnlyWithNameServingAndAllFourValues() {
        val form = LabelFormState("12345678905", "en")
        assertNull(form.product())
        form.name = "  Trail mix "
        form.servingText = "1/4 cup (40g)"
        form.type("200", "12", "18", "6")
        val product = assertNotNull(form.product())
        assertEquals("Trail mix", product.name)
        assertEquals(ServingInput.Serving(40.0, "g", "1/4 cup (40g)"), product.serving)
        assertEquals(LabelInput.Values(200.0, 12.0, 18.0, 6.0), product.values)
        assertEquals(Basis.PER_SERVING, product.basis)
        assertEquals("12345678905", product.gtin)

        form.field(LabelField.PROTEIN).updateText("")
        assertNull(form.product())
        form.field(LabelField.PROTEIN).updateText("6,5") // a decimal comma
        assertEquals(6.5, form.product()?.values?.protein)
        form.name = " "
        assertNull(form.product())
    }

    @Test
    fun aServingWithoutGramsIsAnError() {
        val form = LabelFormState("12345678905", "en")
        assertFalse(form.servingError)
        form.servingText = "1 cup"
        assertTrue(form.servingError)
        assertNull(form.serving)
        form.servingText = "8 fl oz"
        assertFalse(form.servingError)
        assertEquals("ml", form.serving?.unit)
    }

    @Test
    fun perHundredGramsWithoutAServingIsSavedWithoutOne() {
        val form = LabelFormState("4600000000003", "ru")
        form.name = "Творог 5%"
        form.type("121", "5", "3", "16")
        val product = assertNotNull(form.product())
        assertNull(product.serving) // no made-up serving: Russian labels often print none
        assertFalse(form.servingError)
        form.basis = Basis.PER_SERVING
        assertNull(form.product()) // per serving needs the serving
        form.basis = Basis.PER_100
        form.servingText = "1 стакан"
        assertNull(form.product()) // a serving typed without an amount is fixed first, not dropped
    }

    @Test
    fun theMismatchWarningNeverBlocksSaving() {
        val form = LabelFormState("12345678905", "en")
        form.name = "Cookies"
        form.servingText = "30 g"
        form.type("23", "8", "37", "3") // a dropped digit: 232 from the macros
        val mismatch = assertNotNull(form.mismatch)
        assertEquals(232.0, mismatch.computedKcal)
        assertEquals(23.0, mismatch.statedKcal)
        assertNotNull(form.product())
        form.field(LabelField.KCAL).updateText("230")
        assertNull(form.mismatch)
    }

    @Test
    fun noWarningBeforeAllFourValuesAreThere() {
        val form = LabelFormState("12345678905", "en")
        form.field(LabelField.KCAL).updateText("500")
        assertNull(form.check)
        assertNull(form.mismatch)
    }

    @Test
    fun aProductToCorrectStartsWithItsNameServingAndValuesPer100Grams() {
        val wrong = Product(
            ProductRef.off("3017620422003"), "Hazelnut spread", "Brand", FoodSource.OFF, 2, PrepState.AS_SOLD,
            "g", Nutrients(1200.0, 6.3, 30.9, null), Product.LabelServing(15.0, "g", "1 tbsp (15 g)", Nutrients.EMPTY), null,
        )
        val form = LabelFormState("3017620422003", "en", wrong) { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }
        assertEquals("Brand Hazelnut spread", form.name)
        assertEquals("1 tbsp (15 g)", form.servingText)
        assertEquals(Basis.PER_100, form.basis)
        assertEquals("1200", form.field(LabelField.KCAL).text)
        assertEquals("6.3", form.field(LabelField.PROTEIN).text)
        assertEquals("", form.field(LabelField.CARBS).text) // unknown stays empty, never 0
    }

    @Test
    fun aProductOfTheUsersStartsPerServingWithTheValuesAsTyped() {
        val mine = Product(
            ProductRef.food(1_000_000_000_000L), "Trail mix", null, FoodSource.USER, 1, PrepState.AS_SOLD, "g",
            Nutrients(500.0, 30.0, 45.0, 15.0), Product.LabelServing(40.0, "g", "1/4 cup (40g)", Nutrients(200.0, 12.0, 18.0, 6.0)),
            null,
        )
        val number: (Double) -> String = { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }
        val form = LabelFormState("12345678905", "en", mine, asTyped = true, number = number)
        assertEquals(Basis.PER_SERVING, form.basis)
        assertEquals("200", form.field(LabelField.KCAL).text)
        assertEquals("12", form.field(LabelField.PROTEIN).text)
        assertEquals("1/4 cup (40g)", form.servingText)
        // Without a label serving: per 100 g, as before.
        val noServing = LabelFormState("12345678905", "en", mine.copy(serving = null), asTyped = true, number = number)
        assertEquals(Basis.PER_100, noServing.basis)
        assertEquals("500", noServing.field(LabelField.KCAL).text)
    }
}
