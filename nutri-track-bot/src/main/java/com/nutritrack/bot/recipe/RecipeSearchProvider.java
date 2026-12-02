package com.nutritrack.bot.recipe;

import com.nutritrack.bot.food.model.FoodSource;
import com.nutritrack.bot.food.model.PrepState;
import com.nutritrack.bot.food.search.FoodSearchResult;
import com.nutritrack.bot.food.search.SearchQuery;
import com.nutritrack.bot.food.search.UserFoodSearchProvider;
import com.nutritrack.bot.recipe.model.RecipeVersion;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The user's own recipes in food search (they come before reference foods): a recipe matches when
 * every query word is a word (or the start of a word) of its name. Exact names rank first. The
 * result id is the recipe id ({@link FoodSearchResult.Type#USER_RECIPE}).
 */
@Component
@Order(0)
public class RecipeSearchProvider implements UserFoodSearchProvider {

    private final RecipeRepository repository;

    public RecipeSearchProvider(RecipeRepository repository) {
        this.repository = repository;
    }

    @Override
    public List<FoodSearchResult> search(long userId, SearchQuery query, Locale lang, int limit) {
        return repository.activeRecipes(userId).stream()
                .filter(listed -> matches(listed.recipe().name(), query))
                .sorted(Comparator.comparingInt(listed -> exact(listed.recipe().name(), query) ? 0 : 1))
                .limit(limit)
                .map(listed -> toResult(listed.latest()))
                .toList();
    }

    /** Every query word starts a word of the name. */
    public static boolean matches(String name, SearchQuery query) {
        if (query.isEmpty()) {
            return false;
        }
        List<String> words = Arrays.asList(SearchQuery.normalize(name).split(" "));
        return query.tokens().stream().allMatch(token -> words.stream().anyMatch(w -> w.startsWith(token)));
    }

    /** The query is the recipe's name (state words aside), e.g. "buckwheat with chicken raw". */
    public static boolean exact(String name, SearchQuery query) {
        return !query.isEmpty() && SearchQuery.normalize(name).equals(query.text());
    }

    private static FoodSearchResult toResult(RecipeVersion v) {
        return new FoodSearchResult(FoodSearchResult.Type.USER_RECIPE, v.recipeId(), v.recipeName(), null,
                PrepState.COOKED, v.per100Cooked() == null ? null : v.per100Cooked().kcal(), "g", FoodSource.USER);
    }
}
