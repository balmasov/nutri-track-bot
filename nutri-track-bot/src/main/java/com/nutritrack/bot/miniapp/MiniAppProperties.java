package com.nutritrack.bot.miniapp;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * {@code miniapp.*}: the Telegram Mini App companion (prompt 08 C).
 *
 * @param url               public HTTPS URL of the SPA (e.g. {@code https://bot.example.com/app/}); blank: the bot
 *                          shows no "Open app" buttons (the SPA and its API are still served)
 * @param authMaxAge        how old the {@code auth_date} of Telegram {@code initData} may be
 * @param decodeConcurrency photos decoded at the same time by the upload fallback of the scanner
 */
@ConfigurationProperties(prefix = "miniapp")
public record MiniAppProperties(String url,
                                @DefaultValue("24h") Duration authMaxAge,
                                @DefaultValue("2") int decodeConcurrency) {

    public boolean configured() {
        return url != null && !url.isBlank();
    }
}
