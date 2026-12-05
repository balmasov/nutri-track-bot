package com.nutritrack.shared.food.rawcooked

import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.util.roundHalfUp

/**
 * Raw ↔ cooked arithmetic. `yield = cooked weight / raw weight`. Energy and macros are assumed to be retained
 * ~100% (fat drip and oil uptake are not modelled), so `cooked value per 100 g = raw value per 100 g / yield`.
 */
object YieldMath {
    /** Plausible range for a cooking yield; values outside are treated as not derivable. */
    const val MIN_YIELD = 0.2
    const val MAX_YIELD = 5.0

    fun cookedGrams(rawGrams: Double, yield: Double): Double = rawGrams * positive(yield)

    fun rawGrams(cookedGrams: Double, yield: Double): Double = cookedGrams / positive(yield)

    fun cookedPer100(rawPer100: Nutrients, yield: Double): Nutrients = rawPer100.scale(1.0 / positive(yield))

    fun rawPer100(cookedPer100: Nutrients, yield: Double): Nutrients = cookedPer100.scale(positive(yield))

    /**
     * Yield from the water balance of a raw and a cooked food: dry matter is retained, only water changes, so
     * `yield = (100 - water_raw) / (100 - water_cooked)`; null when it cannot be derived or is implausible.
     */
    fun yieldFromWater(rawWaterPer100: Double?, cookedWaterPer100: Double?): Double? {
        if (rawWaterPer100 == null || cookedWaterPer100 == null || rawWaterPer100 < 0 || cookedWaterPer100 < 0 ||
            rawWaterPer100 >= 100 || cookedWaterPer100 >= 100
        ) {
            return null
        }
        val y = (100.0 - rawWaterPer100) / (100.0 - cookedWaterPer100)
        return if (y in MIN_YIELD..MAX_YIELD) roundHalfUp(y * 1000.0) / 1000.0 else null
    }

    private fun positive(yield: Double): Double {
        require(yield > 0) { "Yield must be positive: $yield" }
        return yield
    }
}
