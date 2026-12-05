package com.nutritrack.bot.food.rawcooked;

import com.nutritrack.bot.food.model.Nutrients;

/**
 * Raw ↔ cooked arithmetic. {@code yield = cooked weight / raw weight}. Energy and macros are assumed
 * to be retained ~100% (fat drip and oil uptake are not modelled), so
 * {@code cooked value per 100 g = raw value per 100 g / yield}.
 */
public final class YieldMath {

    /** Plausible range for a cooking yield; values outside are treated as not derivable. */
    public static final double MIN_YIELD = 0.2;
    public static final double MAX_YIELD = 5.0;

    private YieldMath() {
    }

    public static double cookedGrams(double rawGrams, double yield) {
        requirePositive(yield);
        return rawGrams * yield;
    }

    public static double rawGrams(double cookedGrams, double yield) {
        requirePositive(yield);
        return cookedGrams / yield;
    }

    public static Nutrients cookedPer100(Nutrients rawPer100, double yield) {
        requirePositive(yield);
        return rawPer100.scale(1.0 / yield);
    }

    public static Nutrients rawPer100(Nutrients cookedPer100, double yield) {
        requirePositive(yield);
        return cookedPer100.scale(yield);
    }

    /**
     * Yield from the water balance of a raw and a cooked food: dry matter is retained, only water
     * changes, so {@code yield = (100 - water_raw) / (100 - water_cooked)}.
     *
     * @return the yield, or null when it cannot be derived or is implausible
     */
    public static Double yieldFromWater(Double rawWaterPer100, Double cookedWaterPer100) {
        if (rawWaterPer100 == null || cookedWaterPer100 == null
                || rawWaterPer100 < 0 || cookedWaterPer100 < 0 || rawWaterPer100 >= 100 || cookedWaterPer100 >= 100) {
            return null;
        }
        double yield = (100.0 - rawWaterPer100) / (100.0 - cookedWaterPer100);
        return yield >= MIN_YIELD && yield <= MAX_YIELD ? Math.round(yield * 1000.0) / 1000.0 : null;
    }

    private static void requirePositive(double yield) {
        if (!(yield > 0)) {
            throw new IllegalArgumentException("Yield must be positive: " + yield);
        }
    }
}
