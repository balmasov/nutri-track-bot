package com.nutritrack.shared.food.product

import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState

/**
 * A loggable product or food, whatever table it lives in. [per100] is per 100 g (per 100 ml when [basisUnit]
 * is `ml`); [serving] holds the label serving with its stored per-serving values (null when unknown);
 * [packageSize] is in the basis unit (null when unknown).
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
) {
    /**
     * Label serving: [size] in [unit] (g or ml), the label's own description ("1/4 cup (40g)") and the values
     * per serving as stored (FDC Branded: label values; user products: as typed; OFF: per 100 g × quantity).
     */
    data class LabelServing(val size: Double, val unit: String, val description: String?, val perServing: Nutrients)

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
