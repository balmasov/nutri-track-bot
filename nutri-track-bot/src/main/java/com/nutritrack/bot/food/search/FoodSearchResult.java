package com.nutritrack.bot.food.search;

import com.nutritrack.bot.food.model.FoodSource;
import com.nutritrack.bot.food.model.Nutrients;
import com.nutritrack.bot.food.model.PrepState;

/**
 * One line of a search result list: the user's own foods/recipes (prompts 03/04) or a reference food.
 *
 * @param per100 energy and macros per 100 g (per 100 ml if {@code basisUnit} is ml; per 100 g cooked for a
 *               recipe); single values are null when unknown, the whole record is null for a weight-only recipe
 */
public record FoodSearchResult(Type type, long id, String name, String brand, PrepState state, String basisUnit,
                               FoodSource source, Nutrients per100) {

    /** Energy per 100 g (100 ml), null if unknown. */
    public Double kcalPer100() {
        return per100 == null ? null : per100.kcal();
    }

    public enum Type {
        USER_FOOD,
        USER_RECIPE,
        REFERENCE_FOOD
    }
}
