package com.nutritrack.shared.food.model

/**
 * Physical limits used to reject data-entry errors in label/community data (not nutrition values):
 * pure fat has ~900 kcal per 100 g, and protein + fat + carbohydrate cannot exceed 100 g per 100 g
 * (small tolerance for label rounding).
 */
object Plausibility {
    const val MAX_KCAL_100G = 900.0
    const val MAX_MACROS_100G = 105.0

    fun plausible(per100: Nutrients): Boolean {
        val kcal = per100.kcal
        if (kcal != null && (kcal < 0 || kcal > MAX_KCAL_100G)) return false
        return (per100.protein ?: 0.0) + (per100.fat ?: 0.0) + (per100.carbs ?: 0.0) <= MAX_MACROS_100G
    }
}
