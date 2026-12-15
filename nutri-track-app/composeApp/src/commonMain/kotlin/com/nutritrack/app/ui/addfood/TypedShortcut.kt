package com.nutritrack.app.ui.addfood

import com.nutritrack.shared.diary.input.AmountUnit
import com.nutritrack.shared.diary.input.DiaryInputParser
import com.nutritrack.shared.diary.input.ParsedInput
import com.nutritrack.shared.diary.model.Units
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.food.rawcooked.WeighedAs
import com.nutritrack.shared.yields.YieldRequest
import com.nutritrack.shared.yields.YieldTextParser

/**
 * What the search field's text means (UX foundation 3.2, "Typed shortcut"), read with the domain's
 * [DiaryInputParser]:
 * - "oatmeal 60g", "150 g rice", "овсянка 60 г", "chicken 5 oz": search the name; the amount sheet opens on that weight.
 * - "rice 200g cooked", "рис 70 г сухого", "70 g dry rice → cooked": the same, and a food with a raw/cooked pair
 *   opens on that state of "I weighed it" (state words of the domain's [YieldTextParser]). The state word stays in
 *   the search: "сухое молоко 30 г" is powdered milk, and a food without a pair ignores the state.
 * - "+350", "+350 p20 f10 c30": no search; a row offers a quick add with those values.
 * - anything else: searched as typed.
 *
 * Only a typed weight unit makes an amount: a bare number stays part of the search ("молоко 3,2", "сыр 45" name a
 * product, not grams), and a count or a volume ("2 eggs", "milk 250 ml") is searched as typed, because a piece or a
 * millilitre has no weight the app may assume.
 */
sealed interface TypedShortcut {
    /** The text to search for; null: nothing to search. */
    val searchText: String?

    data class Search(override val searchText: String) : TypedShortcut

    /**
     * @param grams the weight to open the amount sheet on; [amount] and [ounces] say how it was typed
     * @param weighed a state typed with it ("cooked", "сухого"): the "I weighed it" position to open on
     */
    data class WithAmount(
        override val searchText: String,
        val grams: Double,
        val amount: Double,
        val ounces: Boolean,
        val weighed: WeighedAs? = null,
    ) : TypedShortcut

    data class QuickAdd(val values: ParsedInput.QuickAdd) : TypedShortcut {
        override val searchText: String? get() = null
    }

    companion object {
        private val WEIGHT_UNIT = Regex(
            "\\d\\s*(?:g|gr|grams?|gramm?e?s?|г|гр|грамм(?:а|ов)?|oz|ounces?|унц(?:ия|ии|ий)?)\\.?(?!\\p{L})",
            RegexOption.IGNORE_CASE,
        )

        private val WORD = Regex("\\p{L}+")

        fun of(text: String): TypedShortcut {
            val trimmed = text.trim()
            // "70 g dry rice → cooked": the amount is in the state before the arrow; only with a typed weight unit.
            val convert = YieldTextParser.parse(trimmed) as? YieldRequest.Convert
            val ounces = convert?.ounces
            if (convert != null && ounces != null) {
                val grams = if (ounces) Units.ouncesToGrams(convert.amount) else convert.amount
                return WithAmount(convert.query, grams, convert.amount, ounces, weighedAs(convert.from))
            }
            // "rice 200g cooked", "рис 70 г сухого": the amount is read without the state word, which then goes back
            // to the end of the search text.
            val stateWord = WORD.findAll(trimmed).firstOrNull { YieldTextParser.targetState(it.value) != null }
            if (stateWord != null) {
                val rest = (trimmed.substring(0, stateWord.range.first) + " " + trimmed.substring(stateWord.range.last + 1)).trim()
                val withAmount = amountOf(rest)
                if (withAmount != null) {
                    val state = YieldTextParser.targetState(stateWord.value)?.let(::weighedAs)
                    return withAmount.copy(searchText = "${withAmount.searchText} ${stateWord.value}", weighed = state)
                }
            }
            return when (val parsed = DiaryInputParser.parse(trimmed)) {
                is ParsedInput.QuickAdd -> QuickAdd(parsed)
                is ParsedInput.FoodRequest -> amountOf(trimmed) ?: Search(trimmed)
                null -> Search(trimmed)
            }
        }

        /** "oatmeal 60g": the name and a typed weight; null without a weight unit. */
        private fun amountOf(text: String): WithAmount? {
            val parsed = DiaryInputParser.parse(text) as? ParsedInput.FoodRequest ?: return null
            val amount = parsed.amount ?: return null
            val weighed = parsed.unit == AmountUnit.GRAM || parsed.unit == AmountUnit.OUNCE
            if (!weighed || !WEIGHT_UNIT.containsMatchIn(text) || parsed.query.isBlank()) return null
            val ounces = parsed.unit == AmountUnit.OUNCE
            return WithAmount(parsed.query, if (ounces) Units.ouncesToGrams(amount) else amount, amount, ounces)
        }

        private fun weighedAs(state: PrepState): WeighedAs = if (state == PrepState.COOKED) WeighedAs.COOKED else WeighedAs.RAW
    }
}
