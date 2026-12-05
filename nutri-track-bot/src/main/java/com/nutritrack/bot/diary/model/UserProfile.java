package com.nutritrack.bot.diary.model;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Locale;

/**
 * Per-user preferences ({@code user_profile}).
 *
 * @param lang manual language override ("en"/"ru") or null to follow the Telegram language
 */
public record UserProfile(long userId, String lang, ZoneId zone, DisplayUnit displayUnit, String trackingMode) {

    public static final ZoneId DEFAULT_ZONE = ZoneId.of("America/New_York");

    public static UserProfile defaults(long userId) {
        return new UserProfile(userId, null, DEFAULT_ZONE, DisplayUnit.G, FULL);
    }

    /** The language to answer in: the override, else Russian for a Russian Telegram client, else English. */
    public Locale locale(Locale telegramLocale) {
        String language = lang != null ? lang
                : telegramLocale != null && "ru".equals(telegramLocale.getLanguage()) ? "ru" : "en";
        return Locale.forLanguageTag(language);
    }

    public static final String FULL = "full";
    public static final String LITE = "lite";

    /** Lite mode: log only energy-dense foods; /today shows kcal and protein only (prompt 07). */
    public boolean lite() {
        return LITE.equals(trackingMode);
    }

    public ZonedDateTime now(Clock clock) {
        return ZonedDateTime.now(clock.withZone(zone));
    }

    public LocalDate today(Clock clock) {
        return now(clock).toLocalDate();
    }

    public Meal defaultMeal(Clock clock) {
        return Meal.forLocalTime(now(clock).toLocalTime());
    }
}
