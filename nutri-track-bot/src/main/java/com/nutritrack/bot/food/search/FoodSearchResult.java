package com.nutritrack.bot.food.search;

import com.nutritrack.bot.food.model.FoodSource;
import com.nutritrack.bot.food.model.PrepState;

/**
 * One line of a search result list: the user's own foods/recipes (prompts 03/04) or a reference food.
 *
 * @param kcalPer100 energy per 100 g (per 100 ml if {@code basisUnit} is ml), null if unknown
 */
public record FoodSearchResult(Type type, long id, String name, String brand, PrepState state, Double kcalPer100,
                               String basisUnit, FoodSource source) {

    public enum Type {
        USER_FOOD,
        USER_RECIPE,
        REFERENCE_FOOD
    }
}
