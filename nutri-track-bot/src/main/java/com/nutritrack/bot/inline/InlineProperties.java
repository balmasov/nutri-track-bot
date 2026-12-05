package com.nutritrack.bot.inline;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code inline.*}: inline-mode food search (prompt 08 A).
 *
 * @param cacheSeconds how long Telegram may cache the answer to one query of one user ({@code cache_time};
 *                     answers are always {@code is_personal} because the user's own recipes are included)
 */
@ConfigurationProperties(prefix = "inline")
public record InlineProperties(@DefaultValue("30") int cacheSeconds) {
}
