package com.nutritrack.bot.food.model;

/**
 * Energy and macros for some amount of food. {@code null} means "not known" (never 0).
 */
public record Nutrients(Double kcal, Double protein, Double fat, Double carbs,
                        Double fiber, Double sugars, Double sodiumMg) {

    public static final Nutrients EMPTY = new Nutrients(null, null, null, null, null, null, null);

    /** Values for {@code grams} of a food whose values are per 100 g. */
    public Nutrients forGrams(double grams) {
        return scale(grams / 100.0);
    }

    public Nutrients scale(double factor) {
        return new Nutrients(times(kcal, factor), times(protein, factor), times(fat, factor), times(carbs, factor),
                times(fiber, factor), times(sugars, factor), times(sodiumMg, factor));
    }

    public boolean hasMacros() {
        return kcal != null && protein != null && fat != null && carbs != null;
    }

    private static Double times(Double value, double factor) {
        return value == null ? null : value * factor;
    }
}
