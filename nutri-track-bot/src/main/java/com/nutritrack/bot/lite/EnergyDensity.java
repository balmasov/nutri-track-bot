package com.nutritrack.bot.lite;

/** The energy-dense threshold rule (the same rule as V8 and the importers apply in SQL). */
public final class EnergyDensity {

    private EnergyDensity() {
    }

    /** {@code kcalPer100 >= threshold}; a missing value is not energy-dense. */
    public static boolean energyDense(Double kcalPer100, double threshold) {
        return kcalPer100 != null && kcalPer100 >= threshold;
    }
}
