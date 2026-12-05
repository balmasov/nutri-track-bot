package com.nutritrack.bot.recipe.bot;

import com.nutritrack.bot.diary.bot.DiaryTexts;
import com.nutritrack.bot.diary.model.Meal;

import java.util.Optional;

/**
 * A portion of a recipe about to be logged from free text, carried in callback data
 * ({@code <recipeId>_<cookedGrams>_<meal>[_<rawGrams>]}): cooked grams, and the raw-equivalent grams
 * when the user typed the amount "as raw" (shown until the amount is changed).
 */
public record RecipeDraft(long recipeId, double cookedGrams, Meal meal, Double rawGrams) {

    public RecipeDraft {
        cookedGrams = Math.max(1, Math.round(cookedGrams * 10) / 10.0);
    }

    public RecipeDraft withGrams(double grams) {
        return new RecipeDraft(recipeId, grams, meal, null);
    }

    public RecipeDraft withMeal(Meal newMeal) {
        return new RecipeDraft(recipeId, cookedGrams, newMeal, rawGrams);
    }

    public String encode() {
        return recipeId + "_" + DiaryTexts.number(cookedGrams, 1) + "_" + meal.code()
                + (rawGrams == null ? "" : "_" + DiaryTexts.number(rawGrams, 1));
    }

    public static Optional<RecipeDraft> decode(String id) {
        if (id == null) {
            return Optional.empty();
        }
        String[] parts = id.split("_");
        if (parts.length < 3 || parts.length > 4) {
            return Optional.empty();
        }
        try {
            long recipeId = Long.parseLong(parts[0]);
            double grams = Double.parseDouble(parts[1]);
            Double raw = parts.length == 4 ? Double.parseDouble(parts[3]) : null;
            return Meal.fromCode(parts[2]).filter(m -> grams > 0)
                    .map(meal -> new RecipeDraft(recipeId, grams, meal, raw));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }
}
