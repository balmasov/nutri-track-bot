package com.nutritrack.bot.recipe;

import com.nutritrack.bot.food.model.Nutrients;
import com.nutritrack.bot.food.model.PrepState;

import java.util.List;
import java.util.Optional;

/**
 * Batch-recipe arithmetic (pure). Energy and macros are assumed to be retained ~100% in cooking, only
 * water is lost or gained, so the pot's totals are the sum of its ingredients and every portion is a
 * share of the pot by cooked weight. Nothing is rounded here; rounding is for display only.
 */
public final class RecipeMath {

    private RecipeMath() {
    }

    /**
     * An ingredient as weighed: {@code per100} values of its food (per 100 g), its state.
     */
    public record Ingredient(long foodId, double grams, Nutrients per100, PrepState state) {

        /** Known zero energy (water, plain salt): not counted in the raw weight of the pot. */
        public boolean zeroCalorie() {
            return per100.kcal() != null && per100.kcal() == 0.0;
        }
    }

    /** Energy and macros of a whole pot: Σ grams × value per 100 g. A value is null if any ingredient lacks it. */
    public static Nutrients totals(List<Ingredient> ingredients) {
        Sum kcal = new Sum();
        Sum protein = new Sum();
        Sum fat = new Sum();
        Sum carbs = new Sum();
        for (Ingredient i : ingredients) {
            Nutrients n = i.per100().forGrams(i.grams());
            kcal.add(n.kcal());
            protein.add(n.protein());
            fat.add(n.fat());
            carbs.add(n.carbs());
        }
        return new Nutrients(kcal.value(), protein.value(), fat.value(), carbs.value(), null, null, null);
    }

    /**
     * Raw weight of the pot: the ingredients as weighed, without zero-calorie ingredients (cooking water),
     * so that "70 g raw" means 70 g of the food that went in. Null if there is nothing else.
     */
    public static Double rawTotal(List<Ingredient> ingredients) {
        double total = ingredients.stream().filter(i -> !i.zeroCalorie()).mapToDouble(Ingredient::grams).sum();
        return total > 0 ? total : null;
    }

    /** Cooked (net) weight: gross weight minus the cookware's tare, or the gross weight itself without one. */
    public static double cookedWeight(double grossGrams, Double tareGrams) {
        double net = tareGrams == null ? grossGrams : grossGrams - tareGrams;
        if (!(net > 0)) {
            throw new IllegalArgumentException("Cooked weight must be positive: gross " + grossGrams + ", tare " + tareGrams);
        }
        return net;
    }

    /** Values per 100 g of the cooked dish. */
    public static Nutrients per100Cooked(Nutrients totals, double cookedGrams) {
        requirePositive(cookedGrams);
        return totals.scale(100.0 / cookedGrams);
    }

    /**
     * Raw-equivalent → cooked grams: {@code R} grams "as raw" are {@code R / rawTotal} of the pot,
     * i.e. {@code R × cooked / rawTotal} cooked grams (the original bot's formula).
     */
    public static double cookedGramsForRaw(double rawGrams, double rawTotal, double cookedWeight) {
        requirePositive(rawTotal);
        requirePositive(cookedWeight);
        return rawGrams * cookedWeight / rawTotal;
    }

    /** Values of {@code cookedGrams} of the dish: its share of the pot's totals. */
    public static Nutrients portion(Nutrients totals, double cookedGrams, double cookedWeight) {
        requirePositive(cookedWeight);
        return totals.scale(cookedGrams / cookedWeight);
    }

    /** Cooked grams of a fraction of the pot ({@code 0.25} = a quarter). */
    public static double fractionGrams(double fraction, double cookedWeight) {
        if (!(fraction > 0)) {
            throw new IllegalArgumentException("Fraction must be positive: " + fraction);
        }
        return cookedWeight * fraction;
    }

    /** Yield factor cooked / raw. */
    public static double yield(double cookedWeight, double rawGrams) {
        requirePositive(rawGrams);
        return cookedWeight / rawGrams;
    }

    /**
     * The one food of a single-ingredient recipe (e.g. buckwheat + water) whose measured yield is
     * worth remembering: exactly one ingredient with energy, not already cooked.
     */
    public static Optional<Ingredient> singleFood(List<Ingredient> ingredients) {
        List<Ingredient> foods = ingredients.stream().filter(i -> !i.zeroCalorie()).toList();
        if (foods.size() != 1 || foods.get(0).state() == PrepState.COOKED) {
            return Optional.empty();
        }
        return Optional.of(foods.get(0));
    }

    private static void requirePositive(double value) {
        if (!(value > 0)) {
            throw new IllegalArgumentException("Must be positive: " + value);
        }
    }

    private static final class Sum {
        private double total;
        private boolean missing;

        void add(Double value) {
            if (value == null) {
                missing = true;
            } else {
                total += value;
            }
        }

        Double value() {
            return missing ? null : total;
        }
    }
}
