package com.nutritrack.shared.food.search

import com.nutritrack.shared.data.FoodRepository
import com.nutritrack.shared.food.model.FoodItem

/**
 * Branded foods the user has logged or put in a recipe, found by any word of their brand and name. The search finds
 * other branded foods only for a brand word ([FoodSearchService]), and the brand words come with the packs: without
 * them, offline, a product logged yesterday was not found by its name although its data is on the phone. Registered
 * after the user's recipes and products. The results are reference foods, so the server's copy of the same food is
 * not added again.
 */
class UsedBrandedSearchProvider(private val foods: FoodRepository) : UserFoodSearchProvider {

    override fun search(query: SearchQuery, limit: Int): List<FoodSearchResult> {
        if (query.isEmpty || limit <= 0) return emptyList()
        return foods.usedBrandedFoods()
            .filter { matches(text(it), query) }
            .take(limit)
            .map(::toResult)
    }

    private companion object {
        fun text(food: FoodItem): String = listOfNotNull(food.brand, food.name).joinToString(" ")

        /** Every query word is a word, or the start of a word, of the brand and name: the rule of the user's products. */
        fun matches(text: String, query: SearchQuery): Boolean {
            val words = SearchQuery.normalize(text).split(' ')
            return query.tokens.all { token -> words.any { it.startsWith(token) } }
        }

        fun toResult(food: FoodItem) = FoodSearchResult(
            FoodSearchResult.Type.REFERENCE_FOOD, food.id, food.name, food.brand, food.state, food.basisUnit,
            food.source, food.per100,
        )
    }
}
