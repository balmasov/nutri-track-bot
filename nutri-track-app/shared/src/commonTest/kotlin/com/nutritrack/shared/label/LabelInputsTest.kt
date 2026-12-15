package com.nutritrack.shared.label

import com.nutritrack.shared.support.assertClose
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LabelInputsTest {
    private val expected = LabelInput.Values(230.0, 8.0, 37.0, 3.0)

    @Test
    fun typicalLabelPassesTheAtwaterCheck() {
        // 230 kcal, fat 8 g, carbs 37 g, protein 3 g: 4*3 + 4*37 + 9*8 = 232
        val result = AtwaterCheck.check(230.0, 3.0, 8.0, 37.0)
        assertTrue(result.passed)
        assertEquals(232.0, result.computedKcal)
        assertClose(34.5, result.tolerance)
    }

    @Test
    fun atwaterToleranceIsFifteenPercentOrTwentyKcal() {
        assertTrue(AtwaterCheck.check(1000.0, 0.0, 0.0, 287.5).passed) // 1150
        assertFalse(AtwaterCheck.check(1000.0, 0.0, 0.0, 288.0).passed) // 1152
        assertTrue(AtwaterCheck.check(50.0, 0.0, 0.0, 17.5).passed) // 70
        assertFalse(AtwaterCheck.check(50.0, 0.0, 0.0, 17.6).passed) // 70.4
        assertTrue(AtwaterCheck.check(0.0, 0.0, 0.0, 0.0).passed)
    }

    @Test
    fun atwaterTypoFails() {
        val result = AtwaterCheck.check(23.0, 3.0, 8.0, 37.0) // a dropped digit
        assertFalse(result.passed)
        assertEquals(209.0, result.difference)
    }

    @Test
    fun fourNumbersInLabelOrder() {
        assertEquals(expected, LabelInput.parse("230 8 37 3"))
        assertEquals(expected, LabelInput.parse(" 230, 8, 37, 3 "))
        assertEquals(expected, LabelInput.parse("230/8/37/3"))
        assertEquals(LabelInput.Values(110.0, 0.5, 23.0, 2.5), LabelInput.parse("110 0,5 23 2,5"))
    }

    @Test
    fun labelledValuesInAnyOrder() {
        assertEquals(expected, LabelInput.parse("230 kcal fat 8 carbs 37 protein 3"))
        assertEquals(expected, LabelInput.parse("p3 f8 c37 230"))
        assertEquals(expected, LabelInput.parse("calories 230, total fat 8g, total carbohydrate 37g, protein 3g"))
        assertEquals(expected, LabelInput.parse("230 ккал б3 ж8 у37"))
        assertEquals(expected, LabelInput.parse("Белки 3 жиры 8 углеводы 37 калории 230"))
    }

    @Test
    fun incompleteOrAmbiguousLabelInputIsRejected() {
        val texts = listOf("230 8 37", "230 kcal fat 8", "230 240 fat 8 carbs 37 protein 3", "crunchy granola", null)
        for (text in texts) assertNull(LabelInput.parse(text), "$text")
    }

    @Test
    fun householdTextUsesTheMetricAmountInParentheses() {
        assertEquals(ServingInput.Serving(40.0, "g", "1/4 cup (40g)"), ServingInput.parse("1/4 cup (40g)"))
        assertEquals(ServingInput.Serving(355.0, "ml", "1 can (355 mL)"), ServingInput.parse("1 can (355 mL)"))
        assertEquals(ServingInput.Serving(240.0, "ml", "8 fl oz (240 mL)"), ServingInput.parse("8 fl oz (240 mL)"))
    }

    @Test
    fun servingUnitsAreConverted() {
        assertEquals(ServingInput.Serving(28.3, "g", "1 oz"), ServingInput.parse("1 oz"))
        assertEquals(ServingInput.Serving(236.6, "ml", "8 fl oz"), ServingInput.parse("8 fl oz"))
        assertEquals(ServingInput.Serving(30.0, "g", "30 г"), ServingInput.parse("30 г"))
        assertEquals(ServingInput.Serving(28.0, "g", "28 g"), ServingInput.parse("28"))
    }

    @Test
    fun servingWithoutAnAmountIsRejected() {
        for (text in listOf("1 cup", "0 g", "")) assertNull(ServingInput.parse(text), text)
    }

    @Test
    fun aVolumeServingKeepsTheWeightTheLabelPrints() {
        assertEquals(ServingInput.Serving(14.0, "ml", "1 tbsp (15 g / 14 ml)", grams = 15.0), ServingInput.parse("1 tbsp (15 g / 14 ml)"))
        // The weight last: the serving is that weight, as before.
        assertEquals(ServingInput.Serving(258.0, "g", "1 cup (250 ml / 258 g)"), ServingInput.parse("1 cup (250 ml / 258 g)"))
        // A volume alone has no weight; nothing is guessed.
        assertEquals(ServingInput.Serving(355.0, "ml", "1 can (355 mL)"), ServingInput.parse("1 can (355 mL)"))
    }
}
