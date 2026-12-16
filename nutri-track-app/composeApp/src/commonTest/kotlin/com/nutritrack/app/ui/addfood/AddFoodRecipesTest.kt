package com.nutritrack.app.ui.addfood

import com.nutritrack.app.ui.recipes.RecipeFixtures
import com.nutritrack.shared.recipe.ListedRecipe
import com.nutritrack.shared.recipe.Recipe
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Recipes tab of Add food (UX 3.2, U12): the recipes that can be logged, as the Recipes list orders them. */
class AddFoodRecipesTest {
    private val zone = TimeZone.of("UTC+3")

    @Test
    fun onlyRecipesWithCaloriesAreListedInTheirOrder() {
        val soup = ListedRecipe(Recipe(1, "Chicken soup", archived = false), RecipeFixtures.ready().copy(recipeId = 1))
        val weightOnly = ListedRecipe(
            Recipe(2, "Rice for the week", archived = false),
            RecipeFixtures.ready(rawTotal = 100.0, cookedWeight = 270.0, weightOnly = true).copy(recipeId = 2),
        )
        val buckwheat = ListedRecipe(Recipe(3, "Buckwheat with chicken", archived = false), RecipeFixtures.ready().copy(recipeId = 3))

        val rows = addFoodRecipeRows(listOf(soup, weightOnly, buckwheat), zone)

        assertEquals(listOf("Chicken soup", "Buckwheat with chicken"), rows.map { it.name })
        assertEquals(listOf(1L, 3L), rows.map { it.recipeId }) // a tap opens this recipe's portion sheet
        assertEquals(1758.0 / 18, rows.first().kcalPer100!!, 1e-9)
        assertEquals(LocalDate(2026, 12, 6), rows.first().cookedOn) // on the user's day
    }

    @Test
    fun noRecipesNoRows() {
        assertEquals(emptyList(), addFoodRecipeRows(emptyList(), zone))
    }
}
