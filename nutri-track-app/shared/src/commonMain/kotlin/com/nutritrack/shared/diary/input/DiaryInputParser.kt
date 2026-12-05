package com.nutritrack.shared.diary.input

import com.nutritrack.shared.util.TextNumbers

/**
 * Deterministic parser of what a user types to log food (no AI). Examples:
 * `oatmeal 60`, `oatmeal 60g`, `овсянка 60 г`, `chicken breast 5 oz`, `150 g rice`, `2 eggs`, `banana 1`,
 * `milk 250 ml`, `+350`, `+350 p20 f10 c30`.
 *
 * A number without a unit is a count of portions when it is at most [MAX_COUNT] ("2 eggs", "banana 1"),
 * otherwise grams ("oatmeal 60").
 */
object DiaryInputParser {
    const val MAX_COUNT = 10.0

    private const val NUMBER = "(\\d{1,5}(?:[.,]\\d{1,2})?)"
    private const val UNIT = "(fl\\.?\\s?oz|oz|ounces?|унц(?:ия|ии|ий)?|g|gr|grams?|gramm?e?s?|г|гр|грамм(?:а|ов)?" +
        "|ml|мл|milliliters?|millilitres?|миллилитр(?:а|ов)?|pcs?|pieces?|шт|штук[аи]?)"
    private val QUICK_ADD = Regex(
        "\\+\\s*$NUMBER\\s*(?:kcal|cal|ккал|кал)?((?:\\s*[pfcбжу]\\s*\\d{1,4}(?:[.,]\\d{1,2})?)*)",
        RegexOption.IGNORE_CASE,
    )
    private val MACRO = Regex("([pfcбжу])\\s*(\\d{1,4}(?:[.,]\\d{1,2})?)", RegexOption.IGNORE_CASE)
    private val AMOUNT_LAST = Regex("(.*?\\p{L}.*?)[\\s,:\\-–—]*\\s$NUMBER\\s*$UNIT?\\.?", RegexOption.IGNORE_CASE)
    private val AMOUNT_LAST_GLUED = Regex("(.*?\\p{L}.*?)\\s+$NUMBER$UNIT\\.?", RegexOption.IGNORE_CASE)
    private val AMOUNT_FIRST = Regex("$NUMBER\\s*$UNIT?\\.?\\s+(?:of\\s+)?(.*\\p{L}.*)", RegexOption.IGNORE_CASE)
    private val HAS_LETTER = Regex("\\p{L}")
    private val SPACES = Regex("\\s+")
    private val EDGES = Regex("^[\\s,:\\-–—]+|[\\s,:\\-–—.]+$")

    fun parse(text: String?): ParsedInput? {
        if (text == null) return null
        val input = text.trim().replace(SPACES, " ")
        if (input.isEmpty() || input.startsWith("/")) return null
        QUICK_ADD.matchEntire(input)?.let { return quickAdd(it) }
        for (last in listOf(AMOUNT_LAST_GLUED, AMOUNT_LAST)) {
            val m = last.matchEntire(input)
            if (m != null) return food(m.groupValues[1], m.groupValues[2], m.groups[3]?.value)
        }
        val first = AMOUNT_FIRST.matchEntire(input)
        if (first != null) return food(first.groupValues[3], first.groupValues[1], first.groups[2]?.value)
        if (!HAS_LETTER.containsMatchIn(input)) return null
        return ParsedInput.FoodRequest.withoutAmount(cleanName(input))
    }

    private fun quickAdd(quick: MatchResult): ParsedInput? {
        val kcal = TextNumbers.parse(quick.groupValues[1])
        if (kcal <= 0) return null
        var protein: Double? = null
        var fat: Double? = null
        var carbs: Double? = null
        for (macro in MACRO.findAll(quick.groups[2]?.value ?: "")) {
            val value = TextNumbers.parse(macro.groupValues[2])
            when (macro.groupValues[1].lowercase()) {
                "p", "б" -> protein = value
                "f", "ж" -> fat = value
                else -> carbs = value
            }
        }
        return ParsedInput.QuickAdd(kcal, protein, fat, carbs)
    }

    private fun food(name: String, number: String, unitText: String?): ParsedInput? {
        val query = cleanName(name)
        if (query.isEmpty() || !HAS_LETTER.containsMatchIn(query)) return null
        val amount = TextNumbers.parse(number)
        if (amount <= 0) return ParsedInput.FoodRequest.withoutAmount(query)
        return ParsedInput.FoodRequest(query, amount, unit(unitText, amount))
    }

    internal fun unit(unitText: String?, amount: Double): AmountUnit {
        if (unitText.isNullOrEmpty()) return if (amount <= MAX_COUNT) AmountUnit.COUNT else AmountUnit.GRAM
        val u = unitText.lowercase().replace(" ", "").replace(".", "")
        return when {
            u.startsWith("floz") -> AmountUnit.FLUID_OUNCE
            u == "oz" || u.startsWith("ounce") || u.startsWith("унц") -> AmountUnit.OUNCE
            u == "ml" || u == "мл" || u.startsWith("milli") || u.startsWith("миллилитр") -> AmountUnit.ML
            u.startsWith("pc") || u.startsWith("piece") || u.startsWith("шт") -> AmountUnit.COUNT
            else -> AmountUnit.GRAM
        }
    }

    private fun cleanName(name: String): String = name.trim().replace(EDGES, "").trim()
}
