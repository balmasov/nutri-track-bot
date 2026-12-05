package com.nutritrack.shared.food.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GtinTest {
    @Test
    fun upcAAndEan13AndGtin14AreTheSameProduct() {
        for (code in listOf("012345678905", "0012345678905", "00012345678905", "12345678905")) {
            assertEquals("12345678905", Gtin.normalize(code))
        }
    }

    @Test
    fun ignoresSpacesAndDashes() = assertEquals("41143051603", Gtin.normalize(" 0 41143-05160 3 "))

    @Test
    fun rejectsNonCodes() {
        for (code in listOf("abc", "000000", "123456789012345", null, "")) assertNull(Gtin.normalize(code), "$code")
    }

    @Test
    fun barcodeMessagesAre8Or12Or13Digits() {
        listOf("96385074", "041143051603", "0041143051603", " 0041143051603 ").forEach { assertTrue(Gtin.looksLikeBarcode(it), it) }
        listOf("250", "1234567890", "00041143051603", "rice", null).forEach { assertFalse(Gtin.looksLikeBarcode(it), "$it") }
    }

    @Test
    fun displaysAs13Digits() {
        assertEquals("0041143051603", Gtin.toEan13("41143051603"))
        assertEquals("12345678901234", Gtin.toEan13("12345678901234"))
    }

    @Test
    fun upcEExpandsToUpcA() {
        assertEquals("042100005264", Gtin.expandUpcE("04252614"))
        assertEquals("012000003455", Gtin.expandUpcE("01234505"))
        assertEquals("012300000451", Gtin.expandUpcE("01234531"))
        assertEquals("012340000053", Gtin.expandUpcE("01234543"))
        assertEquals("012345000058", Gtin.expandUpcE("01234558"))
        assertNull(Gtin.expandUpcE("04252615")) // wrong check digit
        assertNull(Gtin.expandUpcE("24252614")) // number system 2 has no UPC-E
        assertNull(Gtin.expandUpcE("0425261"))
    }

    @Test
    fun checkDigits() {
        listOf("041143051603", "0041143051603", "4006381333931", "96385074").forEach { assertTrue(Gtin.hasValidCheckDigit(it), it) }
        listOf("041143051604", "1234567").forEach { assertFalse(Gtin.hasValidCheckDigit(it), it) }
    }

    @Test
    fun typedEightDigitsAreEan8ThenUpcE() {
        assertEquals(listOf("4252614", "42100005264"), Gtin.candidates("04252614"))
        assertEquals(listOf("96385074"), Gtin.candidates("96385074"))
        assertEquals(listOf("42100005264"), Gtin.candidates("042100005264"))
        assertEquals(listOf("42100005264"), Gtin.candidates("0042100005264"))
        assertEquals(emptyList(), Gtin.candidates("abc"))
    }

    @Test
    fun scannedUpcEIsExpanded() {
        assertEquals("42100005264", Gtin.fromScan("04252614", true))
        assertEquals("41143051603", Gtin.fromScan("041143051603", false))
        assertEquals("96385074", Gtin.fromScan("96385074", false))
    }
}
