package com.nutritrack.app.ui.recipes

import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.recipe.ListedRecipe
import com.nutritrack.shared.recipe.Recipe
import com.nutritrack.shared.recipe.VersionStatus
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Recipes list: the unfinished version on top, and what a recipe's row shows. Times are in the user's zone. */
class RecipesStateTest {
    private val zone = TimeZone.of("UTC+3")
    private val recipe = Recipe(1, "Buckwheat with chicken", archived = false)

    @Test
    fun theVersionThatIsCookingSaysSinceWhenAndOpensItsWeight() {
        val unfinished = UnfinishedRecipe.of(RecipeFixtures.unfinished(VersionStatus.COOKING), ingredientCount = 2, zone = zone)
        assertTrue(unfinished.cooking)
        // 11:20 UTC is 14:20 for this user.
        assertEquals(LocalDateTime(2026, 12, 5, 14, 20), unfinished.since)
        assertEquals(BuilderStep.COOKED_WEIGHT, unfinished.resumeAt)
        assertTrue(unfinished.amountsEditable)
    }

    @Test
    fun aDraftIsContinuedAtItsIngredients() {
        val draft = UnfinishedRecipe.of(RecipeFixtures.unfinished(VersionStatus.DRAFT), ingredientCount = 2, zone = zone)
        assertFalse(draft.cooking)
        assertNull(draft.since)
        assertEquals(BuilderStep.INGREDIENTS, draft.resumeAt)
        assertFalse(draft.amountsEditable)
    }

    @Test
    fun aWeightOnlyCookingHasNoAmountsToChange() {
        val weightOnly = UnfinishedRecipe.of(RecipeFixtures.unfinished(VersionStatus.COOKING), ingredientCount = 0, zone = zone)
        assertFalse(weightOnly.amountsEditable)
        assertEquals(BuilderStep.COOKED_WEIGHT, weightOnly.resumeAt)
    }

    @Test
    fun aCookingFromBeforeTheTimeWasStoredCountsFromWhenItWasBegun() {
        val old = UnfinishedRecipe.of(RecipeFixtures.unfinished(VersionStatus.COOKING, cookingAt = null), ingredientCount = 2, zone = zone)
        assertEquals(LocalDateTime(2026, 12, 5, 13, 50), old.since)
    }

    @Test
    fun aRowShowsTheLatestCookingOnTheUsersDay() {
        val row = RecipeRow.of(ListedRecipe(recipe, RecipeFixtures.ready()), zone)
        assertEquals("Buckwheat with chicken", row.name)
        assertEquals(1758.0 / 18, assertNotNull(row.kcalPer100), 1e-9)
        // 22:30 UTC on the 5th is already the 6th for this user.
        assertEquals(LocalDate(2026, 12, 6), row.cookedOn)
        assertEquals(2.0, assertNotNull(row.yieldFactor), 1e-9)
        assertFalse(row.weightOnly)
        assertTrue(row.loggable)
    }

    @Test
    fun aWeightOnlyRecipeShowsItsYieldAndCannotBeLogged() {
        val row = RecipeRow.of(ListedRecipe(recipe, RecipeFixtures.ready(rawTotal = 100.0, cookedWeight = 270.0, weightOnly = true)), zone)
        assertTrue(row.weightOnly)
        assertNull(row.kcalPer100)
        assertEquals(2.7, assertNotNull(row.yieldFactor), 1e-9)
        assertFalse(row.loggable)
    }

    @Test
    fun theYieldNeedsBothWeights() {
        assertNull(RecipeFixtures.ready(rawTotal = null).yieldFactor())
        assertNull(RecipeFixtures.unfinished(VersionStatus.COOKING).yieldFactor())
    }

    @Test
    fun theListIsEmptyOnlyWithoutRecipesAndWithoutAnUnfinishedOne() {
        val today = LocalDate(2026, 12, 6)
        assertTrue(RecipesState(null, emptyList(), today, DisplayUnit.G).empty)
        val draft = UnfinishedRecipe.of(RecipeFixtures.unfinished(VersionStatus.DRAFT), 0, zone)
        assertFalse(RecipesState(draft, emptyList(), today, DisplayUnit.G).empty)
        val row = RecipeRow.of(ListedRecipe(recipe, RecipeFixtures.ready()), zone)
        assertFalse(RecipesState(null, listOf(row), today, DisplayUnit.G).empty)
    }

    @Test
    fun aVersionLineOfTheDetailScreenKeepsItsNumbers() {
        val ready = VersionLine.of(RecipeFixtures.ready(), zone)
        assertTrue(ready.ready)
        assertEquals(LocalDate(2026, 12, 6), ready.cookedOn)
        assertEquals(1800.0, ready.cookedGrams)
        assertNull(ready.since)
        val cooking = VersionLine.of(RecipeFixtures.unfinished(VersionStatus.COOKING), zone)
        assertFalse(cooking.ready)
        assertNull(cooking.cookedOn)
        assertEquals(LocalDateTime(2026, 12, 5, 14, 20), cooking.since)
    }
}
