package com.nutritrack.bot.food.search;

import java.util.List;
import java.util.Locale;

/**
 * Extension point for the user's own recent/frequent foods and recipes (prompts 03 and 04). Results
 * of all providers come first in {@link FoodSearchService#search}, in bean order.
 */
public interface UserFoodSearchProvider {

    List<FoodSearchResult> search(long userId, SearchQuery query, Locale lang, int limit);
}
