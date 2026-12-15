package com.nutritrack.shared.label

import com.nutritrack.shared.barcode.UserProductService

/** One of the four values of "Add from label". */
enum class LabelField { KCAL, FAT, CARBS, PROTEIN }

/**
 * How "Add from label" is laid out for the label in the user's hand (UX foundation 3.4): the four values in the
 * order the label prints them, and whether they are typed per serving or per 100 g.
 *
 * - A US Nutrition Facts label: Calories, Total Fat, Total Carbohydrate, Protein; values per serving.
 * - A Russian label («Пищевая ценность в 100 г»): белки, жиры, углеводы, then энергетическая ценность; per 100 g.
 */
object LabelLayout {
    private val US_ORDER = listOf(LabelField.KCAL, LabelField.FAT, LabelField.CARBS, LabelField.PROTEIN)
    private val RU_ORDER = listOf(LabelField.PROTEIN, LabelField.FAT, LabelField.CARBS, LabelField.KCAL)

    /** @param languageTag the app's language, "en" or "ru" (a region is ignored) */
    fun order(languageTag: String): List<LabelField> = if (russian(languageTag)) RU_ORDER else US_ORDER

    fun defaultBasis(languageTag: String): UserProductService.Basis =
        if (russian(languageTag)) UserProductService.Basis.PER_100 else UserProductService.Basis.PER_SERVING

    private fun russian(languageTag: String): Boolean = languageTag.lowercase().startsWith("ru")
}
