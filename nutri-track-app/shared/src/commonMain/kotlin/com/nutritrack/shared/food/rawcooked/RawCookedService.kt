package com.nutritrack.shared.food.rawcooked

import com.nutritrack.shared.data.FoodRepository
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState

/**
 * Converts an amount of a food between its uncooked (raw/dry) and cooked state using the reference yield of
 * `raw_cooked_pair`. Used by recipes and yields.
 */
class RawCookedService(private val foods: FoodRepository) {

    /** The uncooked (raw/dry) and cooked variant of a food that has a raw/cooked pair. */
    data class Variants(val rawFoodId: Long, val cookedFoodId: Long)

    /**
     * @param foodId    a food of a raw/cooked pair (either side)
     * @param grams     amount in [fromState]
     * @param fromState RAW/DRY or COOKED
     * @param toState   RAW/DRY or COOKED
     * @param method    a cooking method to prefer ("boiled"), or null for the generic one
     * @return null when the food has no pair with a known yield
     */
    fun convert(foodId: Long, grams: Double, fromState: PrepState, toState: PrepState, method: String? = null): ConversionResult? {
        requireConvertible(fromState)
        requireConvertible(toState)
        val pair = foods.pairsWithYield(foodId)
            .filter { method == null || method.equals(it.method, ignoreCase = true) }
            .minByOrNull(::methodRank) ?: return null
        val yieldFactor = pair.yieldFactor ?: return null
        val food = foods.findById(foodId) ?: return null
        return compute(food.per100, pair.rawFoodId == foodId, grams, fromState, toState, yieldFactor, pair.id,
            pair.source, pair.rawFoodId, pair.cookedFoodId)
    }

    /**
     * The raw/cooked variants of [foodId] (either side), whether or not the yield is known; the generic cooking
     * method is preferred when a raw food has several cooked variants. Only active, not superseded foods.
     */
    fun variants(foodId: Long): Variants? =
        foods.pairsOfFood(foodId).minByOrNull(::methodRank)?.let { Variants(it.rawFoodId, it.cookedFoodId) }

    companion object {
        /** Generic methods first when a food has several cooked variants. */
        private val METHOD_PREFERENCE = listOf(
            "cooked", "boiled", "simmered", "steamed", "roasted", "baked", "braised", "stewed", "broiled", "grilled",
            "poached", "microwaved",
        )

        private fun methodRank(p: PairRow): Int {
            val index = METHOD_PREFERENCE.indexOf(p.method ?: "cooked")
            return if (index < 0) METHOD_PREFERENCE.size else index
        }

        /** Pure arithmetic: [per100] are the values of the food given by id, which is the raw side if [foodIsRaw]. */
        fun compute(
            per100: Nutrients, foodIsRaw: Boolean, grams: Double, fromState: PrepState, toState: PrepState,
            yield: Double, pairId: Long, source: String, rawFoodId: Long, cookedFoodId: Long,
        ): ConversionResult {
            val fromCooked = fromState == PrepState.COOKED
            val toCooked = toState == PrepState.COOKED
            val rawGrams = if (fromCooked) YieldMath.rawGrams(grams, yield) else grams
            val cookedGrams = if (fromCooked) grams else YieldMath.cookedGrams(grams, yield)
            val rawPer100 = if (foodIsRaw) per100 else YieldMath.rawPer100(per100, yield)
            val cookedPer100 = if (foodIsRaw) YieldMath.cookedPer100(per100, yield) else per100
            val total = if (foodIsRaw) rawPer100.forGrams(rawGrams) else cookedPer100.forGrams(cookedGrams)
            return ConversionResult(grams, fromState, if (toCooked) cookedGrams else rawGrams, toState, total,
                if (toCooked) cookedPer100 else rawPer100, yield, pairId, source, rawFoodId, cookedFoodId)
        }

        private fun requireConvertible(state: PrepState) {
            require(state == PrepState.COOKED || state.uncooked) {
                "Only raw/dry ↔ cooked conversions are supported, got $state"
            }
        }
    }
}
