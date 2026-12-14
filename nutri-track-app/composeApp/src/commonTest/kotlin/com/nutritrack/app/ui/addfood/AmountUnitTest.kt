package com.nutritrack.app.ui.addfood

import com.nutritrack.app.ui.components.UnitAmountState
import com.nutritrack.shared.diary.model.DisplayUnit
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
            is AmountUnit.Weight -> Units.fromGrams(grams, unit.unit) to if (unit.unit == DisplayUnit.OZ) 2 else 1
            is AmountUnit.Serving -> grams / unit.grams to 2
            is AmountUnit.Package -> grams / unit.grams to 2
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
    fun theSheetOpensOnTheLastAmountElseOneServingElse100Grams() {
        assertEquals(oz to 60.0, AmountUnit.initial(granola(), 60.0, DisplayUnit.OZ))
        assertEquals(AmountUnit.Serving(40.0) to 40.0, AmountUnit.initial(granola(), null, DisplayUnit.G))
        assertEquals(g to 100.0, AmountUnit.initial(granola(serving = null), null, DisplayUnit.G))
    }

    @Test
    fun unitsSurviveAsText() {
        for (unit in listOf(g, oz, AmountUnit.Serving(28.5), AmountUnit.Package(425.0))) {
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
}
