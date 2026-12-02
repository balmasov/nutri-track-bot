package com.nutritrack.bot.food.model;

/**
 * Physical limits used to reject data-entry errors in label/community data (not nutrition values):
 * pure fat has ~900 kcal per 100 g, and protein + fat + carbohydrate cannot exceed 100 g per 100 g
 * (small tolerance for label rounding).
 */
public final class Plausibility {

    public static final double MAX_KCAL_100G = 900.0;
    public static final double MAX_MACROS_100G = 105.0;

    private Plausibility() {
    }

    public static boolean plausible(Nutrients per100) {
        if (per100.kcal() != null && (per100.kcal() < 0 || per100.kcal() > MAX_KCAL_100G)) {
            return false;
        }
        return zero(per100.protein()) + zero(per100.fat()) + zero(per100.carbs()) <= MAX_MACROS_100G;
    }

    private static double zero(Double value) {
        return value == null ? 0 : value;
    }
}
