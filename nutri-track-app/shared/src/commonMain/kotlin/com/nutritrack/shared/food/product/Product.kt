package com.nutritrack.shared.food.product

import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState

/**
 * A loggable product or food, whatever table it lives in. [per100] is per 100 g (per 100 ml when [basisUnit]
 * is `ml`); [serving] holds the label serving with its stored per-serving values (null when unknown);
 * [packageSize] is in the basis unit (null when unknown). [servingGrams]: the weight of one label serving measured
 * by volume, when the label gives it or the user typed it (never a guessed density). [copiedFromOff]: a product of
 * the user's copied from Open Food Facts to be a recipe ingredient (its data stays under the ODbL). [portions]: household
 * portions ("1 cup") of a generic food, in grams ([HouseholdPortions]).
 */
data class Product(
    val ref: ProductRef,
    val name: String,
    val brand: String?,
    val source: FoodSource,
    val confidence: Int,
    val state: PrepState,
    val basisUnit: String,
    val per100: Nutrients,
    val serving: LabelServing?,
    val packageSize: Double?,
    val servingGrams: Double? = null,
    val copiedFromOff: Boolean = false,
    val portions: List<HouseholdPortion> = emptyList(),
    /** An Open Food Facts product the phone read from Open Food Facts itself ("Open Food Facts (direct)"). */
    val direct: Boolean = false,
) {
    /** Measured by volume: amounts are millilitres, values per 100 ml. */
    val volume: Boolean get() = basisUnit == "ml"

    /**
     * Grams in one basis unit: 1 for a product measured by weight; for one measured by volume, the serving's weight
     * over its volume when that weight is known; null otherwise (its weight is unknown).
     */
    val gramsPerBasisUnit: Double?
        get() {
            if (!volume) return 1.0
            val s = serving ?: return null
            val g = servingGrams ?: return null
            return if (s.unit == "ml" && s.size > 0 && g > 0) g / s.size else null
        }

    /**
     * Label serving: [size] in [unit] (g or ml), the label's own description ("1/4 cup (40g)") and the values
     * per serving as stored (FDC Branded: label values; user products: as typed; OFF: per 100 g × quantity).
     */
    data class LabelServing(val size: Double, val unit: String, val description: String?, val perServing: Nutrients)

    /** A household measure from the food data: [description] as the source names it ("1 cup"), [grams] its weight. */
    data class HouseholdPortion(val description: String, val grams: Double)

    val openFoodFacts: Boolean get() = ref is ProductRef.Off
    val foodId: Long? get() = (ref as? ProductRef.Food)?.foodId
    val offCode: String? get() = (ref as? ProductRef.Off)?.code

    /** Name as stored in the diary: brand + name unless the name already contains the brand. */
    fun diaryName(): String = diaryName(name, brand)

    fun forGrams(grams: Double): Nutrients = per100.forGrams(grams)

    /** Values of [servings] label servings (the stored per-serving values, not per 100 g × weight). */
    fun forServings(servings: Double): Nutrients {
        val labelServing = serving ?: throw IllegalStateException("No label serving for ${ref.encode()}")
        return labelServing.perServing.scale(servings)
    }

    fun hasPackage(): Boolean = packageSize != null && packageSize > 0

    companion object {
        fun diaryName(name: String, brand: String?): String =
            if (brand == null || name.lowercase().contains(brand.lowercase())) name else "$brand $name"
    }
}
