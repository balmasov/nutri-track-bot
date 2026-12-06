package com.nutritrack.app.ui.format

/**
 * Reads a number a person typed into a field. Both "," and "." are a decimal separator in every UI language,
 * so "1,5" and "1.5" are the same amount; there is no thousands separator in input ("1,450" is 1.45).
 */
object AmountParser {
    private const val MAX_INTEGER_DIGITS = 6
    private const val MAX_FRACTION_DIGITS = 2

    /** The non-negative number in [text], or `null` when it is empty or not a number. Never throws. */
    fun parse(text: String): Double? {
        val cleaned = text.filterNot { it.isWhitespace() || it == NBSP || it == ' ' }
        if (cleaned.isEmpty() || cleaned.none { it in '0'..'9' }) return null
        if (cleaned.any { it !in '0'..'9' && !isSeparator(it) }) return null
        if (cleaned.count(::isSeparator) > 1) return null
        return cleaned.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    /**
     * What an amount field keeps of [input] while the person types: ASCII digits and the first separator, as typed,
     * at most 6 digits before it and 2 after. A minus sign, letters and a second separator are dropped.
     */
    fun sanitize(input: String): String = buildString {
        var separatorSeen = false
        var integerDigits = 0
        var fractionDigits = 0
        for (char in input) {
            when {
                char in '0'..'9' && !separatorSeen && integerDigits < MAX_INTEGER_DIGITS -> {
                    append(char)
                    integerDigits++
                }
                char in '0'..'9' && separatorSeen && fractionDigits < MAX_FRACTION_DIGITS -> {
                    append(char)
                    fractionDigits++
                }
                isSeparator(char) && !separatorSeen -> {
                    append(char)
                    separatorSeen = true
                }
            }
        }
    }

    private fun isSeparator(char: Char): Boolean = char == ',' || char == '.'
}
