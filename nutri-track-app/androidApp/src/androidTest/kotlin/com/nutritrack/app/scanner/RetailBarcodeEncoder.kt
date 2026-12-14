package com.nutritrack.app.scanner

/**
 * Draws the bars of a retail symbol as modules (true = bar), for the decoder test only: EAN-13, UPC-A (an EAN-13
 * with a leading 0), EAN-8 and UPC-E (number system 0). The digits include the check digit.
 */
object RetailBarcodeEncoder {
    private val L = listOf("0001101", "0011001", "0010011", "0111101", "0100011", "0110001", "0101111", "0111011", "0110111", "0001011")
    private val R = L.map { code -> code.map { if (it == '0') '1' else '0' }.joinToString("") }
    private val G = R.map { it.reversed() }
    private val EAN13_PARITY = listOf("LLLLLL", "LLGLGG", "LLGGLG", "LLGGGL", "LGLLGG", "LGGLLG", "LGGGLL", "LGLGLG", "LGLGGL", "LGGLGL")
    /** Number system 0, by check digit: E = even parity (G codes), O = odd (L codes). */
    private val UPCE_PARITY = listOf("EEEOOO", "EEOEOO", "EEOOEO", "EEOOOE", "EOEEOO", "EOOEEO", "EOOOEE", "EOEOEO", "EOEOOE", "EOOEOE")

    fun ean13(digits: String): BooleanArray {
        require(digits.length == 13 && digits.all(Char::isDigit))
        val d = digits.map { it - '0' }
        val parity = EAN13_PARITY[d[0]]
        val left = (1..6).joinToString("") { i -> if (parity[i - 1] == 'L') L[d[i]] else G[d[i]] }
        val right = (7..12).joinToString("") { i -> R[d[i]] }
        return bits("101$left" + "01010" + "$right" + "101")
    }

    fun upcA(digits: String): BooleanArray = ean13("0$digits")

    fun ean8(digits: String): BooleanArray {
        require(digits.length == 8 && digits.all(Char::isDigit))
        val d = digits.map { it - '0' }
        return bits("101" + (0..3).joinToString("") { L[d[it]] } + "01010" + (4..7).joinToString("") { R[d[it]] } + "101")
    }

    /** 8 digits: number system 0, six digits, check digit. */
    fun upcE(digits: String): BooleanArray {
        require(digits.length == 8 && digits[0] == '0' && digits.all(Char::isDigit))
        val d = digits.map { it - '0' }
        val parity = UPCE_PARITY[d[7]]
        val middle = (1..6).joinToString("") { i -> if (parity[i - 1] == 'O') L[d[i]] else G[d[i]] }
        return bits("101$middle" + "010101")
    }

    private fun bits(pattern: String) = BooleanArray(pattern.length) { pattern[it] == '1' }
}
