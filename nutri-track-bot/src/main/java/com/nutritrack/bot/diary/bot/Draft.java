package com.nutritrack.bot.diary.bot;

import com.nutritrack.bot.diary.model.Meal;
import com.nutritrack.bot.food.product.ProductRef;

import java.util.Optional;

/**
 * State of a draft card, carried in its callback data ({@code <item>_<amount>[s]_<meal>[_a]}), so the
 * card needs no server-side state. {@code item} is a food id or {@code o<barcode>} (Open Food Facts);
 * the amount is grams, or label servings with the {@code s} suffix ({@code 123_1s_l}).
 * {@code approx}: the amount was given in ml and counted as grams.
 */
public record Draft(ProductRef item, double amount, boolean servings, Meal meal, boolean approx) {

    public static final double MIN_SERVINGS = 0.25;

    public Draft {
        amount = servings
                ? Math.max(MIN_SERVINGS, Math.round(amount * 100) / 100.0)
                : Math.max(1, Math.round(amount * 10) / 10.0);
    }

    /** A draft of {@code grams} of a food of the {@code food} table. */
    public Draft(long foodId, double grams, Meal meal, boolean approx) {
        this(ProductRef.food(foodId), grams, false, meal, approx);
    }

    public static Draft grams(ProductRef item, double grams, Meal meal) {
        return new Draft(item, grams, false, meal, false);
    }

    public static Draft servings(ProductRef item, double servings, Meal meal) {
        return new Draft(item, servings, true, meal, false);
    }

    /** Grams of a grams draft. */
    public double grams() {
        if (servings) {
            throw new IllegalStateException("A servings draft has no grams: " + encode());
        }
        return amount;
    }

    public Draft withGrams(double newGrams) {
        return new Draft(item, newGrams, false, meal, approx);
    }

    public Draft withServings(double newServings) {
        return new Draft(item, newServings, true, meal, false);
    }

    public Draft withMeal(Meal newMeal) {
        return new Draft(item, amount, servings, newMeal, approx);
    }

    public String encode() {
        return item.encode() + "_" + DiaryTexts.number(amount, servings ? 2 : 1) + (servings ? "s" : "") + "_"
                + meal.code() + (approx ? "_a" : "");
    }

    public static Optional<Draft> decode(String id) {
        if (id == null) {
            return Optional.empty();
        }
        String[] parts = id.split("_");
        if (parts.length < 3 || parts.length > 4) {
            return Optional.empty();
        }
        Optional<ProductRef> item = ProductRef.decode(parts[0]);
        if (item.isEmpty()) {
            return Optional.empty();
        }
        try {
            boolean servings = parts[1].endsWith("s");
            double amount = Double.parseDouble(servings ? parts[1].substring(0, parts[1].length() - 1) : parts[1]);
            boolean approx = parts.length == 4 && "a".equals(parts[3]);
            return Meal.fromCode(parts[2]).filter(m -> amount > 0)
                    .map(meal -> new Draft(item.get(), amount, servings, meal, approx));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }
}
