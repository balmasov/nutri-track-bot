package com.nutritrack.bot.telegram;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * {@code bot.*} settings, bound from {@code application.yml} (which reads environment variables).
 *
 * @param token    Telegram bot token from @BotFather ({@code BOT_TOKEN}). Required unless {@code mode=none}.
 * @param username bot username without {@code @} ({@code BOT_USERNAME}); optional, looked up via getMe if blank.
 * @param mode     how updates are received: {@code polling} (default), {@code webhook} (reserved for a future
 *                 webhook controller) or {@code none} (no Telegram connection; outgoing messages are only logged,
 *                 used by tests).
 * @param executor per-chat ordered executor settings.
 */
@ConfigurationProperties(prefix = "bot")
public record BotProperties(
        String token,
        String username,
        @DefaultValue("polling") Mode mode,
        @DefaultValue Executor executor) {

    public enum Mode {
        POLLING,
        WEBHOOK,
        NONE
    }

    /**
     * @param threads         number of single-thread lanes; updates of one chat always use the same lane.
     * @param shutdownTimeout how long to wait for in-flight updates on shutdown.
     */
    public record Executor(
            @DefaultValue("8") int threads,
            @DefaultValue("30s") Duration shutdownTimeout) {
    }

    public boolean hasToken() {
        return token != null && !token.isBlank();
    }
}
