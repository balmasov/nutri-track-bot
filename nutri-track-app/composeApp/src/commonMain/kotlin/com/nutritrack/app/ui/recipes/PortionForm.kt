package com.nutritrack.app.ui.recipes

import com.nutritrack.app.ui.format.AmountParser
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.recipe.RecipeService
import com.nutritrack.shared.recipe.RecipeVersion

/** How a portion of a pot is given (UX foundation 3.3, recipe variant). */
enum class PortionInput {
    /** Grams of the cooked dish, as weighed on the plate. */
    COOKED,

    /** A part of the whole pot: ½, ⅓, ¼ or any other. */
    PART,

    /** Grams "as raw": the share of the pot that this much of the raw ingredients is. */
    RAW,
}

/** The parts of the pot offered as chips. */
enum class PotPart(val fraction: Double, val symbol: String) {
    HALF(1.0 / 2, "½"),
    THIRD(1.0 / 3, "⅓"),
    QUARTER(1.0 / 4, "¼"),
}

/**
 * The portion sheet of a recipe: what is typed becomes a [RecipeService.Portion] of [version] through the domain's
 * own formulas, and its values are the ones the diary would store.
 */
internal data class PortionForm(val version: RecipeVersion) {
    /** "As raw" needs the raw weight of the pot. */
    val inputs: List<PortionInput> =
        if ((version.rawTotalGrams ?: 0.0) > 0) PortionInput.entries else listOf(PortionInput.COOKED, PortionInput.PART)

    private val usable: Boolean get() = version.loggable && (version.cookedWeightGrams ?: 0.0) > 0

    /**
     * The portion for what is typed, or null while it is not an amount that can be logged.
     *
     * @param grams the typed weight, for [PortionInput.COOKED] and [PortionInput.RAW]
     * @param part the part of the pot, for [PortionInput.PART]: more than nothing, at most the whole pot
     */
    fun portion(input: PortionInput, grams: Double?, part: Double?): RecipeService.Portion? {
        if (!usable || input !in inputs) return null
        return when (input) {
            PortionInput.COOKED -> grams?.takeIf { it > 0 }?.let { RecipeService.cooked(version, it) }
            PortionInput.PART -> part?.takeIf { it > 0 && it <= 1 }?.let { RecipeService.fraction(version, it) }
            PortionInput.RAW -> grams?.takeIf { it > 0 }?.let { RecipeService.raw(version, it) }
        }
    }

    /** The values the diary stores for [portion]; unknown values stay null. */
    fun nutrients(portion: RecipeService.Portion, meal: Meal): Nutrients =
        DiaryService.recipeEntry(version, portion.cookedGrams, meal, null).nutrients

    companion object {
        /**
         * A part of the pot as typed: "1/5", "2/3", "0.2" or "0,25". Null when it is not a part of one pot
         * (nothing, more than the whole, or not a number).
         */
        fun parsePart(text: String): Double? {
            val pieces = text.split('/')
            val value = when (pieces.size) {
                1 -> AmountParser.parse(pieces[0])
                2 -> {
                    val top = AmountParser.parse(pieces[0])
                    val bottom = AmountParser.parse(pieces[1])
                    if (top == null || bottom == null || bottom <= 0) null else top / bottom
                }
                else -> null
            }
            return value?.takeIf { it > 0 && it <= 1 }
        }

        /** What the field for a part keeps of the typed text: digits, one decimal separator per number, one "/". */
        fun sanitizePart(input: String): String {
            val pieces = input.filter { it in '0'..'9' || it == ',' || it == '.' || it == '/' }.split('/')
            return pieces.take(2).joinToString("/") { AmountParser.sanitize(it) }
        }
    }
}
