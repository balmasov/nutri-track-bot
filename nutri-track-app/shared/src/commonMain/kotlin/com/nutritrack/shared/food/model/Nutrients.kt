package com.nutritrack.shared.food.model

/** Energy and macros for some amount of food. `null` means "not known" (never 0). */
data class Nutrients(
    val kcal: Double?,
    val protein: Double?,
    val fat: Double?,
    val carbs: Double?,
    val fiber: Double? = null,
    val sugars: Double? = null,
    val sodiumMg: Double? = null,
) {
    /** Values for [grams] of a food whose values are per 100 g. */
    fun forGrams(grams: Double): Nutrients = scale(grams / 100.0)

    fun scale(factor: Double): Nutrients = Nutrients(
        kcal?.times(factor), protein?.times(factor), fat?.times(factor), carbs?.times(factor),
        fiber?.times(factor), sugars?.times(factor), sodiumMg?.times(factor),
    )

    fun hasMacros(): Boolean = kcal != null && protein != null && fat != null && carbs != null

    companion object {
        val EMPTY = Nutrients(null, null, null, null, null, null, null)
    }
}
