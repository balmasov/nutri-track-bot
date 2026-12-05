package com.nutritrack.bot.diary.model;

import com.nutritrack.bot.food.model.Nutrients;

/**
 * An entry about to be logged (snapshot already computed). {@code offCode}: an Open Food Facts product
 * (then {@code foodId} is null); {@code servings}: logged as that many label servings.
 */
public record NewEntry(Meal meal, Long foodId, Long recipeVersionId, Long savedMealId, String description,
                       Double grams, Nutrients nutrients, String source, String offCode, Double servings) {

    public NewEntry(Meal meal, Long foodId, Long recipeVersionId, Long savedMealId, String description,
                    Double grams, Nutrients nutrients, String source) {
        this(meal, foodId, recipeVersionId, savedMealId, description, grams, nutrients, source, null, null);
    }
}
