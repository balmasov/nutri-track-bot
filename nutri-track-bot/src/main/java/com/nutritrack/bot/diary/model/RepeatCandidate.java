package com.nutritrack.bot.diary.model;

/**
 * A food or recipe the user logged before, for Recent/Frequent: the latest entry of it (its id is what
 * a repeat button refers to) with the last-used amount, and how often it was logged in the window.
 * Exactly one of {@code foodId} and {@code recipeId} is set.
 */
public record RepeatCandidate(long entryId, Long foodId, Long recipeId, String description, double grams, int count) {

    /** Identity of the item: the same food, or the same recipe whatever its version. */
    public String key() {
        return foodId != null ? "f" + foodId : "r" + recipeId;
    }
}
