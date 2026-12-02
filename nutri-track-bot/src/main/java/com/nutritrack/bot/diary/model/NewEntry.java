package com.nutritrack.bot.diary.model;

import com.nutritrack.bot.food.model.Nutrients;

/** An entry about to be logged (snapshot already computed). */
public record NewEntry(Meal meal, Long foodId, Long recipeVersionId, Long savedMealId, String description,
                       Double grams, Nutrients nutrients, String source) {
}
