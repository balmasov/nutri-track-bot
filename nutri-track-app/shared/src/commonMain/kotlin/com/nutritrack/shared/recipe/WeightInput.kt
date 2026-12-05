package com.nutritrack.shared.recipe

import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.Units

/**
 * Parses weights typed in the recipe screens: `1830`, `1830 g`, `1 830 г`, `64.5 oz`, `1.8 kg`, `4 lb`. A number
 * without a unit is in the user's display unit (g or oz). [named] reads a cookware item: `Big pot 1250 g`.
 */
object WeightInput {
    const val POUND_GRAMS = 453.59237

    private const val NUMBER = "(\\d{1,3}(?: \\d{3})+|\\d{1,6})(?:[.,](\\d{1,3}))?"
    private const val UNIT = "(g|gr|grams?|г|гр|грамм(?:а|ов)?|kg|кг|oz|ounces?|унц(?:ия|ии|ий)?|lbs?|pounds?|фунт(?:а|ов)?)"
    private val WEIGHT = Regex("$NUMBER\\s*$UNIT?\\.?", RegexOption.IGNORE_CASE)
    private val NAMED = Regex("(.*?\\p{L}.*?)[\\s,:\\-–—]+($NUMBER\\s*$UNIT?\\.?)", RegexOption.IGNORE_CASE)
    private val SPACES = Regex("\\s+")

    /** A name followed by a weight. */
    data class Named(val name: String, val grams: Double)

    /** Grams of a typed weight; null unless the text is a positive weight. */
    fun grams(text: String?, displayUnit: DisplayUnit): Double? {
        if (text == null) return null
        val m = WEIGHT.matchEntire(text.trim().replace(SPACES, " ")) ?: return null
        val fraction = m.groups[2]?.value
        val number = (m.groupValues[1].replace(" ", "") + (fraction?.let { ".$it" } ?: "")).toDouble()
        val grams = toGrams(number, m.groups[3]?.value, displayUnit)
        return grams.takeIf { it > 0 }
    }

    /** "Big pot 1250 g" → ("Big pot", 1250). */
    fun named(text: String?, displayUnit: DisplayUnit): Named? {
        if (text == null) return null
        val m = NAMED.matchEntire(text.trim().replace(SPACES, " ")) ?: return null
        val name = m.groupValues[1].trim()
        if (name.isEmpty()) return null
        return grams(m.groupValues[2], displayUnit)?.let { Named(name, it) }
    }

    fun toGrams(number: Double, unit: String?, displayUnit: DisplayUnit): Double {
        if (unit == null) return Units.toGrams(number, displayUnit)
        val u = unit.lowercase()
        return when {
            u == "kg" || u == "кг" -> number * 1000
            u == "oz" || u.startsWith("ounce") || u.startsWith("унц") -> Units.ouncesToGrams(number)
            u.startsWith("lb") || u.startsWith("pound") || u.startsWith("фунт") -> number * POUND_GRAMS
            else -> number
        }
    }
}
