package com.nutritrack.app.ui.format

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AmountParserTest {
    @Test
    fun commaAndPointAreBothDecimalSeparators() {
        assertEquals(1.5, AmountParser.parse("1.5"))
        assertEquals(1.5, AmountParser.parse("1,5"))
        assertEquals(150.0, AmountParser.parse("150"))
        assertEquals(0.5, AmountParser.parse(",5"))
        assertEquals(0.5, AmountParser.parse(".5"))
        assertEquals(5.0, AmountParser.parse("5,"))
        assertEquals(5.0, AmountParser.parse("5."))
        assertEquals(0.0, AmountParser.parse("0"))
    }

    @Test
    fun thereIsNoThousandsSeparatorInInput() {
        assertEquals(1.45, AmountParser.parse("1,450"))
    }

    @Test
    fun spacesAreIgnored() {
        assertEquals(150.0, AmountParser.parse(" 150 "))
        assertEquals(1450.0, AmountParser.parse("1 450"))
        assertEquals(1450.5, AmountParser.parse("1 450,5"))
    }

    @Test
    fun whatIsNotANumberIsNull() {
        assertNull(AmountParser.parse(""))
        assertNull(AmountParser.parse("   "))
        assertNull(AmountParser.parse("."))
        assertNull(AmountParser.parse(","))
        assertNull(AmountParser.parse("abc"))
        assertNull(AmountParser.parse("12g"))
        assertNull(AmountParser.parse("1.2.3"))
        assertNull(AmountParser.parse("1,2,3"))
        assertNull(AmountParser.parse("1.2,3"))
        assertNull(AmountParser.parse("-5"))
        assertNull(AmountParser.parse("+5"))
        assertNull(AmountParser.parse("1e3"))
        assertNull(AmountParser.parse("NaN"))
        assertNull(AmountParser.parse("Infinity"))
        assertNull(AmountParser.parse("١٢"))
    }

    @Test
    fun sanitizeKeepsDigitsAndTheFirstSeparatorAsTyped() {
        assertEquals("12,5", AmountParser.sanitize("12,5"))
        assertEquals("12.5", AmountParser.sanitize("12.5"))
        assertEquals("12.53", AmountParser.sanitize("12.5.3"))
        assertEquals("125", AmountParser.sanitize("-12a5"))
        assertEquals("", AmountParser.sanitize("abc"))
        assertEquals(",5", AmountParser.sanitize(",5"))
    }

    @Test
    fun sanitizeLimitsTheLength() {
        assertEquals("123456", AmountParser.sanitize("1234567"))
        assertEquals("1.23", AmountParser.sanitize("1.234"))
        assertEquals("123456,78", AmountParser.sanitize("1234567,789"))
    }
}
