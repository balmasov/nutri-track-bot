package com.nutritrack.shared.food.rawcooked

import com.nutritrack.shared.data.FoodRepository
import com.nutritrack.shared.food.model.FoodItem
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import kotlin.time.Clock

/**
 * Raw ↔ cooked conversion of a single food with the user's own factor when there is one. Factors belong to the
 * uncooked (raw/dry) food. Priority: [YieldFactors]. Energy and macros are those of the raw amount (dry matter is
 * kept while cooking, only water changes), so a cooked portion logged by raw weight is as exact as the factor.
 */
class YieldConversionService(
    private val rawCooked: RawCookedService,
    private val yields: YieldRepository,
    private val foods: FoodRepository,
    private val clock: Clock,
) {
    /** What a food converts between: its uncooked food and, when the reference data has one, its cooked variant. */
    data class Target(val raw: FoodItem, val cooked: FoodItem?) {
        val rawFoodId: Long get() = raw.id
    }

    /**
     * @param fromState RAW/DRY or COOKED: what the user gave
     * @param total     energy and macros of the amount (from the raw food's values)
     */
    data class Conversion(
        val target: Target,
        val factor: YieldFactor,
        val rawGrams: Double,
        val cookedGrams: Double,
        val fromState: PrepState,
        val total: Nutrients,
    ) {
        val fromCooked: Boolean get() = fromState == PrepState.COOKED
    }

    /** The conversion target of a food; null for a cooked food without a raw counterpart. */
    fun target(foodId: Long): Target? {
        val food = foods.findById(foodId) ?: return null
        val variants = rawCooked.variants(foodId)
        if (variants != null) {
            val raw = foods.findById(variants.rawFoodId)
            val cooked = foods.findById(variants.cookedFoodId)
            if (raw != null && cooked != null) return Target(raw, cooked)
        }
        return if (food.state == PrepState.COOKED) null else Target(food, null)
    }

    /** The factor to use for the target, by priority; null: ask the user to weigh once. */
    fun factor(target: Target): YieldFactor? {
        val reference = target.cooked?.let { yields.reference(target.rawFoodId, it.id) }
        return YieldFactors.choose(yields.measured(target.rawFoodId), yields.manual(target.rawFoodId), reference)
    }

    /** Converts [grams] given in [fromState] (raw/dry or cooked); null when no factor is known. */
    fun convert(target: Target, grams: Double, fromState: PrepState): Conversion? =
        factor(target)?.let { convert(target, it, grams, fromState) }

    /** Stores the user's own factor ("my rice ×2.8") for the target's uncooked food. */
    fun saveManual(target: Target, factor: Double) {
        require(YieldFactors.plausible(factor)) { "Implausible yield factor $factor" }
        yields.saveManual(target.rawFoodId, factor, clock.now())
    }

    companion object {
        /** Pure arithmetic of [convert]. */
        fun convert(target: Target, factor: YieldFactor, grams: Double, fromState: PrepState): Conversion {
            val fromCooked = fromState == PrepState.COOKED
            val rawGrams = if (fromCooked) YieldMath.rawGrams(grams, factor.factor) else grams
            val cookedGrams = if (fromCooked) grams else YieldMath.cookedGrams(grams, factor.factor)
            return Conversion(target, factor, rawGrams, cookedGrams,
                if (fromCooked) PrepState.COOKED else PrepState.RAW, target.raw.per100.forGrams(rawGrams))
        }
    }
}
