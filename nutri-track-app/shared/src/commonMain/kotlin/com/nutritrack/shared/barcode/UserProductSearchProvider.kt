package com.nutritrack.shared.barcode

import com.nutritrack.shared.data.FoodRepository
import com.nutritrack.shared.food.model.FoodItem
import com.nutritrack.shared.food.search.FoodSearchResult
import com.nutritrack.shared.food.search.SearchQuery
import com.nutritrack.shared.food.search.UserFoodSearchProvider

/**
 * The user's own products (added from a label, `source = user`) in food search. Registered after the recipes, so
 * they come right after the user's recipes and before reference foods, on the phone and therefore online and offline
 * alike. A product matches when every query word is a word (or the start of a word) of its brand and name, the rule
 * of the recipes; exact names rank first, then the newest. The result id is the food id, so the product opens,
 * logs and becomes a recipe ingredient like any food.
 */
class UserProductSearchProvider(private val foods: FoodRepository) : UserFoodSearchProvider {

    override fun search(query: SearchQuery, limit: Int): List<FoodSearchResult> {
        if (query.isEmpty || limit <= 0) return emptyList()
        return foods.userFoods()
            .filter { matches(text(it), query) }
            .sortedBy { if (SearchQuery.normalize(it.name) == query.text) 0 else 1 }
            .take(limit)
            .map(::toResult)
    }

    private companion object {
        fun text(food: FoodItem): String = listOfNotNull(food.brand, food.name).joinToString(" ")

        fun matches(text: String, query: SearchQuery): Boolean {
            val words = SearchQuery.normalize(text).split(' ')
            return query.tokens.all { token -> words.any { it.startsWith(token) } }
        }

        fun toResult(food: FoodItem) = FoodSearchResult(
            FoodSearchResult.Type.USER_FOOD, food.id, food.name, food.brand, food.state, food.basisUnit, food.source,
            food.per100,
        )
    }
}
