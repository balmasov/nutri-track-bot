package com.nutritrack.app.ui.addfood

import com.nutritrack.app.ui.components.UnitAmountState
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.LastAmount
import com.nutritrack.shared.diary.model.Units
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.food.product.Product
import com.nutritrack.shared.food.product.ProductRef
import kotlin.math.roundToLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * The amount sheet's units: g, oz, the label serving and the package. Changing the unit keeps the amount exactly:
 * the stage 1 sheet turned 300 g → oz → g into 299.9 g, because it read back the rounded ounces.
 */
class AmountUnitTest {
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
        var scale = 1L
        repeat(digits) { scale *= 10 }
        val scaled = (value * scale).roundToLong()
        val fraction = (scaled % scale).toString().padStart(digits, '0').trimEnd('0')
        return if (fraction.isEmpty()) "${scaled / scale}" else "${scaled / scale}.$fraction"
    }

    private fun field(grams: Double?, unit: AmountUnit) = UnitAmountState(grams, unit, ::shown) { a, u -> u.toGrams(a) }

    private fun granola(serving: Double? = 40.0, packageSize: Double? = 425.0) = Product(
        ProductRef.food(100), "Granola", null, FoodSource.FDC_BRANDED, 4, PrepState.AS_SOLD, "g",
        Nutrients(450.0, 10.0, 15.0, 65.0),
        serving?.let { Product.LabelServing(it, "g", "1/2 cup (40g)", Nutrients(170.0, 4.0, 6.0, 26.0)) },
        packageSize,
    )

    /** FDC Branded maple syrup (issue #32): per 100 ml, a 60 ml label serving, no weight on the label. */
    private fun maple(servingGrams: Double? = null) = Product(
        ProductRef.food(165457), "Maple syrup", "Butternut Mountain Farm", FoodSource.FDC_BRANDED, 3, PrepState.AS_SOLD, "ml",
        Nutrients(350.0, 0.0, 0.0, 88.33), Product.LabelServing(60.0, "ml", "4 Tbsp", Nutrients(210.0, 0.0, 0.0, 53.0)),
        946.0, servingGrams,
    )

    @Test
    fun gramsToOuncesAndBackIsTheSameWeight() {
        val field = field(300.0, g)
        field.changeUnit(oz)
        assertEquals("10.58", field.amount.text)
        assertEquals(300.0, field.grams)
        field.changeUnit(g)
        assertEquals("300", field.amount.text) // was 299.9 g in stage 1
        assertEquals(300.0, field.choice()?.grams)
    }

    @Test
    fun servingsCountLabelServingsAndAreLoggedAsServings() {
        val field = field(40.0, AmountUnit.Serving(40.0))
        assertEquals("1", field.amount.text)
        assertEquals(AmountChoice(40.0, 1.0), field.choice())
        field.amount.updateText("1.5")
        assertEquals(AmountChoice(60.0, 1.5), field.choice())
        field.changeUnit(g)
        assertEquals("60", field.amount.text)
        assertNull(field.choice()?.servings) // grams are logged per 100 g
    }

    @Test
    fun aPackageIsItsWeight() {
        val field = field(100.0, g)
        field.changeUnit(AmountUnit.Package(425.0))
        assertEquals("0.24", field.amount.text)
        assertEquals(100.0, field.grams) // the shown 0.24 is rounded, the weight is not
        field.amount.updateText("1")
        assertEquals(AmountChoice(425.0, null), field.choice())
    }

    @Test
    fun noAmountOrZeroIsNothingToLog() {
        val field = field(null, g)
        assertNull(field.choice())
        field.amount.updateText("0")
        assertNull(field.choice())
    }

    @Test
    fun theUnitsAreGramsOuncesAndWhatTheLabelGives() {
        assertEquals(listOf(g, oz, AmountUnit.Serving(40.0), AmountUnit.Package(425.0)), AmountUnit.of(granola()))
        assertEquals(listOf(g, oz), AmountUnit.of(granola(serving = null, packageSize = null)))
        assertEquals(listOf(g, oz), AmountUnit.of(null))
    }

    @Test
    fun aLabelProductOpensOnOneServingWhateverWasLoggedLast() {
        // The maple syrup bug (issue #32): the first scan opened on 1 serving, the same product opened again from
        // Recent or the search opened on "60 g", because the last amount came first and carried no unit.
        val usual = AmountUnit.Serving(60.0) to 60.0
        assertEquals(usual, AmountUnit.initial(maple(), Opening.Usual, null, DisplayUnit.G))
        assertEquals(usual, AmountUnit.initial(maple(), Opening.Usual, LastAmount(60.0, 1.0, "ml"), DisplayUnit.G))
        assertEquals(usual, AmountUnit.initial(maple(), Opening.Usual, LastAmount(45.0, null, "ml"), DisplayUnit.OZ))
        assertEquals(AmountUnit.Serving(40.0) to 40.0, AmountUnit.initial(granola(), Opening.Usual, LastAmount(60.0, null), DisplayUnit.OZ))
    }

    @Test
    fun recentOpensOnWhatWasLogged() {
        assertEquals(AmountUnit.Serving(60.0) to 60.0, AmountUnit.initial(maple(), Opening.Logged(60.0, 1.0), null, DisplayUnit.G))
        assertEquals(AmountUnit.Serving(60.0) to 90.0, AmountUnit.initial(maple(), Opening.Logged(90.0, 1.5), null, DisplayUnit.G))
        assertEquals(AmountUnit.Volume to 45.0, AmountUnit.initial(maple(), Opening.Logged(45.0, null), null, DisplayUnit.G))
        assertEquals(oz to 60.0, AmountUnit.initial(granola(), Opening.Logged(60.0, null), null, DisplayUnit.OZ))
        // Before the product is loaded, the logged weight; then the rule above.
        assertEquals(g to 60.0, AmountUnit.initial(null, Opening.Logged(60.0, 1.0), null, DisplayUnit.G))
    }

    @Test
    fun withoutAServingTheLastAmountElse100Grams() {
        val plain = granola(serving = null)
        assertEquals(oz to 75.0, AmountUnit.initial(plain, Opening.Usual, LastAmount(75.0, null), DisplayUnit.OZ))
        assertEquals(g to 100.0, AmountUnit.initial(plain, Opening.Usual, null, DisplayUnit.G))
        assertEquals(oz to 100.0, AmountUnit.initial(plain, Opening.Usual, null, DisplayUnit.OZ)) // 3.53 oz
    }

    @Test
    fun aTypedWeightOpensOnThatWeightWhenTheProductCanBeWeighed() {
        assertEquals(oz to 141.75, AmountUnit.initial(granola(), Opening.Typed(141.75, DisplayUnit.OZ), null, DisplayUnit.G))
        // Maple syrup has no weight: "maple syrup 60g" opens as usual, on 1 serving.
        assertEquals(AmountUnit.Serving(60.0) to 60.0, AmountUnit.initial(maple(), Opening.Typed(60.0, DisplayUnit.G), null, DisplayUnit.G))
        // With the weight of its serving (80 g = 60 ml), 40 g are 30 ml.
        val weighed = AmountUnit.Weight(DisplayUnit.G, 80.0 / 60.0)
        assertEquals(weighed to 30.0, AmountUnit.initial(maple(80.0), Opening.Typed(40.0, DisplayUnit.G), null, DisplayUnit.G))
    }

    @Test
    fun aVolumeOffersMillilitresAndGramsOnlyWithItsWeight() {
        assertEquals(listOf(AmountUnit.Volume, AmountUnit.Serving(60.0), AmountUnit.Package(946.0)), AmountUnit.of(maple()))
        val perMl = 80.0 / 60.0
        assertEquals(
            listOf(AmountUnit.Volume, AmountUnit.Weight(DisplayUnit.G, perMl), AmountUnit.Weight(DisplayUnit.OZ, perMl),
                AmountUnit.Serving(60.0), AmountUnit.Package(946.0)),
            AmountUnit.of(maple(80.0)),
        )
    }

    @Test
    fun gramsOfAVolumeAreTheMillilitresOfItsServingWeight() {
        val field = field(60.0, AmountUnit.Serving(60.0))
        assertEquals(AmountChoice(60.0, 1.0, weightGrams = null), field.choice(maple()))
        field.changeUnit(AmountUnit.Weight(DisplayUnit.G, 80.0 / 60.0))
        assertEquals("80", field.amount.text) // one serving weighs 80 g
        field.amount.updateText("40")
        val half = assertNotNull(field.choice(maple(80.0)))
        assertEquals(30.0, half.grams, 1e-9) // logged as 30 ml
        assertEquals(40.0, assertNotNull(half.weightGrams), 1e-9) // a recipe adds 40 g
    }

    @Test
    fun unitsSurviveAsText() {
        for (unit in listOf(g, oz, AmountUnit.Serving(28.5), AmountUnit.Package(425.0), AmountUnit.Volume, AmountUnit.Weight(DisplayUnit.OZ, 1.25),
            AmountUnit.Portion(158.0, "1 cup, cooked: 2:1"))) {
            assertEquals(unit, AmountUnit.decode(unit.encode()))
        }
    }

    @Test
    fun servingsUseTheLabelValues() {
        val target = LoadedTarget(granola(), null)
        val oneServing = assertNotNull(target.preview(40.0, com.nutritrack.shared.diary.model.Meal.LUNCH, servings = 1.0))
        assertEquals(170.0, oneServing.kcal) // the label's own 170, not 450 × 0.4
        val byWeight = assertNotNull(target.preview(40.0, com.nutritrack.shared.diary.model.Meal.LUNCH))
        assertEquals(180.0, assertNotNull(byWeight.kcal), 0.01)
    }

    @Test
    fun theServingLineShowsTheLabelsWordsOnlyWhenTheySayMoreThanTheWeight() {
        assertEquals("1/4 cup (40g)", servingDescription("1/4 cup (40g)"))
        assertEquals("1 стакан (240 мл)", servingDescription(" 1 стакан (240 мл) "))
        assertNull(servingDescription("30 g"))
        assertNull(servingDescription("28,5 г"))
        assertNull(servingDescription("100 грамм"))
        assertNull(servingDescription("240ml"))
        assertNull(servingDescription(""))
        assertNull(servingDescription(null))
    }

    /** Parboiled rice with its USDA household portions (UX 8.3: "cup, tbsp where the food data has them"). */
    private fun rice() = Product(
        ProductRef.food(434125), "Rice, white, long-grain, parboiled, enriched, cooked", null, FoodSource.FDC_SR_LEGACY, 4,
        PrepState.COOKED, "g", Nutrients(123.0, 2.91, 0.37, 26.05), null, null,
        portions = listOf(Product.HouseholdPortion("1 cup", 158.0), Product.HouseholdPortion("1 tbsp", 9.9)),
    )

    @Test
    fun householdPortionsComeAfterTheWeightsAndCountAsTheirGrams() {
        assertEquals(
            listOf(g, oz, AmountUnit.Portion(158.0, "1 cup"), AmountUnit.Portion(9.9, "1 tbsp")),
            AmountUnit.of(rice()),
        )
        assertEquals(listOf(g, oz, AmountUnit.Serving(40.0), AmountUnit.Package(425.0)), AmountUnit.of(granola())) // none on a label

        val field = field(100.0, g)
        field.changeUnit(AmountUnit.Portion(158.0, "1 cup"))
        assertEquals("0.63", field.amount.text)
        field.amount.updateText("1.5")
        assertEquals(AmountChoice(237.0, null), field.choice()) // stored as grams, not as servings
        field.changeUnit(g)
        assertEquals("237", field.amount.text)
        // A portion does not change the opening rule: grams, 100 g for a food never logged.
        assertEquals(g to 100.0, AmountUnit.initial(rice(), Opening.Usual, null, DisplayUnit.G))
    }
}
