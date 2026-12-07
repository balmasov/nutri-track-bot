package com.nutritrack.app.ui.format

import kotlin.test.Test
import kotlin.test.assertEquals

class NumberFormatterTest {
    private val en = NumberFormatter(FormatConventions.EN)
    private val ru = NumberFormatter(FormatConventions.RU)

    @Test
    fun wholeNumbersAreGroupedByThousands() {
        assertEquals("0", en.whole(0.0))
        assertEquals("999", en.whole(999.0))
        assertEquals("1,450", en.whole(1450.0))
        assertEquals("12,345,678", en.whole(12_345_678.0))
        assertEquals("1 450", ru.whole(1450.0))
        assertEquals("12 345 678", ru.whole(12_345_678.0))
    }

    @Test
    fun wholeNumbersRoundHalfUp() {
        assertEquals("228", en.whole(227.5))
        assertEquals("227", en.whole(227.49))
        assertEquals("1,000", en.whole(999.5))
    }

    @Test
    fun decimalSeparatorFollowsTheLanguage() {
        assertEquals("92.5", en.decimal(92.5))
        assertEquals("92,5", ru.decimal(92.5))
        assertEquals("1,234.5", en.decimal(1234.5))
        assertEquals("1 234,5", ru.decimal(1234.5))
    }

    @Test
    fun decimalsRoundHalfUpAndDropTrailingZeros() {
        assertEquals("60", en.decimal(60.0))
        assertEquals("92.5", en.decimal(92.46))
        assertEquals("92.4", en.decimal(92.44))
        assertEquals("0.3", en.decimal(0.25))
        assertEquals("10", en.decimal(9.96))
        assertEquals("5.29", en.decimal(5.2911, maxFractionDigits = 2))
        assertEquals("5.2", en.decimal(5.2, maxFractionDigits = 2))
        assertEquals("0.05", en.decimal(0.05, maxFractionDigits = 2))
    }

    @Test
    fun unknownValuesAreADashNeverZero() {
        assertEquals("–", en.whole(null))
        assertEquals("–", ru.decimal(null))
        assertEquals("–", en.decimal(Double.NaN))
        assertEquals("–", en.decimal(Double.POSITIVE_INFINITY))
    }

    @Test
    fun groupingCanBeTurnedOffForInputFields() {
        assertEquals("1450.5", en.decimal(1450.5, grouping = false))
        assertEquals("1450,5", ru.decimal(1450.5, grouping = false))
    }

    @Test
    fun negativeNumbersKeepTheSignUnlessTheyRoundToZero() {
        assertEquals("-12.5", en.decimal(-12.5))
        assertEquals("0", en.decimal(-0.01))
    }
}
