package com.nutritrack.shared.food.search

import com.nutritrack.shared.food.model.FoodItem
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState

/** A reference food found by a search, with its text-match bucket (higher is better). */
data class FoodHit(val food: FoodItem, val match: Int) {
    companion object {
        /** Exact alias match. */
        const val ALIAS_EXACT = 5

        /** All words match an alias. */
        const val ALIAS = 4

        /** All words match the name and the name starts with the first word. */
        const val NAME_HEAD = 3

        /** All words match the name. */
        const val NAME = 2

        /** Similar spelling (trigram). */
        const val FUZZY = 1
    }
}

/**
 * One line of a search result list: the user's own recipes or a reference food.
 *
 * @param per100   energy and macros per 100 g (per 100 ml if [basisUnit] is ml; per 100 g cooked for a recipe);
 *                 single values are null when unknown, the whole value is null for a weight-only recipe
 * @param onDevice false for a food our server found that is not on this phone yet (it is stored when opened)
 */
data class FoodSearchResult(
    val type: Type,
    val id: Long,
    val name: String,
    val brand: String?,
    val state: PrepState,
    val basisUnit: String,
    val source: FoodSource,
    val per100: Nutrients?,
    val onDevice: Boolean = true,
) {
    /** Energy per 100 g (100 ml), null if unknown. */
    val kcalPer100: Double? get() = per100?.kcal

    enum class Type { USER_FOOD, USER_RECIPE, REFERENCE_FOOD }
}

/** Source of the user's own foods and recipes; their results come first in [FoodSearchService.search]. */
fun interface UserFoodSearchProvider {
    fun search(query: SearchQuery, limit: Int): List<FoodSearchResult>
}
