package com.nutritrack.shared.data

import com.nutritrack.shared.db.Food
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.food.model.BrandedServing
import com.nutritrack.shared.food.model.FoodItem
import com.nutritrack.shared.food.model.FoodPortion
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.food.rawcooked.PairRow

/** Reads of the reference foods and the user's own products (`food` and its satellite tables). */
class FoodRepository(private val db: NutriDatabase) {
    private val q get() = db.foodQueries

    fun findById(id: Long): FoodItem? = q.foodById(id).executeAsOneOrNull()?.toItem()

    fun findByIds(ids: Collection<Long>): List<FoodItem> =
        if (ids.isEmpty()) emptyList() else ids.chunked(CHUNK).flatMap { q.foodsByIds(it).executeAsList() }.map { it.toItem() }

    /** A food of the reference database with this normalized GTIN (FDC Branded). */
    fun findByBarcode(gtin: String): FoodItem? = q.foodByBarcode(gtin).executeAsOneOrNull()?.toItem()

    /** A product the user added from its label for this normalized GTIN. */
    fun findUserProduct(gtin: String): FoodItem? = q.userProductByBarcode(gtin).executeAsOneOrNull()?.toItem()

    /** Where a product of the user's came from: null = typed from its label, "off" = copied from Open Food Facts. */
    fun userProductOrigin(foodId: Long): String? = q.userBarcodeOriginOf(foodId).executeAsOneOrNull()?.origin

    fun portions(foodId: Long): List<FoodPortion> = q.portions(foodId).executeAsList()
        .map { FoodPortion(it.id, it.description, it.gram_weight, it.is_default != 0L) }

    fun defaultPortion(foodId: Long): FoodPortion? = portions(foodId).firstOrNull { it.isDefault }

    fun brandedServing(foodId: Long): BrandedServing? = q.brandedServing(foodId).executeAsOneOrNull()?.let {
        BrandedServing(it.serving_size, it.serving_unit, it.household_text,
            Nutrients(it.kcal, it.protein, it.fat, it.carbs), it.package_size)
    }

    // --- search candidates (a superset; FoodRanker decides what matches) --------------------------------

    fun genericCandidates(pattern: String): List<FoodItem> = q.genericCandidates(pattern).executeAsList().map { it.toItem() }

    fun aliasCandidates(pattern: String): List<Pair<Long, String>> =
        q.aliasCandidates(pattern).executeAsList().map { it.food_id to it.alias }

    fun fuzzyNames(): List<Pair<Long, String>> = q.fuzzyNames().executeAsList().map { it.id to it.search_name }

    fun fuzzyAliases(): List<Pair<Long, String>> = q.fuzzyAliases().executeAsList().map { it.food_id to it.alias }

    fun brandedCandidates(pattern: String, limit: Int): List<FoodItem> =
        q.brandedCandidates(pattern, limit.toLong()).executeAsList().map { it.toItem() }

    /** The user's own products (`source = user`), newest first. */
    fun userFoods(): List<FoodItem> = q.userFoods().executeAsList().map { it.toItem() }

    /** Branded foods in the user's diary (entries not deleted) or recipes, newest first. */
    fun usedBrandedFoods(): List<FoodItem> = q.usedBrandedFoods().executeAsList().map { it.toItem() }

    fun containsAnyBrandWord(phrases: Collection<String>): Boolean =
        phrases.isNotEmpty() && q.countBrandWords(phrases).executeAsOne() > 0

    // --- raw/cooked pairs ---------------------------------------------------------------------------------

    /** Pairs of the food (either side) between active, not superseded foods, whether or not the yield is known. */
    fun pairsOfFood(foodId: Long): List<PairRow> = q.pairsOfFood(foodId).executeAsList()
        .map { PairRow(it.id, it.raw_food_id, it.cooked_food_id, it.method, it.yield_factor, it.source) }

    /** Pairs of the food (either side) with a known yield. */
    fun pairsWithYield(foodId: Long): List<PairRow> = q.pairsWithYield(foodId).executeAsList()
        .map { PairRow(it.id, it.raw_food_id, it.cooked_food_id, it.method, it.yield_factor, it.source) }

    companion object {
        /** SQLite's default limit of host parameters is 999. */
        private const val CHUNK = 500

        fun Food.toItem(): FoodItem = FoodItem(
            id = id,
            source = FoodSource.fromDb(source),
            sourceRef = source_ref,
            name = name_en,
            brand = brand,
            state = PrepState.fromDb(state),
            cookingMethod = cooking_method,
            basisUnit = basis_unit,
            per100 = Nutrients(kcal_100g, protein_100g, fat_100g, carbs_100g, fiber_100g, sugars_100g, sodium_mg_100g),
            energyNutrientId = energy_nutrient_id?.toInt(),
            confidence = confidence.toInt(),
            generic = is_generic != 0L,
            energyDense = energy_dense != 0L,
        )
    }
}
