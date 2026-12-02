package com.nutritrack.bot.diary.model;

/** Unit conversions. Everything is stored in grams. */
public final class Units {

    public static final double GRAMS_PER_OUNCE = 28.3495;
    public static final double ML_PER_FLUID_OUNCE = 29.5735;

    private Units() {
    }

    public static double ouncesToGrams(double ounces) {
        return ounces * GRAMS_PER_OUNCE;
    }

    public static double gramsToOunces(double grams) {
        return grams / GRAMS_PER_OUNCE;
    }

    public static double fluidOuncesToMl(double fluidOunces) {
        return fluidOunces * ML_PER_FLUID_OUNCE;
    }

    /** Amount in {@code unit} expressed in grams. */
    public static double toGrams(double amount, DisplayUnit unit) {
        return unit == DisplayUnit.OZ ? ouncesToGrams(amount) : amount;
    }

    /** Grams expressed in {@code unit}. */
    public static double fromGrams(double grams, DisplayUnit unit) {
        return unit == DisplayUnit.OZ ? gramsToOunces(grams) : grams;
    }
}
