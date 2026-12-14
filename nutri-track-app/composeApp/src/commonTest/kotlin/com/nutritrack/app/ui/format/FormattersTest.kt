package com.nutritrack.app.ui.format

import com.nutritrack.shared.diary.model.DisplayUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FormattersTest {
    private val en = Formatters(FormatConventions.EN, UnitSymbols(gram = "g", ounce = "oz", kcal = "kcal"))
    private val ru = Formatters(FormatConventions.RU, UnitSymbols(gram = "г", ounce = "унц.", kcal = "ккал"))

    @Test
    fun kcalIsAWholeGroupedNumber() {
        assertEquals("1,450", en.kcal(1450.4))
        assertEquals("1,450 kcal", en.kcalWithUnit(1450.4))
        assertEquals("1 450 ккал", ru.kcalWithUnit(1450.4))
    }

    @Test
    fun macrosHaveAtMostOneDecimal() {
        assertEquals("92.5", en.macro(92.46))
        assertEquals("92,5 г", ru.macroWithUnit(92.46))
        assertEquals("140 g", en.macroWithUnit(140.0))
    }

    @Test
    fun negativeNutrientsAreShownAsZero() {
        // USDA "carbohydrate by difference" of raw chicken breast with skin: -0.43 g.
        assertEquals("0", en.macro(-0.43))
        assertEquals("0 g", en.macroWithUnit(-0.43))
        assertEquals("0 г", ru.macroWithUnit(-12.0))
        assertEquals("0", en.kcal(-12.0))
        assertEquals("0 kcal", en.kcalWithUnit(-0.4))
        assertEquals("0.4", en.macro(0.4))
        assertEquals("– g", en.macroWithUnit(null))
    }

    @Test
    fun shownNutrientClampsOnlyValuesBelowZero() {
        assertEquals(0.0, shownNutrient(-0.43))
        assertEquals(0.0, shownNutrient(0.0))
        assertEquals(3.5, shownNutrient(3.5))
        assertEquals(null, shownNutrient(null))
        assertTrue(shownNutrient(Double.NaN)?.isNaN() == true)
    }

    @Test
    fun amountsAreShownInTheUsersUnit() {
        assertEquals("150 g", en.amountWithUnit(150.0, DisplayUnit.G))
        assertEquals("150 г", ru.amountWithUnit(150.0, DisplayUnit.G))
        assertEquals("62.5", en.amount(62.5, DisplayUnit.G))
        // 150 g / 28.3495 = 5.2911…
        assertEquals("5.29 oz", en.amountWithUnit(150.0, DisplayUnit.OZ))
        assertEquals("5,29 унц.", ru.amountWithUnit(150.0, DisplayUnit.OZ))
        assertEquals("1 oz", en.amountWithUnit(28.3495, DisplayUnit.OZ))
    }

    @Test
    fun numberAndUnitAreJoinedWithANoBreakSpace() {
        val text = en.withUnit("150", "g")
        assertEquals("150 g", text)
        assertFalse(text.contains(' '))
    }

    @Test
    fun unknownValuesStayADashWithTheUnit() {
        assertEquals("– kcal", en.kcalWithUnit(null))
        assertEquals("–", en.amount(null, DisplayUnit.OZ))
        assertEquals("– г", ru.macroWithUnit(null))
    }

    @Test
    fun inputTextHasNoGroupingAndIsEmptyWhenUnknown() {
        assertEquals("1500", en.amountForInput(1500.0, DisplayUnit.G))
        assertEquals("62,5", ru.amountForInput(62.5, DisplayUnit.G))
        assertEquals("5.29", en.amountForInput(150.0, DisplayUnit.OZ))
        assertEquals("", en.amountForInput(null, DisplayUnit.G))
    }

    @Test
    fun inputTextParsesBackToTheSameNumber() {
        assertEquals(62.5, AmountParser.parse(ru.amountForInput(62.5, DisplayUnit.G)))
        assertEquals(1500.0, AmountParser.parse(en.amountForInput(1500.0, DisplayUnit.G)))
    }

    @Test
    fun conventionsAreChosenByLocaleTag() {
        assertEquals(FormatConventions.RU, FormatConventions.forLocaleTag("ru"))
        assertEquals(FormatConventions.EN, FormatConventions.forLocaleTag("en"))
        assertEquals(FormatConventions.EN, FormatConventions.forLocaleTag("de"))
    }
}
