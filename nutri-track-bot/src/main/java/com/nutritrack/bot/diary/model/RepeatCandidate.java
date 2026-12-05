package com.nutritrack.bot.diary.model;

/**
 * A food or recipe the user logged before, for Recent/Frequent: the latest entry of it (its id is what
 * a repeat button refers to) with the last-used amount, and how often it was logged in the window.
 * Exactly one of {@code foodId}, {@code offCode} (Open Food Facts product) and {@code recipeId} is set.
 * {@code energyDense}: the food's {@code energy_dense} flag; for a product its kcal per 100 g, for a recipe the
 * kcal per 100 g cooked of its latest ready version, compared with {@code lite.energy-dense-kcal} (lite mode).
 */
public record RepeatCandidate(long entryId, Long foodId, Long recipeId, String description, double grams, int count,
                              String offCode, boolean energyDense) {

    public RepeatCandidate(long entryId, Long foodId, Long recipeId, String description, double grams, int count) {
        this(entryId, foodId, recipeId, description, grams, count, null, false);
    }

    public RepeatCandidate(long entryId, Long foodId, Long recipeId, String description, double grams, int count,
                           String offCode) {
        this(entryId, foodId, recipeId, description, grams, count, offCode, false);
    }

    /** Identity of the item: the same food or product, or the same recipe whatever its version. */
    public String key() {
        if (foodId != null) {
            return "f" + foodId;
        }
        return offCode != null ? "o" + offCode : "r" + recipeId;
    }
}
