package com.nutritrack.bot.barcode.label;

/**
 * Plausibility check of label values: energy from the macros with the general Atwater factors
 * (4 kcal/g protein and carbohydrate, 9 kcal/g fat) must be within max(15 % of the stated kcal, 20 kcal)
 * of the stated kcal. Catches typos (a missing digit, values per 100 g typed as per serving for
 * one of the numbers). Fiber, sugar alcohols and alcohol make real labels differ a little, hence the
 * tolerance; the user may save anyway ("user-confirmed").
 */
public final class AtwaterCheck {

    /** General Atwater factors, kcal per gram. */
    public static final double PROTEIN_KCAL_PER_G = 4;
    public static final double CARBS_KCAL_PER_G = 4;
    public static final double FAT_KCAL_PER_G = 9;

    public static final double RELATIVE_TOLERANCE = 0.15;
    public static final double ABSOLUTE_TOLERANCE_KCAL = 20;

    private AtwaterCheck() {
    }

    /** @param computedKcal 4P + 4C + 9F */
    public record Result(boolean passed, double statedKcal, double computedKcal, double tolerance) {

        public double difference() {
            return Math.abs(computedKcal - statedKcal);
        }
    }

    public static Result check(double kcal, double protein, double fat, double carbs) {
        double computed = PROTEIN_KCAL_PER_G * protein + CARBS_KCAL_PER_G * carbs + FAT_KCAL_PER_G * fat;
        double tolerance = Math.max(RELATIVE_TOLERANCE * kcal, ABSOLUTE_TOLERANCE_KCAL);
        return new Result(Math.abs(computed - kcal) <= tolerance, kcal, computed, tolerance);
    }
}
