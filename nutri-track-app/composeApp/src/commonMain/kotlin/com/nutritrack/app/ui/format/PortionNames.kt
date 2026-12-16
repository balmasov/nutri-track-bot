package com.nutritrack.app.ui.format

/**
 * A household measure word of USDA portion names in one UI language: the [english] spellings USDA uses and the word
 * for a count as the language needs it: [one] ("1 чашка"), [few] ("2 чашки", also any fraction: "0.5 чашки") and
 * [many] ("5 чашек"). An abbreviation ("ст. л.") has one form.
 */
data class MeasureWord(val english: List<String>, val one: String, val few: String = one, val many: String = one)

/**
 * The name of a household portion ("1 cup", "2 tbsp", "1 cup, cooked") in this UI language (UX foundation 8.3): a
 * measure word of the fixed list [FormatConventions.measureWords] right after the number is translated; the number and
 * everything else stay as USDA writes them ("oz", "cooked", "medium"). No list (English): the name is unchanged.
 */
fun FormatConventions.portionName(description: String): String {
    if (measureWords.isEmpty()) return description
    val byEnglish = measureWords.flatMap { word -> word.english.map { it.lowercase() to word } }.toMap()
    val alternatives = byEnglish.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
    val pattern = Regex("""(\d[\d.,/-]*)(\s*)($alternatives)\b""", RegexOption.IGNORE_CASE)
    return pattern.replace(description) { match ->
        val (count, space, english) = match.destructured
        val word = byEnglish.getValue(english.lowercase())
        count + space + word.forCount(count)
    }
}

/** Russian counting: 1, 21 → one; 2–4, 22–24 → few; 0, 5–20, 25 → many; a fraction ("0.5", "1/2", "1-1/3") → few. */
private fun MeasureWord.forCount(count: String): String {
    if (count.any { it == '.' || it == ',' || it == '/' }) return few
    val n = count.trimEnd('-').toLongOrNull() ?: return few
    return when {
        n % 10 == 1L && n % 100 != 11L -> one
        n % 10 in 2..4 && n % 100 !in 12..14 -> few
        else -> many
    }
}
