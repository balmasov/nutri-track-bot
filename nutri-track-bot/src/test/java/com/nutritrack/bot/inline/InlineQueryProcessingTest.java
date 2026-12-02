package com.nutritrack.bot.inline;

import com.nutritrack.bot.core.UpdateKeys;
import com.nutritrack.bot.food.model.FoodSource;
import com.nutritrack.bot.food.model.Nutrients;
import com.nutritrack.bot.food.model.PrepState;
import com.nutritrack.bot.food.search.FoodSearchResult;
import com.nutritrack.bot.food.search.FoodSearchService;
import com.nutritrack.bot.service.AbstractStepTest;
import com.nutritrack.bot.support.TestUpdates;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.telegram.telegrambots.meta.api.methods.AnswerInlineQuery;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.inlinequery.inputmessagecontent.InputTextMessageContent;
import org.telegram.telegrambots.meta.api.objects.inlinequery.result.InlineQueryResultArticle;

import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Inline queries through {@link com.nutritrack.bot.core.UpdateProcessor}: answered by {@link InlineSearchService}
 * without the step machine (no user lookup, no chat message), debounced, personal and briefly cached. Search is
 * mocked; values below are test data, not nutrition facts. There is no profile (the JDBC layer is a mock), so
 * the Telegram language decides.
 */
class InlineQueryProcessingTest extends AbstractStepTest {

    private static final long USER = TestUpdates.USER_ID;

    @MockitoBean
    FoodSearchService search;

    private static final FoodSearchResult RECIPE = new FoodSearchResult(FoodSearchResult.Type.USER_RECIPE, 7,
            "Rice pilaf", null, PrepState.COOKED, "g", FoodSource.USER, new Nutrients(150.0, 5.0, 4.0, 22.5, null, null, null));
    private static final FoodSearchResult WEIGHT_ONLY = new FoodSearchResult(FoodSearchResult.Type.USER_RECIPE, 8,
            "Rice soup", null, PrepState.COOKED, "g", FoodSource.USER, null);
    private static final FoodSearchResult RICE = new FoodSearchResult(FoodSearchResult.Type.REFERENCE_FOOD, 42,
            "Rice, white, cooked", null, PrepState.COOKED, "g", FoodSource.FDC_SR_LEGACY,
            new Nutrients(130.0, 2.69, null, 28.17, null, null, null));

    @Test
    void searchResultsBecomeArticlesWithACardAndNoChatMessage() {
        when(search.search(eq(USER), eq("rice"), any(Locale.class), eq(InlineSearchService.MAX_RESULTS)))
                .thenReturn(List.of(RECIPE, WEIGHT_ONLY, RICE));

        AnswerInlineQuery answer = answer(TestUpdates.inlineQuery(USER, "  rice ", "en"));

        assertThat(answer.getIsPersonal()).isTrue();
        assertThat(answer.getCacheTime()).isEqualTo(30);
        List<InlineQueryResultArticle> articles = articles(answer);
        assertThat(articles).extracting(InlineQueryResultArticle::getId).containsExactly("r7", "f42");
        assertThat(articles).extracting(InlineQueryResultArticle::getTitle)
                .containsExactly("🍲 Rice pilaf", "Rice, white, cooked");
        assertThat(articles).extracting(InlineQueryResultArticle::getDescription).containsExactly(
                "150 kcal · P 5 g · F 4 g · C 22.5 g per 100 g · my recipe",
                "130 kcal · P 2.7 g · F — g · C 28.2 g per 100 g · cooked");
        assertThat(text(articles.get(0))).isEqualTo("""
                🍲 Rice pilaf · my recipe
                Per 100 g cooked: 150 kcal · protein 5 g · fat 4 g · carbs 22.5 g
                Source: my own recipe (latest cooking)""");
        assertThat(text(articles.get(1))).isEqualTo("""
                Rice, white, cooked · cooked
                Per 100 g: 130 kcal · protein 2.7 g · fat — g · carbs 28.2 g
                Source: USDA FoodData Central, SR Legacy""");

        // Not a dialog update: no user lookup or step change, nothing sent to a chat.
        assertThat(bot.sent()).isEmpty();
        verifyNoInteractions(userSql);
    }

    @Test
    void russianClientGetsRussianTexts() {
        when(search.search(anyLong(), anyString(), any(Locale.class), anyInt())).thenReturn(List.of(RICE));

        InlineQueryResultArticle article = articles(answer(TestUpdates.inlineQuery(USER, "рис", "ru"))).get(0);

        assertThat(article.getDescription()).isEqualTo("130 ккал · Б 2.7 г · Ж — г · У 28.2 г на 100 г · готовый");
        assertThat(text(article)).startsWith("Rice, white, cooked · готовый\nНа 100 г: 130 ккал")
                .endsWith("Источник: USDA FoodData Central, SR Legacy");
        verify(search).search(USER, "рис", Locale.forLanguageTag("ru"), InlineSearchService.MAX_RESULTS);
    }

    @Test
    void queriesShorterThanTwoCharactersAreAnsweredEmptyWithoutSearching() {
        assertThat(answer(TestUpdates.inlineQuery(USER, " r ", "en")).getResults()).isEmpty();
        assertThat(answer(TestUpdates.inlineQuery(USER, "", "en")).getResults()).isEmpty();
        verify(search, never()).search(anyLong(), anyString(), any(), anyInt());
    }

    @Test
    void aFailingSearchIsOnlyLogged() {
        when(search.search(anyLong(), anyString(), any(Locale.class), anyInt())).thenThrow(new IllegalStateException("db down"));

        processor.process(TestUpdates.inlineQuery(USER, "rice", "en"));

        assertThat(bot.inlineAnswers()).isEmpty();
        assertThat(bot.sent()).isEmpty();
    }

    @Test
    void inlineQueriesAreOrderedOnTheUsersLane() {
        Update update = TestUpdates.inlineQuery(USER, "rice", "en");
        assertThat(UpdateKeys.orderingKey(update)).isEqualTo(USER);
    }

    private AnswerInlineQuery answer(Update update) {
        int before = bot.inlineAnswers().size();
        processor.process(update);
        List<AnswerInlineQuery> answers = bot.inlineAnswers();
        assertThat(answers).hasSize(before + 1);
        AnswerInlineQuery answer = answers.get(answers.size() - 1);
        assertThat(answer.getInlineQueryId()).isEqualTo(update.getInlineQuery().getId());
        return answer;
    }

    private static List<InlineQueryResultArticle> articles(AnswerInlineQuery answer) {
        return answer.getResults().stream().map(InlineQueryResultArticle.class::cast).toList();
    }

    private static String text(InlineQueryResultArticle article) {
        return ((InputTextMessageContent) article.getInputMessageContent()).getMessageText();
    }
}
