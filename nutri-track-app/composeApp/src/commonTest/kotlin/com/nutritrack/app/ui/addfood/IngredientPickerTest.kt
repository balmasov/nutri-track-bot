package com.nutritrack.app.ui.addfood

import com.nutritrack.shared.diary.model.RepeatCandidate
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.food.search.FoodSearchResult
import com.nutritrack.shared.food.source.FoodSearchState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Add food as the picker of recipe ingredients: a food or a scanned product can be an ingredient (an Open Food Facts
 * product is copied into the user's products when picked), a recipe cannot.
 */
class IngredientPickerTest {
    private fun result(type: FoodSearchResult.Type, id: Long, name: String, source: FoodSource = FoodSource.FDC_FOUNDATION) =
        FoodSearchResult(type, id, name, null, PrepState.RAW, "g", source, Nutrients(120.0, 22.5, 2.6, 0.0))

    private val recipe = result(FoodSearchResult.Type.USER_RECIPE, 1, "Chicken soup", FoodSource.USER)
    private val ownFood = result(FoodSearchResult.Type.USER_FOOD, 2, "Chicken from the market", FoodSource.USER)
    private val chicken = result(FoodSearchResult.Type.REFERENCE_FOOD, 3, "Chicken, breast, raw")

    @Test
    fun recipesAreNotOfferedAsIngredients() {
        assertEquals(listOf(ownFood, chicken), pickableResults(listOf(recipe, ownFood, chicken)))
    }

    @Test
    fun aSearchThatFindsOnlyRecipesFindsNothingToPick() {
        val found = FoodSearchState("chicken", listOf(recipe), FoodSearchState.Server.ANSWERED)
        assertFalse(SearchNotes.of(found).nothingFound)
        assertTrue(SearchNotes.of(found.copy(results = pickableResults(found.results))).nothingFound)
    }

    @Test
    fun foodsAndScannedProductsOfRecentAndFrequentCanBeAdded() {
        val food = RepeatCandidate(entryId = 1, foodId = 3, recipeId = null, description = "Chicken, breast, raw", grams = 150.0, count = 4)
        val scanned = RepeatCandidate(entryId = 2, foodId = null, recipeId = null, description = "Yogurt", grams = 125.0, count = 2, offCode = "4006040000000")
        val soup = RepeatCandidate(entryId = 3, foodId = null, recipeId = 1, description = "Chicken soup", grams = 300.0, count = 5)
        assertEquals(listOf(food, scanned), pickableCandidates(listOf(food, scanned, soup)))
    }
}
