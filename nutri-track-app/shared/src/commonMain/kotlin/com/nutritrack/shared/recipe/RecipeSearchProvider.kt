package com.nutritrack.shared.recipe

import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.food.search.FoodSearchResult
import com.nutritrack.shared.food.search.SearchQuery
import com.nutritrack.shared.food.search.UserFoodSearchProvider

/**
 * The user's own recipes in food search (they come before reference foods): a recipe matches when every query
 * word is a word (or the start of a word) of its name. Exact names rank first. The result id is the recipe id.
 */
class RecipeSearchProvider(private val repository: RecipeRepository) : UserFoodSearchProvider {

    override fun search(query: SearchQuery, limit: Int): List<FoodSearchResult> =
        repository.activeRecipes()
            .filter { matches(it.recipe.name, query) }
            .sortedBy { if (exact(it.recipe.name, query)) 0 else 1 }
            .take(limit)
            .map { toResult(it.latest) }

    companion object {
        /** Every query word starts a word of the name. */
        fun matches(name: String, query: SearchQuery): Boolean {
            if (query.isEmpty) return false
            val words = SearchQuery.normalize(name).split(' ')
            return query.tokens.all { token -> words.any { it.startsWith(token) } }
        }

        /** The query is the recipe's name (state words aside). */
        fun exact(name: String, query: SearchQuery): Boolean = !query.isEmpty && SearchQuery.normalize(name) == query.text

        private fun toResult(v: RecipeVersion) = FoodSearchResult(
            FoodSearchResult.Type.USER_RECIPE, v.recipeId, v.recipeName, null, PrepState.COOKED, "g", FoodSource.USER,
            v.per100Cooked,
        )
    }
}
