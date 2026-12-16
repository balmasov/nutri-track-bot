package com.nutritrack.shared.food.product

import com.nutritrack.shared.food.model.FoodPortion
import com.nutritrack.shared.food.model.FoodSource

/**
 * Household portions offered on the amount sheet (UX foundation 3.3, 8.3: "cup, tbsp where the food data has them"):
 * the USDA portions of a generic food (Foundation, SR Legacy, FNDDS) measured by weight, as USDA names them
 * ("1 cup", "1 tbsp", "1 cup, cooked"). Left out:
 * - portions of branded, Open Food Facts and the user's own products: there the one portion is the label serving,
 *   which the sheet already offers as "serving";
 * - portions of a food measured by volume: a portion's weight is in grams, and grams of an ml food need a density;
 * - FNDDS's "Quantity not specified" (not a measure);
 * - bare weights ("1 oz", "3 oz", "1 oz, boneless"): the g and oz units say the same.
 * Each description once, in the stored order (the default portion first), at most [MAX].
 */
object HouseholdPortions {
    const val MAX = 4

    private val notAMeasure = Regex("""^\s*quantity not specified\s*$""", RegexOption.IGNORE_CASE)
    private val bareWeight = Regex(
        """^\s*[\d.,/]+\s*(oz|ounces?|g|grams?|lbs?|pounds?|kg)\.?\s*(,.*)?$""",
        RegexOption.IGNORE_CASE,
    )

    fun offered(source: FoodSource, basisUnit: String, portions: List<FoodPortion>): List<Product.HouseholdPortion> {
        if (!source.generic || basisUnit != "g") return emptyList()
        return portions.asSequence()
            .filter { it.gramWeight > 0 }
            .map { Product.HouseholdPortion(it.description.trim(), it.gramWeight) }
            .filterNot { notAMeasure.matches(it.description) || bareWeight.matches(it.description) || it.description.isEmpty() }
            .distinctBy { it.description.lowercase() }
            .take(MAX)
            .toList()
    }
}
