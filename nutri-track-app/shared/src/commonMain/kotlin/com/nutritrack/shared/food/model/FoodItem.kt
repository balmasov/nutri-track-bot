package com.nutritrack.shared.food.model

/** A food of the reference database; [per100] is per 100 g, or per 100 ml when [basisUnit] is `ml`. */
data class FoodItem(
    val id: Long,
    val source: FoodSource,
    val sourceRef: String,
    val name: String,
    val brand: String?,
    val state: PrepState,
    val cookingMethod: String?,
    val basisUnit: String,
    val per100: Nutrients,
    val energyNutrientId: Int?,
    val confidence: Int,
    val generic: Boolean,
    val energyDense: Boolean = false,
)

/** A household measure of a food, e.g. "1 cup" = 158 g. */
data class FoodPortion(val id: Long, val description: String, val gramWeight: Double, val isDefault: Boolean)

/**
 * Label serving of a branded food (or of a product a user added from its label). [perServing] holds the label
 * values; logging "1 serving" must use them instead of scaling the (rounding-inflated) per-100 g values.
 * [packageSize]: net contents in the food's basis unit, null when unknown.
 */
data class BrandedServing(
    val servingSize: Double?,
    val servingUnit: String?,
    val householdText: String?,
    val perServing: Nutrients,
    val packageSize: Double?,
)

/**
 * An Open Food Facts product (ODbL, lower confidence). Values per 100 g (per 100 ml for drinks);
 * [servingQuantity] and [packageQuantity] (OFF `product_quantity`) in g or ml.
 */
data class OffProduct(
    val code: String,
    val productName: String?,
    val brands: String?,
    val per100: Nutrients,
    val servingSize: String?,
    val servingQuantity: Double?,
    val countriesTags: String?,
    val lastModifiedT: Long?,
    val origin: String,
    val packageQuantity: Double?,
    /** The phone read it from Open Food Facts itself, and nothing has replaced it since (`off_direct`). */
    val direct: Boolean = false,
)
