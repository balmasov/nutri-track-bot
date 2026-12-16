package com.nutritrack.app.ui.text

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PseudoLengthTest {
    @Test
    fun shortTextsGrowTheMost() {
        assertEquals(10, PseudoLength.expandedLength(5))
        assertEquals(36, PseudoLength.expandedLength(20))
        assertEquals(48, PseudoLength.expandedLength(30))
        assertEquals(45, PseudoLength.expandedLength(32))
        assertEquals(130, PseudoLength.expandedLength(100))
    }

    @Test
    fun aPaddedTextIsInBracketsAtItsExpandedLength() {
        val padded = PseudoLength.pad("Log")
        assertEquals("[Logщ]", padded)
        assertEquals(PseudoLength.expandedLength(3), padded.length)
        val long = "Check them on the package before you log."
        assertEquals(PseudoLength.expandedLength(long.length), PseudoLength.pad(long).length)
    }

    @Test
    fun placeholdersAreKeptAndDoNotCount() {
        val padded = PseudoLength.pad("Logged: %1\$s")
        assertTrue(padded.startsWith("[Logged: %1\$s "), padded)
        assertEquals(PseudoLength.expandedLength("Logged: ".length) + "%1\$s".length, padded.length)
        assertEquals("[Logged: Rice щщ]", PseudoLength.format("[Logged: %1\$s щщ]", arrayOf("Rice")))
    }

    @Test
    fun formattingFillsEachPlaceholderAndLeavesAPlainPercentSign() {
        assertEquals("2 of 3 at 200 %", PseudoLength.format("%1\$d of %2\$s at 200 %", arrayOf<Any>(2, "3")))
    }

    @Test
    fun theFillerIsWordsThatCanWrap() {
        assertEquals("[Breakfast щщщщщщ]", PseudoLength.pad("Breakfast"))
    }

    @Test
    fun anEmptyTextStaysEmpty() {
        assertEquals("", PseudoLength.pad(""))
    }
}
