package com.nutritrack.bot.diary.model;

import java.time.Instant;
import java.time.LocalDate;

/**
 * A logged food with its nutrient snapshot. {@code grams} is null for a quick add; nutrient values are
 * null when unknown.
 */
public record DiaryEntry(long id, long userId, LocalDate localDate, Meal meal, Long foodId, Long recipeVersionId,
                         Long savedMealId, String description, Double grams, Double kcal, Double protein, Double fat,
                         Double carbs, String source, long batchId, Instant createdAt) {

    /** A food or recipe with an amount: can be logged again, saved in a meal. */
    public boolean repeatable() {
        return (foodId != null || recipeVersionId != null) && grams != null;
    }

    public boolean quickAdd() {
        return foodId == null && recipeVersionId == null;
    }
}
