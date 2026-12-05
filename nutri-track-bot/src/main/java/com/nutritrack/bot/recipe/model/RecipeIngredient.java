package com.nutritrack.bot.recipe.model;

import com.nutritrack.bot.food.model.Nutrients;
import com.nutritrack.bot.food.model.PrepState;

/** An ingredient of a version with the values of its food (per 100 g). */
public record RecipeIngredient(long id, long versionId, long foodId, double grams, String foodName, PrepState state,
                               Nutrients per100) {
}
