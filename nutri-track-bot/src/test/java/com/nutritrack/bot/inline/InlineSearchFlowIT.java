package com.nutritrack.bot.inline;

import com.nutritrack.bot.core.UpdateDispatcher;
import com.nutritrack.bot.diary.model.DisplayUnit;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.food.fdc.FdcImporter;
import com.nutritrack.bot.support.CapturingTelegramBot;
import com.nutritrack.bot.support.FdcFixtures;
import com.nutritrack.bot.support.TestTelegramConfig;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.telegram.telegrambots.meta.api.methods.AnswerInlineQuery;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.inlinequery.inputmessagecontent.InputTextMessageContent;
import org.telegram.telegrambots.meta.api.objects.inlinequery.result.InlineQueryResultArticle;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static com.nutritrack.bot.support.Replies.inlineButtons;
import static com.nutritrack.bot.support.TestUpdates.callback;
import static com.nutritrack.bot.support.TestUpdates.inlineQuery;
import static com.nutritrack.bot.support.TestUpdates.text;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Prompt 08 A end to end on real PostgreSQL with the FDC fixtures: {@code @bot rice cooked} from someone who
 * never used the bot (Telegram language, nothing stored) and from a user with a recipe, a Russian override and
 * ounces (recipe first, Russian texts, per-oz line). Numbers come from the fixture database.
 */
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@SpringBootTest(properties = {"bot.mode=none", "off.live.enabled=false", "inline.cache-seconds=15"})
@Import(TestTelegramConfig.class)
class InlineSearchFlowIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    private static final AtomicLong USERS = new AtomicLong(18000);
    private static final AtomicLong MESSAGE_IDS = new AtomicLong(1800);

    @Autowired
    FdcImporter importer;
    @Autowired
    UpdateDispatcher dispatcher;
    @Autowired
    CapturingTelegramBot bot;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    UserProfileService profiles;

    long user;

    @BeforeAll
    void importFixtures() throws Exception {
        importer.importAll(FdcFixtures.all());
    }

    @BeforeEach
    void newUser() {
        user = USERS.incrementAndGet();
        bot.clear();
    }

    @Test
    void strangerGetsGenericFoodsInTheirLanguageAndNothingIsStored() throws Exception {
        AnswerInlineQuery answer = answer(inlineQuery(user, "rice cooked", "en"));

        assertThat(answer.getIsPersonal()).isTrue();
        assertThat(answer.getCacheTime()).isEqualTo(15);
        List<InlineQueryResultArticle> articles = articles(answer);
        assertThat(articles).hasSizeBetween(1, InlineSearchService.MAX_RESULTS);
        InlineQueryResultArticle first = articles.get(0);
        assertThat(first.getTitle()).isEqualTo("Rice, white, cooked, no added fat");
        assertThat(first.getId()).startsWith("f");
        assertThat(first.getDescription()).isEqualTo(expectedDescription(Long.parseLong(first.getId().substring(1))));
        System.out.println("INLINE EN description: " + first.getDescription());
        System.out.println("INLINE EN card:\n" + cardText(first));
        assertThat(cardText(first)).startsWith("Rice, white, cooked, no added fat · cooked\nPer 100 g: ")
                .contains(" kcal · protein ").doesNotContain("oz").contains("\nSource: USDA FoodData Central");

        assertThat(bot.sent()).isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM nutri_bot.users WHERE id = ?", Long.class, user)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM nutri_bot.user_profile WHERE user_id = ?", Long.class, user))
                .isZero();

        // Debounce: one character is answered empty.
        assertThat(answer(inlineQuery(user, "r", "en")).getResults()).isEmpty();
    }

    @Test
    void ownRecipeComesFirstInTheProfileLanguageAndUnit() throws Exception {
        createRecipe("Rice with buckwheat", List.of("гречка 100 г", "кефир 200 g"), "900");
        profiles.setLanguage(user, "ru");
        profiles.setDisplayUnit(user, DisplayUnit.OZ);
        String stepBefore = step();

        List<InlineQueryResultArticle> articles = articles(answer(inlineQuery(user, "rice", "en")));

        long recipeId = jdbc.queryForObject("SELECT id FROM nutri_bot.recipe WHERE user_id = ?", Long.class, user);
        InlineQueryResultArticle recipe = articles.get(0);
        assertThat(recipe.getId()).isEqualTo("r" + recipeId);
        assertThat(recipe.getTitle()).isEqualTo("🍲 Rice with buckwheat");
        assertThat(recipe.getDescription()).matches("\\d+ ккал · Б [\\d.]+ г · Ж [\\d.]+ г · У [\\d.]+ г на 100 г · мой рецепт");
        System.out.println("INLINE RU recipe description: " + recipe.getDescription());
        System.out.println("INLINE RU recipe card:\n" + cardText(recipe));
        assertThat(cardText(recipe)).startsWith("🍲 Rice with buckwheat · мой рецепт\nНа 100 г готового: ")
                .contains("\nНа 1 унцию (28.35 г): ").endsWith("\nИсточник: мой рецепт (последняя готовка)");
        assertThat(articles.subList(1, articles.size())).extracting(InlineQueryResultArticle::getId)
                .allMatch(id -> id.startsWith("f"));

        // Another user does not see it.
        assertThat(articles(answer(inlineQuery(user + 500, "rice", "en"))))
                .extracting(InlineQueryResultArticle::getId).noneMatch(id -> id.startsWith("r"));
        assertThat(step()).isEqualTo(stepBefore);
        assertThat(bot.sent()).isEmpty();
    }

    // --- helpers -------------------------------------------------------------------------------------

    /** The description built from the database row (rounded like the bot: kcal 0, macros 1 decimal). */
    private String expectedDescription(long foodId) {
        return jdbc.queryForObject("""
                SELECT round(kcal_100g::numeric)::int || ' kcal · P ' || trim_scale(round(protein_100g::numeric, 1))
                    || ' g · F ' || trim_scale(round(fat_100g::numeric, 1)) || ' g · C '
                    || trim_scale(round(carbs_100g::numeric, 1)) || ' g per 100 g · cooked'
                FROM nutri_bot.food WHERE id = ?""", String.class, foodId);
    }

    private String step() {
        return jdbc.queryForObject("SELECT step FROM nutri_bot.users WHERE id = ?", String.class, user);
    }

    private AnswerInlineQuery answer(Update update) throws Exception {
        int before = bot.inlineAnswers().size();
        dispatcher.dispatch(update).get(10, TimeUnit.SECONDS);
        List<AnswerInlineQuery> answers = bot.inlineAnswers();
        assertThat(answers).hasSize(before + 1);
        return answers.get(answers.size() - 1);
    }

    private static List<InlineQueryResultArticle> articles(AnswerInlineQuery answer) {
        return answer.getResults().stream().map(InlineQueryResultArticle.class::cast).toList();
    }

    private static String cardText(InlineQueryResultArticle article) {
        return ((InputTextMessageContent) article.getInputMessageContent()).getMessageText();
    }

    private void createRecipe(String name, List<String> ingredients, String netWeight) throws Exception {
        click(send("Recipes"), "➕ New recipe");
        SendMessage last = send(name);
        for (String ingredient : ingredients) {
            last = send(ingredient);
            assertThat(last.getText()).startsWith("Added: ");
        }
        int edits = bot.edited().size();
        dispatcher.dispatch(callback(user, button(last, "✅ Done").getCallbackData(),
                (int) MESSAGE_IDS.incrementAndGet(), "en")).get(10, TimeUnit.SECONDS);
        assertThat(bot.edited()).hasSize(edits + 1);
        assertThat(send(netWeight).getText()).startsWith(name + " · version 1");
        bot.clear();
    }

    private SendMessage send(String message) throws Exception {
        return reply(text(user, message, "en"));
    }

    private SendMessage click(SendMessage message, String button) throws Exception {
        return reply(callback(user, button(message, button).getCallbackData(), (int) MESSAGE_IDS.incrementAndGet(), "en"));
    }

    private SendMessage reply(Update update) throws Exception {
        int before = bot.sent().size();
        dispatcher.dispatch(update).get(10, TimeUnit.SECONDS);
        List<SendMessage> sent = bot.sent();
        assertThat(sent).as("replies to %s", update).hasSize(before + 1);
        return sent.get(sent.size() - 1);
    }

    private static InlineKeyboardButton button(SendMessage message, String text) {
        return inlineButtons(message).stream().filter(b -> b.getText().equals(text)).findFirst()
                .orElseThrow(() -> new AssertionError("No button " + text + " in " + inlineButtons(message)));
    }
}
