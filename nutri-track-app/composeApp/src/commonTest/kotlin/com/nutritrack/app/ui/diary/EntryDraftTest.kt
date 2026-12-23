package com.nutritrack.app.ui.diary

import androidx.compose.runtime.derivedStateOf
import com.nutritrack.app.ui.addfood.AmountTarget
import com.nutritrack.app.ui.addfood.AmountUnit
import com.nutritrack.app.ui.addfood.LoadedTarget
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.diary.DiaryService.EntryEdit
import com.nutritrack.shared.diary.model.DiaryEntry
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.LastAmount
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.diary.model.Units
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.food.product.Product
import com.nutritrack.shared.food.product.ProductRef
import com.nutritrack.shared.food.rawcooked.WeighedAs
import kotlinx.datetime.LocalDate
import kotlin.math.roundToLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * What the edit sheet of a diary entry sends to the diary (S5-03 part 1): only what the user changed, the amount in
 * the unit it was typed in, another food with the grams kept, and values typed by hand only when they were typed.
 */
class EntryDraftTest {
    private val g = AmountUnit.Weight(DisplayUnit.G)
    private val oz = AmountUnit.Weight(DisplayUnit.OZ)

    /** As the sheet writes the field: grams with 1 decimal, ounces and counts with 2, no trailing zeros. */
    private fun shown(grams: Double?, unit: AmountUnit): String {
        if (grams == null) return ""
        val (value, digits) = when (unit) {
            is AmountUnit.Weight -> Units.fromGrams(grams * unit.gramsPerBasis, unit.unit) to if (unit.unit == DisplayUnit.OZ) 2 else 1
            AmountUnit.Volume -> grams to 1
            is AmountUnit.Serving -> grams / unit.grams to 2
            is AmountUnit.Package -> grams / unit.grams to 2
            is AmountUnit.Portion -> grams / unit.grams to 2
        }
        return number(value, digits)
    }

    private fun number(value: Double, digits: Int): String {
        var scale = 1L
        repeat(digits) { scale *= 10 }
        val scaled = (value * scale).roundToLong()
        val fraction = (scaled % scale).toString().padStart(digits, '0').trimEnd('0')
        return if (fraction.isEmpty()) "${scaled / scale}" else "${scaled / scale}.$fraction"
    }

    /** As the sheet writes calories and macros: one decimal. */
    private fun value(value: Double?): String = if (value == null) "" else number(value, 1)

    private val rice = Product(
        ProductRef.food(2), "Rice, cooked", null, FoodSource.FDC_SR_LEGACY, 1, PrepState.COOKED, "g",
        Nutrients(130.0, 2.7, 0.3, 28.2), null, null,
    )
    private val granola = Product(
        ProductRef.food(100), "Granola", "Nature Valley", FoodSource.FDC_BRANDED, 4, PrepState.AS_SOLD, "g",
        Nutrients(471.0, 9.8, 17.6, 68.6), Product.LabelServing(51.0, "g", "2 BARS", Nutrients(230.0, 5.0, 9.0, 34.0)), 253.0,
    )
    private val maple = Product(
        ProductRef.food(165457), "Maple syrup", null, FoodSource.FDC_BRANDED, 3, PrepState.AS_SOLD, "ml",
        Nutrients(350.0, 0.0, 0.0, 88.33), Product.LabelServing(60.0, "ml", "4 Tbsp", Nutrients(210.0, 0.0, 0.0, 53.0)), 946.0,
    )

    private fun entry(
        foodId: Long? = 2, grams: Double? = 150.0, servings: Double? = null, kcal: Double? = 195.0, unit: String = Units.G,
        edited: Boolean = false,
    ) = DiaryEntry(
        7, LocalDate(2026, 12, 2), Meal.LUNCH, foodId, null, null, "Rice, cooked", grams, kcal, 4.0, 0.5, 42.0, "fdc_sr_legacy", 3,
        Instant.parse("2026-12-02T17:00:00Z"), null, servings, null, unit, "11111111-2222-4333-8444-555555555555", null, edited,
    )

    private fun draft(entry: DiaryEntry, loaded: LoadedTarget?, unit: DisplayUnit = DisplayUnit.G) =
        EntryDraft(entry, unit, ::shown, ::value).also { d -> loaded?.let(d::unitsOf) }

    @Test
    fun nothingTouchedIsNothingToSave() {
        val loaded = LoadedTarget(rice, null)
        val d = draft(entry(), loaded)
        assertEquals("150", d.amount.amount.text)
        assertEquals(g, d.amount.unit)
        assertEquals(EntryEdit(), d.edit(loaded, weighShown = false))
        assertFalse(d.amountTyped)
        assertFalse(d.valuesTyped)
    }

    @Test
    fun aTypedAmountAndAnotherMeal() {
        val loaded = LoadedTarget(rice, null)
        val d = draft(entry(), loaded)
        d.amount.amount.updateText("200")
        d.meal = Meal.DINNER
        assertEquals(EntryEdit(meal = Meal.DINNER, amount = EntryEdit.Amount(200.0)), d.edit(loaded, false))
        // The amount in ounces is stored in grams.
        d.amount.changeUnit(oz)
        d.amount.amount.updateText("5")
        assertEquals(141.7, assertNotNull(d.edit(loaded, false)?.amount).grams, 0.05)
        // Not a number: there is nothing that can be saved, and the sheet's Save is off.
        d.amount.amount.updateText("")
        assertNull(d.edit(loaded, false))
        d.amount.amount.updateText("0")
        assertNull(d.edit(loaded, false))
    }

    @Test
    fun anEntryInOuncesOpensInOunces() {
        val loaded = LoadedTarget(rice, null)
        val d = draft(entry(grams = 141.7), loaded, DisplayUnit.OZ)
        assertEquals(oz, d.amount.unit)
        assertEquals("5", d.amount.amount.text)
        // Untouched, the amount is exactly what was logged: nothing to save.
        assertEquals(EntryEdit(), d.edit(loaded, false))
    }

    @Test
    fun servingsOpenAsServingsAndAreSavedAsServings() {
        val loaded = LoadedTarget(granola, null)
        val d = draft(entry(foodId = 100, grams = 76.5, servings = 1.5, kcal = 345.0), loaded)
        assertEquals(AmountUnit.Serving(51.0), d.amount.unit)
        assertEquals("1.5", d.amount.amount.text)
        assertEquals(EntryEdit(), d.edit(loaded, false))
        d.amount.amount.updateText("2")
        assertEquals(EntryEdit(amount = EntryEdit.Amount(102.0, servings = 2.0)), d.edit(loaded, false))
        // The same amount in grams: no servings any more.
        d.amount.changeUnit(g)
        assertEquals("102", d.amount.amount.text)
        assertEquals(EntryEdit(amount = EntryEdit.Amount(102.0, servings = null)), d.edit(loaded, false))
        // The units the food has are all there: g, oz, serving, package.
        assertEquals(listOf(g, oz, AmountUnit.Serving(51.0), AmountUnit.Package(253.0)), AmountUnit.of(granola))
    }

    @Test
    fun aVolumeStaysMillilitres() {
        val loaded = LoadedTarget(maple, null)
        val d = draft(entry(foodId = 165457, grams = 60.0, unit = Units.ML, kcal = 210.0), loaded)
        assertEquals(AmountUnit.Volume, d.amount.unit)
        assertEquals("60", d.amount.amount.text)
        assertEquals(EntryEdit(), d.edit(loaded, false))
    }

    @Test
    fun whatWasTypedBeforeTheFoodArrivedStays() {
        val d = draft(entry(foodId = 100, grams = 76.5, servings = 1.5), null)
        d.amount.amount.updateText("90")
        val loaded = LoadedTarget(granola, null)
        d.unitsOf(loaded)
        assertEquals(g, d.amount.unit)
        assertEquals(EntryEdit(amount = EntryEdit.Amount(90.0)), d.edit(loaded, false))
    }

    @Test
    fun anotherFoodKeepsTheGramsAndTheMeal() {
        val own = LoadedTarget(rice, null)
        val d = draft(entry(), own)
        d.amount.amount.updateText("180")
        d.meal = Meal.DINNER
        d.choose(AmountTarget.Food(ProductRef.food(100), "Granola"), null)
        assertTrue(d.newFood)
        // Until the food is loaded, what is on the sheet is the old food's: the sheet waits for it.
        val loaded = LoadedTarget(granola, null, LastAmount(51.0, 1.0))
        d.unitsOf(loaded)
        // The grams, not the granola's usual serving.
        assertEquals(g, d.amount.unit)
        assertEquals("180", d.amount.amount.text)
        assertEquals(
            EntryEdit(meal = Meal.DINNER, amount = EntryEdit.Amount(180.0), food = ProductRef.food(100)),
            d.edit(loaded, false),
        )
        // A factor saved on the sheet loads the food again: what is typed since stays.
        d.amount.amount.updateText("200")
        d.unitsOf(LoadedTarget(granola, null))
        assertEquals("200", d.amount.amount.text)
    }

    @Test
    fun aRecipeInItsPlaceAndTheStateTheRowWasWeighedIn() {
        val d = draft(entry(), LoadedTarget(rice, null))
        d.choose(AmountTarget.Recipe(9, "Rice pot"), null)
        val pot = LoadedTarget(null, null)
        d.unitsOf(pot)
        assertEquals(EntryEdit(amount = EntryEdit.Amount(150.0), recipeId = 9), d.edit(pot, false))
        // A row of Recent that was weighed dry opens on dry, and that is sent only while the weigh part is shown.
        d.choose(AmountTarget.Food(ProductRef.food(1), "Rice, raw"), WeighedAs.RAW)
        val raw = LoadedTarget(rice.copy(ref = ProductRef.food(1)), null)
        d.unitsOf(raw)
        assertEquals(WeighedAs.RAW, d.edit(raw, weighShown = true)?.weighedAs)
        assertNull(d.edit(raw, weighShown = false)?.weighedAs)
    }

    @Test
    fun aQuickAddIsItsNumbersUntilAFoodIsChosenForIt() {
        val quick = entry(foodId = null, grams = null, kcal = 350.0).copy(description = DiaryService.QUICK_ADD_DESCRIPTION)
        val nothing = LoadedTarget(null, null)
        val d = draft(quick, nothing)
        assertTrue(d.typing, "its sheet is the four numbers")
        d.fill(quick.nutrients)
        assertEquals("350", d.kcal.text)
        assertEquals(EntryEdit(), d.edit(nothing, false))
        d.kcal.updateText("400")
        assertEquals(EntryEdit(values = Nutrients(400.0, 4.0, 0.5, 42.0)), d.edit(nothing, false))
        // A food for it: the amount the amount sheet would open on (1 label serving), and the typed numbers go.
        d.choose(AmountTarget.Food(ProductRef.food(100), "Granola"), null)
        val loaded = LoadedTarget(granola, null)
        d.unitsOf(loaded)
        assertFalse(d.typing)
        assertEquals(AmountUnit.Serving(51.0), d.amount.unit)
        assertEquals(EntryEdit(amount = EntryEdit.Amount(51.0, 1.0), food = ProductRef.food(100)), d.edit(loaded, false))
    }

    @Test
    fun valuesAreSentOnlyWhenTheyWereTyped() {
        val loaded = LoadedTarget(rice, null)
        val d = draft(entry(), loaded)
        assertFalse(d.typing)
        d.typing = true
        d.fill(Nutrients(195.04, 4.06, 0.46, 42.3))
        assertEquals(listOf("195", "4.1", "0.5", "42.3"), listOf(d.kcal.text, d.protein.text, d.fat.text, d.carbs.text))
        assertNull(d.values, "the fields only show the food's values")
        assertEquals(EntryEdit(), d.edit(loaded, false))
        // While nothing is typed there, they follow the amount.
        d.fill(Nutrients(260.0, 5.4, 0.6, 56.4))
        assertEquals("260", d.kcal.text)

        d.protein.updateText("6")
        assertTrue(d.valuesTyped)
        assertEquals(EntryEdit(values = Nutrients(260.0, 6.0, 0.6, 56.4)), d.edit(loaded, false))
        // Typed numbers are not overwritten by a later amount.
        d.fill(Nutrients(390.0, 8.1, 0.9, 84.6))
        assertEquals("6", d.protein.text)
        assertEquals("260", d.kcal.text)
        // A value that is not known is left empty; calories are needed.
        d.fat.updateText("")
        assertNull(d.values?.fat)
        assertTrue(d.valuesValid)
        d.kcal.updateText("")
        assertFalse(d.valuesValid)
    }

    /**
     * The sheet computes its edit while it draws, and draws again only when something it read has changed. Found on
     * the emulator: calories typed after "Edit calories and macros" did not reach the totals, because the edit had
     * been computed before the fields were filled and read nothing that changed afterwards.
     */
    @Test
    fun whatTheSheetReadBeforeTheFieldsWereFilledFollowsWhatIsTypedLater() {
        val loaded = LoadedTarget(rice, null)
        val d = draft(entry(), loaded)
        val edit = derivedStateOf { d.edit(loaded, false) }
        assertEquals(EntryEdit(), edit.value)
        d.typing = true
        assertEquals(EntryEdit(), edit.value)
        d.fill(Nutrients(195.0, 4.0, 0.5, 42.0))
        assertEquals(EntryEdit(), edit.value)
        d.kcal.updateText("300")
        assertEquals(EntryEdit(values = Nutrients(300.0, 4.0, 0.5, 42.0)), edit.value)
        d.resetValues()
        assertEquals(EntryEdit(reset = true), edit.value)

        // The same for the amount: another food's units arrive after the first drawing.
        val other = draft(entry(), null)
        val amount = derivedStateOf { other.amountTyped }
        assertFalse(amount.value)
        other.unitsOf(loaded)
        assertFalse(amount.value)
        other.amount.amount.updateText("70")
        assertTrue(amount.value)
    }

    @Test
    fun resetTakesTheTypedNumbersAway() {
        val loaded = LoadedTarget(rice, null)
        val d = draft(entry(kcal = 210.0, edited = true), loaded)
        d.typing = true
        d.fill(Nutrients(210.0, 4.0, 0.5, 42.0))
        d.kcal.updateText("250")
        assertEquals(250.0, d.edit(loaded, false)?.values?.kcal)
        d.resetValues()
        assertFalse(d.valuesTyped)
        assertEquals(EntryEdit(reset = true), d.edit(loaded, false))
        // The fields then show the food's values, and typing again counts again.
        d.fill(Nutrients(195.0, 4.0, 0.5, 42.0))
        assertEquals("195", d.kcal.text)
        d.kcal.updateText("200")
        assertEquals(EntryEdit(reset = true, values = Nutrients(200.0, 4.0, 0.5, 42.0)), d.edit(loaded, false))
    }
}
