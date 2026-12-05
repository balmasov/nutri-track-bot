package com.nutritrack.shared.diary

import com.nutritrack.shared.diary.input.AmountUnit
import com.nutritrack.shared.diary.input.DiaryInputParser
import com.nutritrack.shared.diary.input.ParsedInput.FoodRequest
import com.nutritrack.shared.diary.input.ParsedInput.QuickAdd
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DiaryInputParserTest {
    @Test
    fun foodWithAmount() {
        val cases = """
            oatmeal 60               | oatmeal          | 60   | GRAM
            oatmeal 60g              | oatmeal          | 60   | GRAM
            Oatmeal 60 g.            | Oatmeal          | 60   | GRAM
            овсянка 60 г             | овсянка          | 60   | GRAM
            овсянка 60 грамм         | овсянка          | 60   | GRAM
            гречка варёная 200       | гречка варёная   | 200  | GRAM
            chicken breast 5 oz      | chicken breast   | 5    | OUNCE
            chicken breast 5oz       | chicken breast   | 5    | OUNCE
            chicken breast 1.5 ounces| chicken breast   | 1.5  | OUNCE
            курица 3 унции           | курица           | 3    | OUNCE
            milk 250 ml              | milk             | 250  | ML
            кефир 200 мл             | кефир            | 200  | ML
            orange juice 8 fl oz     | orange juice     | 8    | FLUID_OUNCE
            banana 1                 | banana           | 1    | COUNT
            банан 1,5                | банан            | 1.5  | COUNT
            2 eggs                   | eggs             | 2    | COUNT
            2 яйца                   | яйца             | 2    | COUNT
            eggs 3 pcs               | eggs             | 3    | COUNT
            яйца 12 шт               | яйца             | 12   | COUNT
            150 g rice               | rice             | 150  | GRAM
            150g rice                | rice             | 150  | GRAM
            5 oz salmon              | salmon           | 5    | OUNCE
            2 grapefruits            | grapefruits      | 2    | COUNT
            200 гречка               | гречка           | 200  | GRAM
            Rice, white, cooked 158 g| Rice, white, cooked | 158 | GRAM
            Oatmeal, 60 g            | Oatmeal          | 60   | GRAM
            2% milk 250 ml           | 2% milk          | 250  | ML
        """.trimIndent().lines()
        for (line in cases) {
            val (input, query, amount, unit) = line.split('|').map { it.trim() }
            assertEquals(FoodRequest(query, amount.toDouble(), AmountUnit.valueOf(unit)), DiaryInputParser.parse(input), input)
        }
    }

    @Test
    fun foodWithoutAmount() {
        assertEquals(FoodRequest.withoutAmount("chicken breast"), DiaryInputParser.parse("  chicken   breast "))
        assertEquals(FoodRequest.withoutAmount("7-grain bread"), DiaryInputParser.parse("7-grain bread"))
    }

    @Test
    fun quickAdd() {
        assertEquals(QuickAdd(350.0, null, null, null), DiaryInputParser.parse("+350"))
        assertEquals(QuickAdd(350.0, null, null, null), DiaryInputParser.parse("+ 350 kcal"))
        assertEquals(QuickAdd(420.0, null, null, null), DiaryInputParser.parse("+420 ккал"))
        assertEquals(QuickAdd(350.0, 20.0, 10.0, 40.5), DiaryInputParser.parse("+350 p20 f10 c40.5"))
        assertEquals(QuickAdd(350.0, 20.0, null, 30.0), DiaryInputParser.parse("+350 б20 у30"))
    }

    @Test
    fun nothingToLog() {
        for (input in listOf("", null, "123", "+0", "/today")) assertNull(DiaryInputParser.parse(input), "$input")
    }

    @Test
    fun unitlessNumberIsACountUpToTen() {
        assertEquals(AmountUnit.COUNT, DiaryInputParser.unit(null, 10.0))
        assertEquals(AmountUnit.GRAM, DiaryInputParser.unit(null, 11.0))
    }
}
