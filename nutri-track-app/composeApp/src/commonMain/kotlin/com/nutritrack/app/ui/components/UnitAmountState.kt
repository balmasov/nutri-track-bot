package com.nutritrack.app.ui.components

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue

/**
 * An amount being typed in one of several units (g, oz, label servings, packages): the field's text and its unit.
 * Changing the unit shows the same amount in the other unit, and the amount itself stays what it was until the
 * number is edited: 300 g shown as "10.58 oz" and switched back is 300 g, not the 299.9 g that the rounded ounces
 * stand for. (Found in the recipes stage, where it was first fixed; the amount sheet had the same fault.)
 *
 * @param U the unit type: `DisplayUnit`, or a unit with a size such as a label serving
 * @param initialGrams the amount the field starts with (null: empty); it is exact until the text is edited too
 * @param shown writes grams as the text of a field in a unit (e.g. `Formatters.amountForInput`)
 * @param toGrams reads a typed number in a unit as grams
 */
@Stable
class UnitAmountState<U : Any>(
    initialGrams: Double?,
    initialUnit: U,
    private val shown: (grams: Double?, unit: U) -> String,
    private val toGrams: (amount: Double, unit: U) -> Double,
) {
    val amount = AmountFieldState(shown(initialGrams, initialUnit))

    var unit by mutableStateOf(initialUnit)
        private set

    /** The amount behind a text that was not typed (the first value, or what a unit change wrote), with that text. */
    private var kept: Pair<String, Double>? = initialGrams?.let { amount.text to it }

    /** The amount in grams, the unit the domain stores; null while the field is empty or not a number. */
    val grams: Double? get() = kept?.takeIf { it.first == amount.text }?.second ?: amount.amount?.let { toGrams(it, unit) }

    /** The typed number in the shown unit (e.g. 1.5 servings); null while the field is empty or not a number. */
    val typed: Double? get() = amount.amount

    /** Shows the amount in [to]. */
    fun changeUnit(to: U) {
        if (to == unit) return
        val weight = grams
        unit = to
        amount.updateText(shown(weight, to))
        kept = weight?.let { amount.text to it }
    }

    /** Shows [grams] in [unit], as when the field was created with them: the value is exact until edited. */
    fun reset(grams: Double?, unit: U) {
        this.unit = unit
        amount.updateText(shown(grams, unit))
        kept = grams?.let { amount.text to it }
    }

    companion object {
        /** Survives rotation; [encode] and [decode] write the unit as a string. */
        fun <U : Any> saver(
            shown: (Double?, U) -> String,
            toGrams: (Double, U) -> Double,
            encode: (U) -> String,
            decode: (String) -> U,
        ): Saver<UnitAmountState<U>, Any> = listSaver(
            save = { listOf(it.amount.text, encode(it.unit), it.kept?.first, it.kept?.second) },
            restore = { saved ->
                UnitAmountState(null, decode(saved[1] as String), shown, toGrams).apply {
                    amount.updateText(saved[0] as String)
                    val text = saved[2] as String?
                    val weight = saved[3] as Double?
                    kept = if (text != null && weight != null) text to weight else null
                }
            },
        )
    }
}
