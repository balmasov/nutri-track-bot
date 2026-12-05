package com.nutritrack.bot.recipe;

import com.nutritrack.bot.core.CallbackData;
import com.nutritrack.bot.diary.model.Meal;
import com.nutritrack.bot.food.search.SearchQuery;
import com.nutritrack.bot.recipe.bot.RecipeBotService;
import com.nutritrack.bot.recipe.bot.RecipeDraft;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Callback encodings and recipe name matching. */
class RecipeTextsTest {

    @Test
    void draftRoundTripsAndFitsCallbackData() {
        RecipeDraft draft = new RecipeDraft(9_223_372_036_854L, 1234.56, Meal.DINNER, 617.25);

        String encoded = draft.encode();

        assertThat(encoded).isEqualTo("9223372036854_1234.6_d_617.3");
        assertThat(RecipeDraft.decode(encoded)).contains(new RecipeDraft(9_223_372_036_854L, 1234.6, Meal.DINNER, 617.3));
        assertThat(CallbackData.of(RecipeBotService.FEATURE, RecipeBotService.CONFIRM, encoded).encode()).hasSizeLessThan(64);
        assertThat(RecipeDraft.decode("1_x_d")).isEmpty();
        assertThat(RecipeDraft.decode("1_100_z")).isEmpty();
        assertThat(draft.withGrams(300).rawGrams()).isNull();
    }

    @Test
    void recipeNamesMatchByWordStarts() {
        SearchQuery query = SearchQuery.parse("buckw chick");

        assertThat(RecipeSearchProvider.matches("Buckwheat with chicken", query)).isTrue();
        assertThat(RecipeSearchProvider.matches("Buckwheat", query)).isFalse();
        assertThat(RecipeSearchProvider.exact("Buckwheat with chicken", SearchQuery.parse("buckwheat with chicken raw")))
                .isTrue();
        assertThat(RecipeSearchProvider.exact("Гречка с курицей", SearchQuery.parse("гречка с курицей"))).isTrue();
        assertThat(RecipeSearchProvider.exact("Buckwheat with chicken", SearchQuery.parse("buckwheat"))).isFalse();
    }
}
