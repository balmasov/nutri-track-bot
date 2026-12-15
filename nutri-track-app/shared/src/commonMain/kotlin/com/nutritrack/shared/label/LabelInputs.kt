package com.nutritrack.shared.label

import com.nutritrack.shared.diary.model.Units
import com.nutritrack.shared.util.TextNumbers
import com.nutritrack.shared.util.roundHalfUp
import kotlin.math.abs
import kotlin.math.max

/**
 * Plausibility check of label values: energy from the macros with the general Atwater factors (4 kcal/g protein
 * and carbohydrate, 9 kcal/g fat) must be within max(15 % of the stated kcal, 20 kcal) of the stated kcal. Catches
 * typos; the user may save anyway ("user-confirmed").
 */
object AtwaterCheck {
    const val PROTEIN_KCAL_PER_G = 4.0
    const val CARBS_KCAL_PER_G = 4.0
    const val FAT_KCAL_PER_G = 9.0
    const val RELATIVE_TOLERANCE = 0.15
    const val ABSOLUTE_TOLERANCE_KCAL = 20.0

    /** @param computedKcal 4P + 4C + 9F */
    data class Result(val passed: Boolean, val statedKcal: Double, val computedKcal: Double, val tolerance: Double) {
        val difference: Double get() = abs(computedKcal - statedKcal)
    }

    fun check(kcal: Double, protein: Double, fat: Double, carbs: Double): Result {
        val computed = PROTEIN_KCAL_PER_G * protein + CARBS_KCAL_PER_G * carbs + FAT_KCAL_PER_G * fat
        val tolerance = max(RELATIVE_TOLERANCE * kcal, ABSOLUTE_TOLERANCE_KCAL)
        return Result(abs(computed - kcal) <= tolerance, kcal, computed, tolerance)
    }
}

/**
 * Parses the four numbers a user types from a US Nutrition Facts label:
 * - four bare numbers in label order: Calories, Total Fat, Total Carbohydrate, Protein (`230 8 37 3`,
 *   `230, 8, 37, 3`, `230/8/37/3`);
 * - labelled values in any order: `230 kcal fat 8 carbs 37 protein 3`, `p3 f8 c37 230`, `230 ккал б3 ж8 у37`;
 *   an unlabelled number is the calories.
 *
 * Decimal commas are accepted. Null unless all four values are present and non-negative.
 */
object LabelInput {
    /** Values as typed (per serving or per 100 g, whichever the user chose). */
    data class Values(val kcal: Double, val fat: Double, val carbs: Double, val protein: Double)

    private const val NUMBER = "(\\d{1,4}(?:[.,]\\d{1,2})?)"
    private val LABELLED = Regex(
        "(kcal|calories|cal|ккал|кал|калори[йия]|protein|prot|p|белк[иа]|белок|б|fat|f|total fat|жир[ыа]?|ж" +
            "|carbs?|carbohydrates?|total carbohydrate|c|углевод[ыа]?|у)\\s*[:=]?\\s*$NUMBER" +
            "|$NUMBER\\s*(kcal|cal|ккал|кал|g|г)?",
        RegexOption.IGNORE_CASE,
    )
    private val BARE = Regex("\\s*$NUMBER(?:\\s*[,;/\\s]\\s*$NUMBER){3}\\s*")
    private val NUMBER_ONLY = Regex(NUMBER)

    fun parse(text: String?): Values? {
        if (text.isNullOrBlank()) return null
        val input = text.trim().lowercase()
        if (BARE.matches(input)) {
            val numbers = NUMBER_ONLY.findAll(input).map { TextNumbers.parse(it.groupValues[1]) }.toList()
            return if (numbers.size == 4) Values(numbers[0], numbers[1], numbers[2], numbers[3]) else null
        }
        var kcal: Double? = null
        var protein: Double? = null
        var fat: Double? = null
        var carbs: Double? = null
        for (m in LABELLED.findAll(input)) {
            val label = m.groups[1]?.value
            if (label != null) {
                val value = TextNumbers.parse(m.groupValues[2])
                when {
                    label.startsWith("k") || label.startsWith("cal") || label.startsWith("кал") || label.startsWith("кк") -> kcal = value
                    label.startsWith("p") || label.startsWith("б") -> protein = value
                    label.startsWith("f") || label.startsWith("total f") || label.startsWith("ж") -> fat = value
                    else -> carbs = value
                }
            } else {
                val unit = m.groups[4]?.value
                if (unit == null || (unit != "g" && unit != "г")) {
                    if (kcal != null) return null // two unlabelled numbers: ambiguous
                    kcal = TextNumbers.parse(m.groupValues[3])
                }
            }
        }
        if (kcal == null || protein == null || fat == null || carbs == null) return null
        return Values(kcal, fat, carbs, protein)
    }
}

/**
 * Parses a label serving size: `40 g`, `1.4 oz`, `240 ml`, `8 fl oz`, or the household text as printed
 * (`1/4 cup (40g)`, `1 can (355 mL)`): the last weight or volume in the text is used, ounces converted to grams and
 * fluid ounces to millilitres. A bare number is grams. When the serving is a volume and the label also prints its
 * weight (`1 tbsp (15 g / 14 ml)`), that weight is kept too ([grams]).
 */
object ServingInput {
    /** Size in [unit] (`g` or `ml`); [text] is what the user typed; [grams]: the weight of an ml serving, if printed. */
    data class Serving(val size: Double, val unit: String, val text: String, val grams: Double? = null)

    private val AMOUNT = Regex(
        "(\\d{1,4}(?:[.,]\\d{1,2})?)\\s*(fl\\.?\\s*oz|oz|ounces?|унц(?:ия|ии|ий)?|g|gr|grams?|г|гр|грамм(?:а|ов)?" +
            "|ml|мл|milliliters?|millilitres?)(?![\\p{L}])",
        RegexOption.IGNORE_CASE,
    )
    private val BARE = Regex("\\s*(\\d{1,4}(?:[.,]\\d{1,2})?)\\s*")
    private val UNIT_NOISE = Regex("[\\s.]")

    fun parse(text: String?): Serving? {
        if (text.isNullOrBlank()) return null
        val input = text.trim()
        BARE.matchEntire(input)?.let {
            val grams = TextNumbers.parse(it.groupValues[1])
            return if (grams > 0) Serving(grams, "g", "$input g") else null
        }
        var last: Serving? = null
        var weight: Double? = null
        for (m in AMOUNT.findAll(input)) {
            val value = TextNumbers.parse(m.groupValues[1])
            val unit = m.groupValues[2].lowercase().replace(UNIT_NOISE, "")
            last = when {
                unit.startsWith("floz") -> Serving(Units.fluidOuncesToMl(value), "ml", input)
                unit == "oz" || unit.startsWith("ounce") || unit.startsWith("унц") -> Serving(Units.ouncesToGrams(value), "g", input)
                unit == "ml" || unit == "мл" || unit.startsWith("milli") -> Serving(value, "ml", input)
                else -> Serving(value, "g", input)
            }
            if (last.unit == "g") weight = last.size
        }
        if (last == null || last.size <= 0 || last.size > 5000) return null
        val grams = weight?.takeIf { last.unit == "ml" && it > 0 && it <= 5000 }?.let { roundHalfUp(it * 10) / 10.0 }
        return Serving(roundHalfUp(last.size * 10) / 10.0, last.unit, last.text, grams)
    }
}
