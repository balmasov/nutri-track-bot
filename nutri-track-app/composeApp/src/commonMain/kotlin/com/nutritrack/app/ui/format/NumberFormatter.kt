package com.nutritrack.app.ui.format

import com.nutritrack.shared.util.roundHalfUp
import kotlin.math.abs

/** Numbers for display, written the way [conventions] say. Pure code: the same result on every platform. */
class NumberFormatter(private val conventions: FormatConventions) {

    /** A whole number with thousands grouping: 1450.4 → "1,450" / "1 450". Unknown → "–". */
    fun whole(value: Double?): String = decimal(value, maxFractionDigits = 0)

    /**
     * Up to [maxFractionDigits] decimals, half-up, trailing zeros dropped: 92.46 → "92.5", 60.0 → "60".
     * Unknown (`null`, NaN, infinite) → "–". Set [grouping] to false for text that goes into an input field.
     */
    fun decimal(value: Double?, maxFractionDigits: Int = 1, grouping: Boolean = true): String {
        if (value == null || value.isNaN() || value.isInfinite()) return UNKNOWN_VALUE
        require(maxFractionDigits in 0..MAX_FRACTION_DIGITS) { "maxFractionDigits: $maxFractionDigits" }
        if (abs(value) >= MAX_ABS_VALUE) return UNKNOWN_VALUE

        var scale = 1L
        repeat(maxFractionDigits) { scale *= 10 }
        val scaled = roundHalfUp(abs(value) * scale).toLong()
        val integerPart = (scaled / scale).toString()
        val fractionPart = if (maxFractionDigits == 0) {
            ""
        } else {
            (scaled % scale).toString().padStart(maxFractionDigits, '0').trimEnd('0')
        }

        return buildString {
            if (value < 0 && scaled != 0L) append('-')
            append(if (grouping) group(integerPart) else integerPart)
            if (fractionPart.isNotEmpty()) {
                append(conventions.decimalSeparator)
                append(fractionPart)
            }
        }
    }

    private fun group(digits: String): String {
        if (digits.length <= GROUP_SIZE) return digits
        return buildString {
            digits.forEachIndexed { index, digit ->
                if (index > 0 && (digits.length - index) % GROUP_SIZE == 0) append(conventions.groupingSeparator)
                append(digit)
            }
        }
    }

    private companion object {
        const val GROUP_SIZE = 3
        const val MAX_FRACTION_DIGITS = 6
        const val MAX_ABS_VALUE = 1e12
    }
}
