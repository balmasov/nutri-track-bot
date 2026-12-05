package com.nutritrack.shared.yields

import com.nutritrack.shared.food.model.PrepState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class YieldTextParserTest {
    @Test
    fun dryToCooked() {
        assertEquals(YieldRequest.Convert("dry rice", 70.0, false, PrepState.RAW, PrepState.COOKED), YieldTextParser.parse("70 g dry rice → cooked"))
        assertEquals(YieldRequest.Convert("buckwheat", 70.0, false, PrepState.RAW, PrepState.COOKED), YieldTextParser.parse("70g buckwheat -> cooked?"))
        assertEquals(YieldRequest.Convert("dry pasta", 2.5, true, PrepState.RAW, PrepState.COOKED), YieldTextParser.parse("2.5 oz dry pasta to cooked"))
    }

    @Test
    fun cookedToDryInRussianWithTheAmountInTheMiddle() {
        assertEquals(YieldRequest.Convert("рис варёный", 200.0, null, PrepState.COOKED, PrepState.RAW), YieldTextParser.parse("рис 200 варёный в сухой"))
        assertEquals(YieldRequest.Convert("гречка", 70.0, false, PrepState.RAW, PrepState.COOKED), YieldTextParser.parse("гречка 70 г в готовую"))
        assertEquals(YieldRequest.Convert("cooked rice", 200.0, false, PrepState.COOKED, PrepState.RAW), YieldTextParser.parse("200 g cooked rice => raw"))
    }

    @Test
    fun ownFactor() {
        assertEquals(YieldRequest.SetFactor("rice", 2.8), YieldTextParser.parse("my rice ×2.8"))
        assertEquals(YieldRequest.SetFactor("brown rice", 2.5), YieldTextParser.parse("My brown rice x 2.5"))
        assertEquals(YieldRequest.SetFactor("рис", 2.8), YieldTextParser.parse("мой рис х2,8"))
        assertEquals(YieldRequest.SetFactor("buckwheat", 2.7), YieldTextParser.parse("buckwheat × 2.7"))
    }

    @Test
    fun otherTextIsNotAYieldRequest() {
        val texts = listOf("oatmeal 60 g", "рис 200 в масле", "chicken 200 g to go", "rice → cooked", "+350", "/food rice",
            "2 eggs", "rice x2", "")
        for (text in texts) assertNull(YieldTextParser.parse(text), text)
    }
}
