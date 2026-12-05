package com.nutritrack.bot.telegram;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nutritrack.bot.core.UpdateDispatcher;
import com.nutritrack.bot.service.telegram.CountCaloriesBot;
import com.nutritrack.bot.service.telegram.impl.LoggingCountCaloriesBot;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.diagnostics.FailureAnalysis;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

class TelegramConfigTest {

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(BotProperties.class)
    static class PropertiesConfig {
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(PropertiesConfig.class, TelegramConfig.class)
            .withBean(UpdateDispatcher.class, () -> Mockito.mock(UpdateDispatcher.class))
            .withBean(ObjectMapper.class, ObjectMapper::new);

    @Test
    void missingTokenFailsStartupWithClearMessage() {
        runner.withPropertyValues("bot.token=").run(context -> {
            assertThat(context).hasFailed();
            Throwable failure = context.getStartupFailure();
            BotConfigurationException cause = findCause(failure);
            assertThat(cause.getMessage()).contains("BOT_TOKEN is not set");

            FailureAnalysis analysis = new BotConfigurationFailureAnalyzer().analyze(failure);
            assertThat(analysis.getDescription()).contains("BOT_TOKEN");
            assertThat(analysis.getAction()).contains(".env");
        });
    }

    @Test
    void webhookModeIsReserved() {
        runner.withPropertyValues("bot.token=123:abc", "bot.mode=webhook").run(context -> {
            assertThat(context).hasFailed();
            assertThat(findCause(context.getStartupFailure()).getMessage()).contains("webhook");
        });
    }

    @Test
    void noneModeNeedsNoTokenAndOnlyLogs() {
        runner.withPropertyValues("bot.mode=none").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(CountCaloriesBot.class)).isInstanceOf(LoggingCountCaloriesBot.class);
            assertThat(context).doesNotHaveBean(TelegramPollingRunner.class);
        });
    }

    private static BotConfigurationException findCause(Throwable failure) {
        Throwable current = failure;
        while (current != null) {
            if (current instanceof BotConfigurationException e) {
                return e;
            }
            current = current.getCause();
        }
        throw new AssertionError("No BotConfigurationException in " + failure);
    }
}
