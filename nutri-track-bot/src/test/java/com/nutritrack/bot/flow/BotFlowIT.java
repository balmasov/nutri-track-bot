package com.nutritrack.bot.flow;

import com.nutritrack.bot.core.UpdateDispatcher;
import com.nutritrack.bot.support.CapturingTelegramBot;
import com.nutritrack.bot.support.TestTelegramConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static com.nutritrack.bot.support.Replies.inlineButtons;
import static com.nutritrack.bot.support.TestUpdates.callback;
import static com.nutritrack.bot.support.TestUpdates.text;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * End-to-end: real PostgreSQL 16 (Testcontainers), Flyway migrations, the per-chat executor and the
 * step machine; only Telegram is replaced by a capturing fake.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "bot.mode=none")
@Import(TestTelegramConfig.class)
class BotFlowIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    UpdateDispatcher dispatcher;
    @Autowired
    CapturingTelegramBot bot;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    TestRestTemplate http;

    @BeforeEach
    void cleanUp() {
        jdbc.update("DELETE FROM nutri_bot.recipe_pending");
        jdbc.update("DELETE FROM nutri_bot.recipe");
        jdbc.update("DELETE FROM nutri_bot.foods");
        jdbc.update("DELETE FROM nutri_bot.users");
        bot.clear();
    }

    @Test
    void flywayCreatesSchemaOnEmptyDatabase() {
        List<String> versions = jdbc.queryForList(
                "SELECT version FROM nutri_bot.flyway_schema_history WHERE success AND version IS NOT NULL ORDER BY installed_rank",
                String.class);
        assertThat(versions).containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12", "13", "14");
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM pg_indexes WHERE schemaname = 'nutri_bot' AND indexname = 'idx_foods_user_id'",
                Integer.class)).isEqualTo(1);
    }

    @Test
    void healthEndpointIncludesDatabase() {
        ResponseEntity<Map> response = http.getForEntity("/actuator/health", Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("status", "UP");
        // details are hidden by default, the db indicator is part of the aggregate
        ResponseEntity<Map> readiness = http.getForEntity("/actuator/health/readiness", Map.class);
        assertThat(readiness.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void preparingAndEatingKeepWorkingAsAWeightOnlyRecipe() throws Exception {
        assertThat(reply(text("/start")).getText()).startsWith("Hello! This bot will help you");

        // "Preparing" (old keyboards) starts a recipe; without ingredients it is weights only.
        assertThat(reply(text("Preparing")).getText()).startsWith("What are you cooking?");
        SendMessage ingredients = reply(text("Rice"));
        assertThat(ingredients.getText()).contains("Rice — ingredients (0):");
        assertThat(userStep(1984L)).isEqualTo("RECIPE_INGREDIENTS");
        dispatcher.dispatch(callback(button(ingredients, "✅ Done").getCallbackData(), 100)).get(10, TimeUnit.SECONDS);
        assertThat(bot.edited()).last().satisfies(e -> assertThat(e.getText())
                .startsWith("Rice without ingredients: you get the raw → cooked gram answer, but no calories."));
        SendMessage weighing = reply(text("200"));
        assertThat(weighing.getText()).isEqualTo("Weigh the cooked Rice without the pot and send the weight, e.g. 1000 g.");
        SendMessage card = reply(text("430"));
        assertThat(card.getText()).isEqualTo("Rice · version 1\nPot: 430 g cooked from 200 g raw\n\n"
                + "Add ingredients to get calories: tap ✏️ Edit.");
        assertThat(jdbc.queryForMap("SELECT raw_total_g, cooked_weight_g, weight_only, status FROM nutri_bot.recipe_version"))
                .containsEntry("weight_only", true).containsEntry("status", "ready");
        assertThat(userStep(1984L)).isEqualTo("STEEPLES");

        // "Eating" (old keyboards): the recipe list → raw → cooked answer, the original formula
        SendMessage list = reply(text("Eating"));
        InlineKeyboardButton rice = inlineButtons(list).get(0);
        assertThat(rice.getText()).isEqualTo("Rice · 200 g → 430 g");
        dispatcher.dispatch(callback(rice.getCallbackData(), 101)).get(10, TimeUnit.SECONDS);
        InlineKeyboardButton rawCooked = bot.edited().get(bot.edited().size() - 1).getReplyMarkup().getKeyboard().get(0).get(0);
        assertThat(rawCooked.getText()).isEqualTo("⚖️ Raw → cooked");
        assertThat(reply(callback(rawCooked.getCallbackData(), 102)).getText())
                .isEqualTo("How much raw Rice do you want to eat? Send the raw weight, e.g. 70 g: I'll tell you how much of the cooked dish that is.");
        assertThat(reply(text("35")).getText()).startsWith("35 g raw → you need 75 g of cooked Rice.");
        assertThat(userStep(1984L)).isEqualTo("STEEPLES");
    }

    @Test
    void cancelAndDeleteFlow() throws Exception {
        reply(text("Preparing"));
        reply(text("soup"));
        assertThat(reply(text("/cancel")).getText()).isEqualTo("You can start over now!");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM nutri_bot.recipe", Integer.class)).isZero();
        assertThat(userStep(1984L)).isEqualTo("STEEPLES");

        assertThat(reply(text("/delete")).getText()).startsWith("To remove a recipe, open it and tap 🗄 Archive.");
        assertThat(reply(text("/help")).getText()).startsWith("It seems you need help navigating this bot.");
    }

    @Test
    void updatesOfManyUsersArrivingTogetherKeepEachDialogConsistent() throws Exception {
        // All updates are dispatched at once, as a polling batch would be. Updates of one chat must
        // be applied in order, otherwise the step machine would see e.g. the name before "Preparing".
        List<CompletableFuture<Void>> futures = new ArrayList<>();
        int users = 20;
        for (int round = 0; round < 4; round++) {
            for (long user = 1; user <= users; user++) {
                String message = switch (round) {
                    case 0 -> "Preparing";
                    case 1 -> "dish" + user;
                    case 2 -> "Today";
                    default -> "Preparing";
                };
                futures.add(dispatcher.dispatch(text(user, message, "en")));
            }
        }
        CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).get(60, TimeUnit.SECONDS);

        for (long user = 1; user <= users; user++) {
            assertThat(jdbc.queryForList("SELECT name FROM nutri_bot.recipe WHERE user_id = ?", String.class, user))
                    .containsExactly("dish" + user);
            assertThat(userStep(user)).isEqualTo("RECIPE_NAMING");
        }
        assertThat(bot.sent()).hasSize(users * 4);
    }

    private static InlineKeyboardButton button(SendMessage message, String text) {
        return inlineButtons(message).stream().filter(b -> b.getText().equals(text)).findFirst()
                .orElseThrow(() -> new AssertionError("No button " + text + " in " + inlineButtons(message)));
    }

    private SendMessage reply(Update update) throws Exception {
        int before = bot.sent().size();
        dispatcher.dispatch(update).get(10, TimeUnit.SECONDS);
        List<SendMessage> sent = bot.sent();
        assertThat(sent).as("replies to %s", update).hasSize(before + 1);
        return sent.get(sent.size() - 1);
    }

    private String userStep(long userId) {
        return jdbc.queryForObject("SELECT upper(step) FROM nutri_bot.users WHERE id = ?", String.class, userId);
    }
}
