package com.nutritrack.bot.diary.bot;

import com.nutritrack.bot.diary.model.Meal;

import java.util.Optional;

/**
 * State of a draft card, carried in its callback data ({@code <foodId>_<grams>_<meal>[_a]}), so the
 * card needs no server-side state. {@code approx}: the amount was given in ml and counted as grams.
 */
public record Draft(long foodId, double grams, Meal meal, boolean approx) {

    public Draft {
        grams = Math.max(1, Math.round(grams * 10) / 10.0);
    }

    public Draft withGrams(double newGrams) {
        return new Draft(foodId, newGrams, meal, approx);
    }

    public Draft withMeal(Meal newMeal) {
        return new Draft(foodId, grams, newMeal, approx);
    }

    public String encode() {
        return foodId + "_" + DiaryTexts.number(grams, 1) + "_" + meal.code() + (approx ? "_a" : "");
    }

    public static Optional<Draft> decode(String id) {
        if (id == null) {
            return Optional.empty();
        }
        String[] parts = id.split("_");
        if (parts.length < 3 || parts.length > 4) {
            return Optional.empty();
        }
        try {
            long foodId = Long.parseLong(parts[0]);
            double grams = Double.parseDouble(parts[1]);
            boolean approx = parts.length == 4 && "a".equals(parts[3]);
            return Meal.fromCode(parts[2]).filter(m -> grams > 0).map(meal -> new Draft(foodId, grams, meal, approx));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }
}
