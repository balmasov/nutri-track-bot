package com.nutritrack.bot.telegram;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nutritrack.bot.barcode.BotApiFileDownloader;
import com.nutritrack.bot.barcode.TelegramFileDownloader;
import com.nutritrack.bot.core.UpdateDispatcher;
import com.nutritrack.bot.miniapp.MiniAppButtons;
import com.nutritrack.bot.service.telegram.CountCaloriesBot;
import com.nutritrack.bot.service.telegram.impl.CountCaloriesBotImpl;
import com.nutritrack.bot.service.telegram.impl.LoggingCountCaloriesBot;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.telegram.telegrambots.bots.DefaultAbsSender;
import org.telegram.telegrambots.bots.DefaultBotOptions;
import org.telegram.telegrambots.meta.bots.AbsSender;

/**
 * Telegram wiring, selected by {@code bot.mode}:
 * <ul>
 *     <li>{@code polling} (default): Bot API sender + long-polling session ({@link TelegramPollingRunner}).</li>
 *     <li>{@code webhook}: reserved. A webhook controller can be added that calls
 *         {@link UpdateDispatcher#dispatch}; the core does not change.</li>
 *     <li>{@code none}: no Telegram connection; replies are only logged (tests, local experiments).</li>
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
public class TelegramConfig {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnExpression("!'${bot.mode:polling}'.equalsIgnoreCase('none')")
    static class TelegramApiConfig {

        @Bean
        DefaultAbsSender telegramSender(BotProperties properties) {
            if (!properties.hasToken()) {
                throw new BotConfigurationException(
                        "BOT_TOKEN is not set, so the bot cannot connect to Telegram.",
                        "Get a token from @BotFather and put BOT_TOKEN=<token> into .env (see .env.example), "
                                + "or export it as an environment variable. To start without Telegram, set BOT_MODE=none.");
            }
            if (properties.mode() == BotProperties.Mode.WEBHOOK) {
                throw new BotConfigurationException(
                        "bot.mode=webhook is reserved, but no webhook controller is implemented yet.",
                        "Use BOT_MODE=polling (the default).");
            }
            return new DefaultAbsSender(new DefaultBotOptions(), properties.token()) {
            };
        }

        @Bean
        CountCaloriesBot countCaloriesBot(AbsSender telegramSender) {
            return new CountCaloriesBotImpl(telegramSender);
        }

        @Bean
        TelegramFileDownloader telegramFileDownloader(DefaultAbsSender telegramSender) {
            return new BotApiFileDownloader(telegramSender);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "bot.mode", havingValue = "polling", matchIfMissing = true)
    static class PollingConfig {

        @Bean
        TelegramPollingRunner telegramPollingRunner(BotProperties properties,
                                                    AbsSender telegramSender,
                                                    UpdateDispatcher dispatcher,
                                                    ObjectMapper objectMapper,
                                                    MiniAppButtons miniAppButtons) {
            return new TelegramPollingRunner(properties, telegramSender, dispatcher, objectMapper,
                    miniAppButtons.menuButton().orElse(null));
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "bot.mode", havingValue = "none")
    static class NoTelegramConfig {

        @Bean
        CountCaloriesBot countCaloriesBot() {
            return new LoggingCountCaloriesBot();
        }

        @Bean
        TelegramFileDownloader telegramFileDownloader() {
            return (fileId, maxBytes) -> {
                throw new java.io.IOException("bot.mode=none: no Telegram connection to download " + fileId);
            };
        }
    }
}
