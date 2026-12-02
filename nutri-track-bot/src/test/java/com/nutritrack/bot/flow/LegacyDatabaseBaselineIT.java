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
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.Map;

import static com.nutritrack.bot.support.Replies.inlineButtons;
import static com.nutritrack.bot.support.TestUpdates.text;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Cutover rehearsal: the app starts against a copy of the pre-Flyway production schema (with data).
 * Flyway must baseline it at V1, apply only the later migrations, and existing users must keep their food.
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
                .containsExactly("1:BASELINE", "2:SQL", "3:SQL", "4:SQL");
        assertThat(history).allSatisfy(row -> assertThat(row.get("success")).isEqualTo(true));
    }

    @Test
    void existingUserKeepsTheirFood() {
        processor.process(text(555L, "Eating", "en"));

        assertThat(bot.lastSent().getText()).isEqualTo("Select a food item:");
        assertThat(inlineButtons(bot.lastSent())).singleElement()
                .satisfies(b -> assertThat(b.getText()).isEqualTo("buckwheat; raw: 100.0; prepared: 280.0"));
    }
}
