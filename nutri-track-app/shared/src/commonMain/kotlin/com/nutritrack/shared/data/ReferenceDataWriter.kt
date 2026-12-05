package com.nutritrack.shared.data

import com.nutritrack.shared.db.Food
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.food.model.FoodItem
import com.nutritrack.shared.food.model.Gtin
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.search.SearchQuery
import com.nutritrack.shared.lite.EnergyDensity

/**
 * Writes reference data into the local database: foods, portions, label servings, barcodes, aliases, raw/cooked
 * pairs and brand words. Used to build the bundled food database and by tests; the numbers always come from the
 * source data (FDC, OFF, labels), never from code.
 */
class ReferenceDataWriter(private val db: NutriDatabase, private val energyDenseKcal: Double = EnergyDensity.DEFAULT_KCAL) {
    private val q get() = db.foodQueries

    fun <T> transaction(body: ReferenceDataWriter.() -> T): T = db.transactionWithResult { body() }

    /** Inserts [food] with its id; [water100] is used to derive yields, not shown. */
    fun food(food: FoodItem, water100: Double? = null, active: Boolean = true, supersededBy: Long? = null) {
        val n = food.per100
        q.insertFood(
            Food(
                id = food.id, source = food.source.dbValue, source_ref = food.sourceRef, name_en = food.name,
                brand = food.brand, search_name = SearchQuery.normalize(listOfNotNull(food.brand, food.name).joinToString(" ")),
                state = food.state.dbValue, cooking_method = food.cookingMethod, basis_unit = food.basisUnit,
                kcal_100g = n.kcal, protein_100g = n.protein, fat_100g = n.fat, carbs_100g = n.carbs,
                fiber_100g = n.fiber, sugars_100g = n.sugars, sodium_mg_100g = n.sodiumMg, water_100g = water100,
                energy_nutrient_id = food.energyNutrientId?.toLong(), confidence = food.confidence.toLong(),
                is_generic = food.generic.toLong(),
                energy_dense = EnergyDensity.energyDense(n.kcal, energyDenseKcal).toLong(),
                superseded_by = supersededBy, active = active.toLong(),
            ),
        )
    }

    fun portion(foodId: Long, description: String, gramWeight: Double, isDefault: Boolean = false, seq: Long? = null) {
        q.insertPortion(foodId, description, gramWeight, isDefault.toLong(), seq)
    }

    fun brandedServing(
        foodId: Long, servingSize: Double?, servingUnit: String?, householdText: String?, perServing: Nutrients,
        packageSize: Double? = null,
    ) {
        q.insertBrandedServing(foodId, servingSize, servingUnit, householdText, perServing.kcal, perServing.protein,
            perServing.fat, perServing.carbs, packageSize)
    }

    /** Links a barcode (any GTIN form; stored normalized) to a food. */
    fun barcode(gtin: String, foodId: Long) {
        val normalized = Gtin.normalize(gtin) ?: throw IllegalArgumentException("Not a barcode: $gtin")
        q.insertBarcode(normalized, foodId)
    }

    /** A reviewed synonym ("гречка" for buckwheat groats), stored normalized. */
    fun alias(foodId: Long, lang: String, alias: String) {
        q.insertAlias(foodId, lang, SearchQuery.normalize(alias))
    }

    fun rawCookedPair(rawFoodId: Long, cookedFoodId: Long, method: String?, yieldFactor: Double?, source: String) {
        q.insertPair(rawFoodId, cookedFoodId, method, yieldFactor, source)
    }

    fun brandWord(word: String) {
        q.insertBrandWord(SearchQuery.normalize(word))
    }
}

internal fun Boolean.toLong(): Long = if (this) 1L else 0L
