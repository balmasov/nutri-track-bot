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
        jdbc.update("DELETE FROM nutri_bot.foods");
        jdbc.update("DELETE FROM nutri_bot.users");
        bot.clear();
    }

    @Test
    void flywayCreatesSchemaOnEmptyDatabase() {
        List<String> versions = jdbc.queryForList(
                "SELECT version FROM nutri_bot.flyway_schema_history WHERE success AND version IS NOT NULL ORDER BY installed_rank",
                String.class);
        assertThat(versions).containsExactly("1", "2", "3", "4");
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
    void fullCookingThenEatingFlow() throws Exception {
        assertThat(reply(text("/start")).getText()).startsWith("Hello! This bot will help you");

        // Cooking
        assertThat(reply(text("Preparing")).getText()).isEqualTo("What is the name of the food you are preparing?");
        assertThat(reply(text("Rice")).getText()).isEqualTo("How many grams of raw food did you prepare?");
        assertThat(reply(text("200")).getText()).isEqualTo("How many grams does the prepared food weigh?");
        assertThat(reply(text("430")).getText())
                .isEqualTo("Your food info:\nName: rice\nRaw weight: 200.0 gr\nPrepared weight: 430.0 gr");
        assertThat(jdbc.queryForMap("SELECT name, state, raw_weight, cooked_weight FROM nutri_bot.foods"))
                .containsEntry("name", "rice")
                .containsEntry("state", "COOKED")
                .containsEntry("raw_weight", 200L)
                .containsEntry("cooked_weight", 430L);

        // Eating
        SendMessage foodList = reply(text("Eating"));
        assertThat(foodList.getText()).isEqualTo("Select a food item:");
        InlineKeyboardButton riceButton = inlineButtons(foodList).get(0);
        assertThat(riceButton.getText()).isEqualTo("rice; raw: 200.0; prepared: 430.0");

        assertThat(reply(callback(riceButton.getCallbackData(), 100)).getText())
                .isEqualTo("How many grams of raw rice do you want to eat?");
        assertThat(bot.edited()).extracting(e -> e.getText()).containsExactly("Your choice was: rice");

        assertThat(reply(text("35")).getText()).isEqualTo("You need 75.25 grams of prepared rice");
        assertThat(userStep(1984L)).isEqualTo("STEEPLES");
        assertThat(jdbc.queryForObject("SELECT state FROM nutri_bot.foods", String.class)).isEqualTo("COOKED");
    }

    @Test
    void cancelAndDeleteFlow() throws Exception {
        reply(text("Preparing"));
        reply(text("soup"));
        assertThat(reply(text("/cancel")).getText()).isEqualTo("You can start over now!");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM nutri_bot.foods", Integer.class)).isZero();
        assertThat(userStep(1984L)).isEqualTo("STEEPLES");

        for (String dish : List.of("rice", "pasta")) {
            reply(text("Preparing"));
            reply(text(dish));
            reply(text("100"));
            reply(text("250"));
        }

        SendMessage deletion = reply(text("/delete"));
        List<InlineKeyboardButton> buttons = inlineButtons(deletion);
        assertThat(buttons).extracting(InlineKeyboardButton::getCallbackData).last().isEqualTo("delete all:1984");

        SendMessage afterOne = reply(callback(buttons.get(0).getCallbackData(), 200));
        assertThat(afterOne.getText()).startsWith("Your food rice was deleted.");
        assertThat(reply(callback("delete all:1984", 201)).getText()).isEqualTo("All your food was eaten.");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM nutri_bot.foods", Integer.class)).isZero();
        assertThat(reply(text("/help")).getText()).startsWith("It seems you need help navigating this bot.");
    }

    @Test
    void updatesOfManyUsersArrivingTogetherKeepEachDialogConsistent() throws Exception {
        // All updates are dispatched at once, as a polling batch would be. Updates of one chat must
        // be applied in order, otherwise the step machine would see e.g. "250" before "Preparing".
        List<CompletableFuture<Void>> futures = new ArrayList<>();
        int users = 20;
        for (int round = 0; round < 4; round++) {
            for (long user = 1; user <= users; user++) {
                String message = switch (round) {
                    case 0 -> "Preparing";
                    case 1 -> "dish" + user;
                    case 2 -> String.valueOf(100 + user);
                    default -> String.valueOf(300 + user);
                };
                futures.add(dispatcher.dispatch(text(user, message, "en")));
            }
        }
        CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).get(60, TimeUnit.SECONDS);

        for (long user = 1; user <= users; user++) {
            Map<String, Object> food = jdbc.queryForMap(
                    "SELECT name, state, raw_weight, cooked_weight FROM nutri_bot.foods WHERE user_id = ?", user);
            assertThat(food)
                    .containsEntry("name", "dish" + user)
                    .containsEntry("state", "COOKED")
                    .containsEntry("raw_weight", 100 + user)
                    .containsEntry("cooked_weight", 300 + user);
            assertThat(userStep(user)).isEqualTo("STEEPLES");
        }
        assertThat(bot.sent()).hasSize(users * 4);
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
