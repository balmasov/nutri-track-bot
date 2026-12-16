package com.nutritrack.shared.food.search

import com.nutritrack.shared.barcode.UserProductService
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.label.LabelInput
import com.nutritrack.shared.label.ServingInput
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.Fixtures.BANANA_FOUNDATION
import com.nutritrack.shared.support.Fixtures.BANANA_SR
import com.nutritrack.shared.support.Fixtures.BUCKWHEAT_COOKED
import com.nutritrack.shared.support.Fixtures.BUCKWHEAT_DRY
import com.nutritrack.shared.support.Fixtures.CHICKEN_RAW
import com.nutritrack.shared.support.Fixtures.CHICKEN_ROASTED
import com.nutritrack.shared.support.Fixtures.RICE_COOKED
import com.nutritrack.shared.support.Fixtures.RICE_RAW
import com.nutritrack.shared.support.testCore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class FoodSearchServiceTest {
    private val core = testCore().also(Fixtures::seed)
    private val search = core.search

    private fun ids(query: String, limit: Int = 5) = search.search(query, limit).map { it.id }
    private fun hits(query: String, limit: Int = 5) = search.referenceFoods(SearchQuery.parse(query), limit)

    @Test
    fun aStateWordRanksThatStateFirst() {
        assertEquals(listOf(RICE_COOKED, RICE_RAW), ids("rice cooked"))
        assertEquals(listOf(RICE_RAW, RICE_COOKED), ids("raw rice"))
    }

    @Test
    fun russianQueriesMatchTheAliasesWithAnyEnding() {
        val exact = hits("гречка")
        assertEquals(setOf(BUCKWHEAT_DRY, BUCKWHEAT_COOKED), exact.map { it.food.id }.toSet())
        assertTrue(exact.all { it.match == FoodHit.ALIAS_EXACT })
        // "гречки", "гречку": the same word in another case
        assertEquals(setOf(BUCKWHEAT_DRY, BUCKWHEAT_COOKED), hits("гречки").map { it.food.id }.toSet())
        assertTrue(hits("гречку").all { it.match == FoodHit.ALIAS })
        // "гречка варёная": the state word is a preference, the boiled/cooked one is a confident pick
        val boiled = SearchQuery.parse("гречка варёная")
        val picked = FoodMatchPicker.pick(search.referenceFoods(boiled, 5), boiled.desiredState)
        assertEquals(BUCKWHEAT_COOKED, picked?.food?.id)
        assertEquals(listOf(CHICKEN_RAW), ids("куриная грудка сырая").take(1))
        assertEquals(listOf(CHICKEN_ROASTED, CHICKEN_RAW), ids("куриной грудки жареная"))
    }

    @Test
    fun englishPluralsAndNearDuplicatesCollapse() {
        // "Bananas, raw" (SR Legacy) and "Banana, raw" (Foundation) are one food: the Foundation one stays
        assertEquals(listOf(BANANA_FOUNDATION), ids("bananas"))
        assertEquals(listOf(BANANA_FOUNDATION), ids("banana"))
        assertTrue(BANANA_SR !in ids("banana raw"))
    }

    @Test
    fun withoutAStateBothRawAndCookedAreOnTheFirstPage() {
        val page = hits("chicken breast", 2)
        assertEquals(setOf(PrepState.RAW, PrepState.COOKED), page.map { it.food.state }.toSet())
    }

    @Test
    fun qualifiersTheQueryDoesNotNameRankLower() {
        assertEquals(listOf(Fixtures.APRICOTS_RAW, Fixtures.APRICOTS_DRIED), ids("apricots"))
        assertEquals(Fixtures.APRICOTS_DRIED, ids("dried apricots").first())
    }

    @Test
    fun categoryPrefixedNamesAreHeadedByTheirSecondSegment() {
        val salmon = hits("salmon")
        assertEquals(Fixtures.SALMON_RAW, salmon.first().food.id)
        assertEquals(FoodHit.ALIAS_EXACT, salmon.first().match)
        assertEquals(FoodHit.NAME_HEAD, FoodRanker.nameMatch(SearchQuery.parse("salmon atlantic"), "Fish, salmon, Atlantic, wild, raw"))
        assertEquals(FoodHit.NAME, FoodRanker.nameMatch(SearchQuery.parse("wild"), "Fish, salmon, Atlantic, wild, raw"))
    }

    @Test
    fun misspellingsFallBackToTrigrams() {
        val fuzzy = hits("buckwheet")
        assertTrue(fuzzy.isNotEmpty() && fuzzy.all { it.match == FoodHit.FUZZY })
        assertEquals(setOf(BUCKWHEAT_DRY, BUCKWHEAT_COOKED), fuzzy.map { it.food.id }.toSet())
        assertTrue(hits("гречкаа").map { it.food.id }.containsAll(listOf(BUCKWHEAT_DRY, BUCKWHEAT_COOKED)))
        assertEquals(emptyList(), hits("zzzz"))
    }

    @Test
    fun brandedFoodsOnlyForABrandWordOrPackaged() {
        assertEquals(emptyList(), ids("granola"))
        assertEquals(listOf(Fixtures.GRANOLA), ids("nature valley granola"))
        assertEquals(listOf(Fixtures.GRANOLA), ids("packaged granola"))
        assertEquals(listOf(Fixtures.COLA), ids("coca-cola"))
    }

    @Test
    fun aBrandedFoodLoggedBeforeIsFoundByItsNameWithoutABrandWord() {
        // Found on a phone (S3-02): offline, "parmesan" found nothing although BelGioioso Parmesan was in Recent. The
        // phone has no brand words without the packs, and the offline mode promises the foods used before.
        assertEquals(emptyList(), ids("granola"))
        val logged = core.diary.logFood(Fixtures.GRANOLA, 51.0, Meal.BREAKFAST)

        assertEquals(listOf(Fixtures.GRANOLA), ids("granola"))
        assertEquals(listOf(Fixtures.GRANOLA), ids("crunch"))
        assertEquals(FoodSearchResult.Type.REFERENCE_FOOD, search.search("granola", 5).single().type)
        // With a brand word the branded search finds it too: listed once.
        assertEquals(listOf(Fixtures.GRANOLA), ids("nature valley granola"))
        assertTrue(Fixtures.GRANOLA !in ids("rice"))

        // A deleted entry no longer counts; an ingredient of a recipe does.
        core.diary.delete(logged.entries.map { it.id })
        assertEquals(emptyList(), ids("granola"))
        core.recipes.start("Granola bowl")
        core.recipes.addIngredient(Fixtures.GRANOLA, 60.0)
        assertEquals(listOf(Fixtures.GRANOLA), ids("granola"))
    }

    @Test
    fun theUsersRecipesComeFirst() {
        core.recipes.start("Buckwheat with chicken")
        core.recipes.addIngredient(BUCKWHEAT_DRY, 200.0)
        core.recipes.finishIngredients()
        core.recipes.finishCooking(600.0)
        val results = search.search("buckwheat", 5)
        assertEquals(FoodSearchResult.Type.USER_RECIPE, results.first().type)
        assertEquals("Buckwheat with chicken", results.first().name)
        assertTrue(results.drop(1).all { it.type == FoodSearchResult.Type.REFERENCE_FOOD })
        assertEquals(emptyList(), search.search("  ", 5))
    }

    @Test
    fun theUsersOwnProductsComeRightAfterTheirRecipes() {
        core.recipes.start("Buckwheat with chicken")
        core.recipes.addIngredient(BUCKWHEAT_DRY, 200.0)
        core.recipes.finishIngredients()
        core.recipes.finishCooking(600.0)
        val crackers = addFromLabel("4607001234560", "Buckwheat crackers Хлебцы")

        val results = search.search("buckwheat", 5)
        assertEquals(FoodSearchResult.Type.USER_RECIPE, results[0].type)
        assertEquals(FoodSearchResult.Type.USER_FOOD, results[1].type)
        assertEquals(crackers, results[1].id)
        assertEquals("Buckwheat crackers Хлебцы", results[1].name)
        assertEquals(FoodSource.USER, results[1].source)
        assertEquals(PrepState.AS_SOLD, results[1].state)
        assertEquals(380.0, results[1].kcalPer100)
        assertTrue(results.drop(2).all { it.type == FoodSearchResult.Type.REFERENCE_FOOD })
        assertTrue(results.drop(2).isNotEmpty())

        // Any word of the name, the start of a word, Russian too; a word that is not in the name finds nothing.
        assertEquals(listOf(crackers), ids("crack"))
        assertEquals(listOf(crackers), ids("хлебцы"))
        assertEquals(listOf(crackers), ids("buckwheat crackers").take(1))
        assertTrue(crackers !in ids("rice"))
    }

    @Test
    fun anOwnProductFoundBySearchCanBeARecipeIngredient() {
        val bread = addFromLabel("4607001234577", "Rye bread")
        val found = search.search("rye bread", 5).first()
        assertEquals(FoodSearchResult.Type.USER_FOOD, found.type)
        assertEquals(bread, found.id)
        core.recipes.start("Sandwich")
        val ingredient = assertNotNull(core.recipes.addIngredient(found.id, 60.0))
        assertEquals(bread, ingredient.foodId)
    }

    private fun addFromLabel(gtin: String, name: String): Long {
        val product = UserProductService.LabelProduct(
            gtin = gtin, name = name, serving = ServingInput.Serving(50.0, "g", "50 g"),
            basis = UserProductService.Basis.PER_100, values = LabelInput.Values(380.0, 3.0, 75.0, 12.0),
        )
        return assertIs<UserProductService.Saved>(core.userProducts.submit(product)).foodId
    }
}
