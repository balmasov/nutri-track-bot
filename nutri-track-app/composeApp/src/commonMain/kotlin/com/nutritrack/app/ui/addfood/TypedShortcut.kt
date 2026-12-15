package com.nutritrack.app.ui.addfood

import com.nutritrack.shared.diary.input.AmountUnit
import com.nutritrack.shared.diary.input.DiaryInputParser
import com.nutritrack.shared.diary.input.ParsedInput
import com.nutritrack.shared.diary.model.Units

/**
 * What the search field's text means (UX foundation 3.2, "Typed shortcut"), read with the domain's
 * [DiaryInputParser]:
 * - "oatmeal 60g", "150 g rice", "овсянка 60 г", "chicken 5 oz": search the name; the amount sheet opens on that weight.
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

    /** @param grams the weight to open the amount sheet on; [amount] and [ounces] say how it was typed */
    data class WithAmount(override val searchText: String, val grams: Double, val amount: Double, val ounces: Boolean) : TypedShortcut

    data class QuickAdd(val values: ParsedInput.QuickAdd) : TypedShortcut {
        override val searchText: String? get() = null
    }

    companion object {
        private val WEIGHT_UNIT = Regex(
            "\\d\\s*(?:g|gr|grams?|gramm?e?s?|г|гр|грамм(?:а|ов)?|oz|ounces?|унц(?:ия|ии|ий)?)\\.?(?!\\p{L})",
            RegexOption.IGNORE_CASE,
        )

        fun of(text: String): TypedShortcut {
            val trimmed = text.trim()
            return when (val parsed = DiaryInputParser.parse(trimmed)) {
                is ParsedInput.QuickAdd -> QuickAdd(parsed)
                is ParsedInput.FoodRequest -> {
                    val amount = parsed.amount
                    val weighed = parsed.unit == AmountUnit.GRAM || parsed.unit == AmountUnit.OUNCE
                    if (amount != null && weighed && WEIGHT_UNIT.containsMatchIn(trimmed) && parsed.query.isNotBlank()) {
                        val ounces = parsed.unit == AmountUnit.OUNCE
                        WithAmount(parsed.query, if (ounces) Units.ouncesToGrams(amount) else amount, amount, ounces)
                    } else {
                        Search(trimmed)
                    }
                }
                null -> Search(trimmed)
            }
        }
    }
}
