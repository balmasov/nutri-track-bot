package com.nutritrack.bot.flow;

import com.nutritrack.bot.core.UpdateProcessor;
import com.nutritrack.bot.support.CapturingTelegramBot;
import com.nutritrack.bot.support.TestTelegramConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.Map;

import static com.nutritrack.bot.support.Replies.inlineButtons;
import static com.nutritrack.bot.support.TestUpdates.callback;
import static com.nutritrack.bot.support.TestUpdates.text;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Cutover rehearsal: the app starts against a copy of the pre-Flyway production schema (with data).
 * Flyway must baseline it at V1, apply only the later migrations, and existing users must keep their dishes
 * (migrated to weight-only recipes by V5).
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = "bot.mode=none")
@Import(TestTelegramConfig.class)
class LegacyDatabaseBaselineIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withInitScript("db/legacy-schema.sql");

    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    UpdateProcessor processor;
    @Autowired
    CapturingTelegramBot bot;

    @Test
    void existingSchemaIsBaselinedAndOnlyNewMigrationsRun() {
        List<Map<String, Object>> history = jdbc.queryForList(
                "SELECT version, type, success FROM nutri_bot.flyway_schema_history ORDER BY installed_rank");

        assertThat(history).extracting(row -> row.get("version") + ":" + row.get("type"))
                .containsExactly("1:BASELINE", "2:SQL", "3:SQL", "4:SQL", "5:SQL", "6:SQL", "7:SQL", "8:SQL", "9:SQL", "10:SQL", "11:SQL", "12:SQL", "13:SQL", "14:SQL");
        assertThat(history).allSatisfy(row -> assertThat(row.get("success")).isEqualTo(true));
    }

    @Test
    void legacyDishesBecomeWeightOnlyRecipesAndKeepTheRawToCookedAnswer() {
        assertThat(jdbc.queryForMap("""
                SELECT r.user_id, r.name, r.legacy_food_id, v.version_no, v.raw_total_g, v.cooked_weight_g,
                       v.weight_only, v.status, v.kcal_total
                FROM nutri_bot.recipe r JOIN nutri_bot.recipe_version v ON v.recipe_id = r.id
                WHERE r.user_id = 555"""))
                .containsEntry("name", "buckwheat").containsEntry("version_no", 1)
                .containsEntry("weight_only", true).containsEntry("status", "ready")
                .containsEntry("kcal_total", null)
                .satisfies(row -> {
                    assertThat(((Number) row.get("raw_total_g")).doubleValue()).isEqualTo(100);
                    assertThat(((Number) row.get("cooked_weight_g")).doubleValue()).isEqualTo(280);
                });
        // An unfinished "Preparing" (no cooked weight yet) is not migrated.
        assertThat(jdbc.queryForObject("SELECT count(*) FROM nutri_bot.recipe WHERE user_id = 556", Integer.class)).isZero();
        // The legacy table is kept as it was.
        assertThat(jdbc.queryForObject("SELECT count(*) FROM nutri_bot.foods", Integer.class)).isEqualTo(2);

        processor.process(text(555L, "Recipes", "en"));
        InlineKeyboardButton dish = inlineButtons(bot.lastSent()).get(0);
        assertThat(dish.getText()).isEqualTo("buckwheat · 100 g → 280 g");

        processor.process(callback(555L, dish.getCallbackData(), 1, "en"));
        assertThat(bot.edited()).last().satisfies(card -> assertThat(card.getText())
                .isEqualTo("buckwheat · version 1\nPot: 280 g cooked from 100 g raw\n\nAdd ingredients to get calories: tap ✏️ Edit."));
        String rawCooked = bot.edited().get(bot.edited().size() - 1).getReplyMarkup().getKeyboard().get(0).get(0).getCallbackData();
        processor.process(callback(555L, rawCooked, 1, "en"));
        processor.process(text(555L, "70", "en"));
        // The original bot: 70 / 100 × 280
        assertThat(bot.lastSent().getText()).startsWith("70 g raw → you need 196 g of cooked buckwheat.");
    }

    @Test
    void usersInARetiredStepAreBackInTheMainMenu() {
        assertThat(jdbc.queryForObject("SELECT step FROM nutri_bot.users WHERE id = 556", String.class)).isEqualTo("STEEPLES");

        processor.process(text(556L, "35", "en"));

        // "35" is no longer an answer to "how many grams of raw ...": it is free text in the main menu.
        assertThat(bot.lastSent().getText()).startsWith("I couldn't read that as food.");
        assertThat(jdbc.queryForObject("SELECT step FROM nutri_bot.users WHERE id = 556", String.class)).isEqualTo("STEEPLES");
    }
}
