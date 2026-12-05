package com.nutritrack.shared.yields

import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.util.TextNumbers

/** Result of [YieldTextParser]. */
sealed interface YieldRequest {
    /**
     * "70 g dry rice → cooked": convert [amount] of the food from [from] to [to].
     *
     * @param query  the food words as typed (state words kept for the search)
     * @param ounces the amount is in ounces; null when no unit was typed (the user's display unit)
     * @param from   COOKED, or RAW for the uncooked side (raw or dry)
     */
    data class Convert(val query: String, val amount: Double, val ounces: Boolean?, val from: PrepState, val to: PrepState) : YieldRequest

    /** "my rice ×2.8": the user's own factor (cooked weight / raw weight) for a food. */
    data class SetFactor(val query: String, val factor: Double) : YieldRequest
}

/**
 * Deterministic parser of raw ↔ cooked questions (no AI):
 * - conversion: `70 g dry rice → cooked`, `70g buckwheat -> cooked`, `200 g cooked rice to dry`,
 *   `рис 200 варёный в сухой`, `гречка 70 г в готовую`;
 * - own factor: `my rice ×2.8`, `my rice x 2.8`, `мой рис х2,8`, `rice ×2.8`.
 *
 * The target state word decides the direction; a state word in the food part only helps the search. Anything else
 * is not a yield request (null), so ordinary logging ("рис 200 в масле") is unaffected.
 */
object YieldTextParser {
    private const val NUMBER = "(\\d{1,5}(?:[.,]\\d{1,3})?)"
    private val CONVERT = Regex(
        "(.+?)(?:\\s*(?:→|->|=>)\\s*|\\s+(?:to|into|в|во)\\s+)(\\p{L}+)\\s*[?.!]?",
        RegexOption.IGNORE_CASE,
    )
    private val AMOUNT = Regex(
        "(?<![\\p{L}\\d.,])$NUMBER\\s*(g|gr|grams?|г|гр|грамм(?:а|ов)?|oz|ounces?|унц(?:ия|ии|ий)?)?\\.?(?![\\p{L}\\d])",
        RegexOption.IGNORE_CASE,
    )
    private val MY_FACTOR = Regex(
        "(?:my|мой|моя|моё|мое|мои)\\s+(.*?\\p{L}.*?)\\s*[×xх*]\\s*$NUMBER",
        RegexOption.IGNORE_CASE,
    )
    private val TIMES_FACTOR = Regex("(.*?\\p{L}.*?)\\s*×\\s*$NUMBER")
    private val HAS_LETTER = Regex("\\p{L}")
    private val SPACES = Regex("\\s+")
    private val EDGES = Regex("^[\\s,:\\-–—]+|[\\s,:\\-–—.]+$")

    fun parse(text: String?): YieldRequest? {
        if (text == null) return null
        val input = text.trim().replace(SPACES, " ")
        if (input.isEmpty() || input.startsWith("/")) return null
        for (factor in listOf(MY_FACTOR, TIMES_FACTOR)) {
            val m = factor.matchEntire(input)
            if (m != null) return YieldRequest.SetFactor(clean(m.groupValues[1]), TextNumbers.parse(m.groupValues[2]))
        }
        val m = CONVERT.matchEntire(input) ?: return null
        val to = targetState(m.groupValues[2]) ?: return null
        val left = m.groupValues[1]
        val amount = AMOUNT.find(left) ?: return null
        val value = TextNumbers.parse(amount.groupValues[1])
        val unit = amount.groups[2]?.value?.lowercase()
        val query = clean(left.substring(0, amount.range.first) + " " + left.substring(amount.range.last + 1))
        if (value <= 0 || !HAS_LETTER.containsMatchIn(query)) return null
        val ounces = unit?.let { it.startsWith("o") || it.startsWith("унц") }
        val from = if (to == PrepState.COOKED) PrepState.RAW else PrepState.COOKED
        return YieldRequest.Convert(query, value, ounces, from, to)
    }

    /** COOKED for "cooked"/"варёный"/"готовый"…, RAW for "raw"/"dry"/"сухой"/"сырой"…, else null. */
    fun targetState(word: String): PrepState? {
        val w = word.lowercase().replace('ё', 'е')
        return when {
            listOf("raw", "uncooked", "dry", "сыр", "сух").any(w::startsWith) -> PrepState.RAW
            listOf("cooked", "boiled", "вар", "отвар", "готов", "приготов").any(w::startsWith) -> PrepState.COOKED
            else -> null
        }
    }

    private fun clean(name: String): String = name.trim().replace(SPACES, " ").replace(EDGES, "").trim()
}
