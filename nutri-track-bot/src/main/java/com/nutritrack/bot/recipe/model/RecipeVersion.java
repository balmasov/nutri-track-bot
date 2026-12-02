package com.nutritrack.bot.recipe.model;

import com.nutritrack.bot.food.model.Nutrients;

/**
 * One cooking of a recipe. {@code totals} and {@code per100Cooked} are null for a weight-only version
 * (and before it is ready); single values inside them are null when unknown.
 *
 * @param recipeName name of the recipe (joined for convenience)
 */
public record RecipeVersion(long id, long recipeId, String recipeName, long userId, int versionNo, Double rawTotalGrams,
                            Double cookedWeightGrams, Long cookwareId, Double grossWeightGrams, Double tareGrams,
                            Nutrients totals, Nutrients per100Cooked, boolean weightOnly, VersionStatus status) {

    public boolean ready() {
        return status == VersionStatus.READY;
    }

    /** Ready with calories: portions can be logged to the diary. */
    public boolean loggable() {
        return ready() && !weightOnly && totals != null;
    }
}
