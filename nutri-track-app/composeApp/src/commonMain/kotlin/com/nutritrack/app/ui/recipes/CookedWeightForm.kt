package com.nutritrack.app.ui.recipes

import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.recipe.RecipeMath
import com.nutritrack.shared.recipe.VersionStatus

/**
 * Step 3 of the builder: the scale reading and the pot's weight that is taken off it. The subtraction is
 * [RecipeMath.cookedWeightOrNull], the same one the domain saves with.
 *
 * @param potName the chosen pot, or null when the food is weighed without one
 * @param tareGrams the pot's empty weight; null without a pot
 * @param hasIngredients false for a weight-only cooking, which has no amounts to go back to
 */
internal data class CookedWeightForm(
    val recipeName: String,
    val potName: String?,
    val tareGrams: Double?,
    val hasIngredients: Boolean,
    val unit: DisplayUnit,
) {
    /** What a scale reading means. */
    sealed interface Reading {
        /** Nothing usable is typed yet. */
        data object Empty : Reading

        /** The reading is not more than the empty pot: the scale or the pot is wrong. */
        data class NotAbovePot(val tareGrams: Double) : Reading

        /** The weight of the food itself. */
        data class Food(val grams: Double) : Reading
    }

    fun read(scaleGrams: Double?): Reading {
        if (scaleGrams == null || scaleGrams <= 0) return Reading.Empty
        val food = RecipeMath.cookedWeightOrNull(scaleGrams, tareGrams)
        return when {
            food != null -> Reading.Food(food)
            tareGrams != null -> Reading.NotAbovePot(tareGrams)
            else -> Reading.Empty
        }
    }

    /**
     * The pot's weight to name in the error under the field, or null for no error. Every number is below the pot
     * while it is being typed ("3" on the way to "3,580"), so the error waits until Save was asked for.
     */
    fun potError(scaleGrams: Double?, saveAsked: Boolean): Double? =
        (read(scaleGrams) as? Reading.NotAbovePot)?.tareGrams?.takeIf { saveAsked }

    /** The food weight to save, or null while the reading cannot be saved. */
    fun foodGrams(scaleGrams: Double?): Double? = (read(scaleGrams) as? Reading.Food)?.grams
}

/** Step 3 for the version that is cooking, or null when nothing is (a draft has no cooked weight yet). */
internal fun NutriCore.loadCookedWeight(): CookedWeightForm? {
    val version = recipes.current()?.takeIf { it.status == VersionStatus.COOKING } ?: return null
    val pot = recipes.currentCookware()?.let(recipes::cookware)
    return CookedWeightForm(
        recipeName = version.recipeName,
        potName = pot?.name,
        tareGrams = pot?.tareGrams,
        hasIngredients = recipes.ingredients(version.id).isNotEmpty(),
        unit = profiles.get().displayUnit,
    )
}
