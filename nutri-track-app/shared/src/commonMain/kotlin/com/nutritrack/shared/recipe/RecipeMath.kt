package com.nutritrack.shared.recipe

import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState

/**
 * Batch-recipe arithmetic (pure). Energy and macros are assumed to be retained ~100% in cooking, only water is
 * lost or gained, so the pot's totals are the sum of its ingredients and every portion is a share of the pot by
 * cooked weight. Nothing is rounded here; rounding is for display only.
 */
object RecipeMath {
    /** An ingredient as weighed: [per100] values of its food (per 100 g), its state. */
    data class Ingredient(val foodId: Long, val grams: Double, val per100: Nutrients, val state: PrepState) {
        /** Known zero energy (water, plain salt): not counted in the raw weight of the pot. */
        val zeroCalorie: Boolean get() = per100.kcal == 0.0
    }

    /** Energy and macros of a whole pot: Σ grams × value per 100 g. A value is null if any ingredient lacks it. */
    fun totals(ingredients: List<Ingredient>): Nutrients {
        val kcal = Sum()
        val protein = Sum()
        val fat = Sum()
        val carbs = Sum()
        for (i in ingredients) {
            val n = i.per100.forGrams(i.grams)
            kcal.add(n.kcal)
            protein.add(n.protein)
            fat.add(n.fat)
            carbs.add(n.carbs)
        }
        return Nutrients(kcal.value(), protein.value(), fat.value(), carbs.value())
    }

    /**
     * Raw weight of the pot: the ingredients as weighed, without zero-calorie ingredients (cooking water), so that
     * "70 g raw" means 70 g of the food that went in. Null if there is nothing else.
     */
    fun rawTotal(ingredients: List<Ingredient>): Double? =
        ingredients.filter { !it.zeroCalorie }.sumOf { it.grams }.takeIf { it > 0 }

    /**
     * A sum that leaves unknown values out, for a pot that is still being put together: [value] is what is known
     * so far (null when nothing is), [atLeast] says that some ingredient's value is missing from it. The stored
     * totals of a ready version ([totals]) stay unknown in that case.
     */
    data class Partial(val value: Double?, val atLeast: Boolean)

    /** Energy of the ingredients entered so far: "1,980 kcal", or "at least 1,980 kcal" when a food lacks the value. */
    fun kcalSoFar(ingredients: List<Ingredient>): Partial {
        val known = ingredients.mapNotNull { it.per100.forGrams(it.grams).kcal }
        return Partial(if (known.isEmpty()) null else known.sum(), known.isNotEmpty() && known.size < ingredients.size)
    }

    /** Cooked (net) weight: gross weight minus the cookware's tare, or the gross weight itself without one. */
    fun cookedWeight(grossGrams: Double, tareGrams: Double?): Double =
        requireNotNull(cookedWeightOrNull(grossGrams, tareGrams)) {
            "Cooked weight must be positive: gross $grossGrams, tare $tareGrams"
        }

    /**
     * The same subtraction for a reading that is still being typed: null when it is not more than the tare (or
     * not a positive weight), which the screen says under the field instead of failing.
     */
    fun cookedWeightOrNull(grossGrams: Double, tareGrams: Double?): Double? {
        val net = if (tareGrams == null) grossGrams else grossGrams - tareGrams
        return net.takeIf { it > 0 }
    }

    /** Values per 100 g of the cooked dish. */
    fun per100Cooked(totals: Nutrients, cookedGrams: Double): Nutrients = totals.scale(100.0 / positive(cookedGrams))

    /**
     * Raw-equivalent → cooked grams: `R` grams "as raw" are `R / rawTotal` of the pot, i.e.
     * `R × cooked / rawTotal` cooked grams (the original bot's formula).
     */
    fun cookedGramsForRaw(rawGrams: Double, rawTotal: Double, cookedWeight: Double): Double =
        rawGrams * positive(cookedWeight) / positive(rawTotal)

    /** Values of [cookedGrams] of the dish: its share of the pot's totals. */
    fun portion(totals: Nutrients, cookedGrams: Double, cookedWeight: Double): Nutrients =
        totals.scale(cookedGrams / positive(cookedWeight))

    /** Cooked grams of a fraction of the pot (`0.25` = a quarter). */
    fun fractionGrams(fraction: Double, cookedWeight: Double): Double {
        require(fraction > 0) { "Fraction must be positive: $fraction" }
        return cookedWeight * fraction
    }

    /** Yield factor cooked / raw. */
    fun yield(cookedWeight: Double, rawGrams: Double): Double = cookedWeight / positive(rawGrams)

    /**
     * The one food of a single-ingredient recipe (e.g. buckwheat + water) whose measured yield is worth
     * remembering: exactly one ingredient with energy, not already cooked.
     */
    fun singleFood(ingredients: List<Ingredient>): Ingredient? {
        val foods = ingredients.filter { !it.zeroCalorie }
        return if (foods.size != 1 || foods[0].state == PrepState.COOKED) null else foods[0]
    }

    private fun positive(value: Double): Double {
        require(value > 0) { "Must be positive: $value" }
        return value
    }

    private class Sum {
        private var total = 0.0
        private var missing = false

        fun add(value: Double?) {
            if (value == null) missing = true else total += value
        }

        fun value(): Double? = if (missing) null else total
    }
}
