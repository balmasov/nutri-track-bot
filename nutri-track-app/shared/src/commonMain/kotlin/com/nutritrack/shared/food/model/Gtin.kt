package com.nutritrack.shared.food.model

/**
 * GTIN normalization. Barcodes are stored without leading zeros, which makes the GTIN-8/12/13/14
 * representations of one product equal: UPC-A `012345678905` = EAN-13 `0012345678905`
 * = GTIN-14 `00012345678905` = `12345678905`.
 */
object Gtin {
    /** What a user may send as a barcode: 8 (EAN-8/UPC-E), 12 (UPC-A) or 13 (EAN-13) digits. */
    private val BARCODE_MESSAGE = Regex("\\d{8}|\\d{12}|\\d{13}")
    private val DIGITS = Regex("\\d{1,14}")
    private val UPC_E = Regex("[01]\\d{7}")
    private val CHECKABLE = Regex("\\d{8,14}")

    /**
     * The digits without leading zeros, or null if [raw] is not a 1–14 digit code (spaces and dashes are
     * ignored) or consists of zeros only.
     */
    fun normalize(raw: String?): String? {
        if (raw == null) return null
        val digits = raw.trim().replace(" ", "").replace("-", "")
        if (!DIGITS.matches(digits)) return null
        val stripped = digits.trimStart('0')
        return stripped.ifEmpty { null }
    }

    /** True for a message that is a bare 8-, 12- or 13-digit number. */
    fun looksLikeBarcode(message: String?): Boolean = message != null && BARCODE_MESSAGE.matches(message.trim())

    /**
     * Expands an 8-digit UPC-E code (number system 0 or 1, six data digits, check digit) to its 12-digit
     * UPC-A form, e.g. `04252614` → `042100005264`. The check digit is kept; null if the input is not
     * 8 digits with number system 0/1 or the check digit does not match.
     */
    fun expandUpcE(upcE: String?): String? {
        if (upcE == null || !UPC_E.matches(upcE)) return null
        val numberSystem = upcE[0]
        val d = upcE.substring(1, 7)
        val check = upcE[7]
        val body = when (d[5]) {
            '0', '1', '2' -> d.substring(0, 2) + d[5] + "0000" + d.substring(2, 5)
            '3' -> d.substring(0, 3) + "00000" + d.substring(3, 5)
            '4' -> d.substring(0, 4) + "00000" + d[4]
            else -> d.substring(0, 5) + "0000" + d[5]
        }
        val upcA = "$numberSystem$body$check"
        return if (hasValidCheckDigit(upcA)) upcA else null
    }

    /** GS1 mod-10 check digit (EAN-8, UPC-A, EAN-13, GTIN-14). */
    fun hasValidCheckDigit(digits: String?): Boolean {
        if (digits == null || !CHECKABLE.matches(digits)) return false
        val length = digits.length
        var sum = 0
        for (i in 0 until length - 1) {
            val digit = digits[i] - '0'
            // weights 3,1,3,1… from the digit left of the check digit
            sum += if ((length - 1 - i) % 2 == 1) digit * 3 else digit
        }
        return (10 - sum % 10) % 10 == digits[length - 1] - '0'
    }

    /**
     * Normalized GTINs a scanned or typed code may stand for, most likely first. 12-, 13- and 14-digit codes
     * have one; an 8-digit code is an EAN-8 and, when it is also a valid UPC-E (number system 0/1), possibly
     * the zero-suppressed form of a UPC-A, which is tried second.
     */
    fun candidates(raw: String?): List<String> {
        val result = mutableListOf<String>()
        normalize(raw)?.let(result::add)
        if (raw != null) {
            val digits = raw.trim().replace(" ", "").replace("-", "")
            if (digits.length == 8) {
                normalize(expandUpcE(digits))?.takeIf { it !in result }?.let(result::add)
            }
        }
        return result
    }

    /** The normalized GTIN of a decoded symbol: UPC-E is expanded to UPC-A; others only lose leading zeros. */
    fun fromScan(text: String, upcE: Boolean): String? = if (upcE) normalize(expandUpcE(text)) else normalize(text)

    /** Zero-padded 13-digit form for display (EAN-13 / UPC-A with a leading 0). */
    fun toEan13(normalized: String): String = normalized.padStart(13, '0')
}
