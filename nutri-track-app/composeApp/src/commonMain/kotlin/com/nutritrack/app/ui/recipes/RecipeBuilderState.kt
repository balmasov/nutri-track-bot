package com.nutritrack.app.ui.recipes

import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.recipe.RecipeIngredient
import com.nutritrack.shared.recipe.RecipeMath
import com.nutritrack.shared.recipe.RecipeVersion
import com.nutritrack.shared.recipe.VersionStatus

/**
 * An ingredient as step 1 lists it.
 *
 * @param kcal energy of this amount; null when the food has no value
 * @param switchTo the state of the food's raw/cooked counterpart; null when it has none, and then there is no
 * raw ⇄ cooked switch
 * @param inRawWeight false for water and other zero-calorie foods, which do not count toward the raw weight
 */
internal data class IngredientLine(
    val id: Long,
    val foodId: Long,
    val name: String,
    val grams: Double,
    val state: PrepState,
    val kcal: Double?,
    val switchTo: PrepState?,
    val inRawWeight: Boolean,
) {
    /** The raw ⇄ cooked switch is shown only for a food that has a pair. */
    val canSwitch: Boolean get() = switchTo != null
}

/**
 * Step 1 of the builder: the ingredients of the unfinished version and their running total. Every number comes
 * from [RecipeMath] and the stored food values.
 *
 * @param rawTotalGrams the raw weight of the pot without zero-calorie ingredients; null while there is none
 * @param kcal energy so far: "at least" when an ingredient has no value
 */
internal data class RecipeBuilderState(
    val name: String,
    val status: VersionStatus,
    val lines: List<IngredientLine>,
    val rawTotalGrams: Double?,
    val kcal: RecipeMath.Partial,
    val unit: DisplayUnit,
) {
    /** The version waits for its cooked weight already ("Cook again", or opened from the weight step). */
    val cooking: Boolean get() = status == VersionStatus.COOKING

    /** "Start cooking" needs something in the pot. */
    val canStartCooking: Boolean get() = !cooking && lines.isNotEmpty()

    /** Nothing in the pot: the weight-only way (raw weight, pot, cooked weight; no calories) is offered. */
    val offersWeightOnly: Boolean get() = !cooking && lines.isEmpty()

    /** While it cooks the last ingredient stays: a pot that waits for its weight is not turned into an empty one. */
    fun canRemove(line: IngredientLine): Boolean = !cooking || lines.any { it.id != line.id }

    /** Water or another zero-calorie food is in the list: the total says that it is not in the raw weight. */
    val hasUncounted: Boolean get() = lines.any { !it.inRawWeight }

    companion object {
        /** @param counterparts for each ingredient food that has a raw/cooked pair, the state of the other side */
        fun of(
            version: RecipeVersion,
            ingredients: List<RecipeIngredient>,
            counterparts: Map<Long, PrepState>,
            unit: DisplayUnit,
        ): RecipeBuilderState {
            val weighed = ingredients.map(RecipeIngredient::weighed)
            return RecipeBuilderState(
                name = version.recipeName,
                status = version.status,
                lines = ingredients.map { i ->
                    IngredientLine(
                        id = i.id,
                        foodId = i.foodId,
                        name = i.foodName,
                        grams = i.grams,
                        state = i.state,
                        kcal = i.per100.forGrams(i.grams).kcal,
                        switchTo = counterparts[i.foodId],
                        inRawWeight = !i.weighed().zeroCalorie,
                    )
                },
                rawTotalGrams = RecipeMath.rawTotal(weighed),
                kcal = RecipeMath.kcalSoFar(weighed),
                unit = unit,
            )
        }
    }
}

/** The unfinished version for step 1, or null when there is none (it was saved or discarded meanwhile). */
internal fun NutriCore.loadBuilder(): RecipeBuilderState? {
    val version = recipes.current() ?: return null
    val ingredients = recipes.ingredients(version.id)
    val counterparts = ingredients.map { it.foodId }.distinct().mapNotNull { foodId ->
        val pair = rawCooked.variants(foodId) ?: return@mapNotNull null
        val other = if (pair.rawFoodId == foodId) pair.cookedFoodId else pair.rawFoodId
        foods.findById(other)?.let { foodId to it.state }
    }.toMap()
    return RecipeBuilderState.of(version, ingredients, counterparts, profiles.get().displayUnit)
}
