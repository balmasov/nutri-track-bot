package com.nutritrack.bot.reminder;

import com.nutritrack.bot.diary.model.Meal;

import java.util.Arrays;
import java.util.Optional;

/**
 * A bot-initiated message a user can opt into. {@link #code()} is used in callback data and task instance ids,
 * {@link #logKind()} in {@code bot_message_log}.
 */
public enum ReminderKind {
    BREAKFAST('b', Meal.BREAKFAST),
    LUNCH('l', Meal.LUNCH),
    DINNER('d', Meal.DINNER),
    /** Evening summary of the day. */
    SUMMARY('e', null),
    /** Weekly food report. */
    WEEKLY('w', null);

    private final char code;
    private final Meal meal;

    ReminderKind(char code, Meal meal) {
        this.code = code;
        this.meal = meal;
    }

    public char code() {
        return code;
    }

    /** The meal of a meal reminder; null for the summary and the weekly report. */
    public Meal meal() {
        return meal;
    }

    public boolean isMeal() {
        return meal != null;
    }

    public String logKind() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public static Optional<ReminderKind> fromCode(String code) {
        if (code == null || code.length() != 1) {
            return Optional.empty();
        }
        return Arrays.stream(values()).filter(k -> k.code == code.charAt(0)).findFirst();
    }

    public static Optional<ReminderKind> forMeal(Meal meal) {
        return Arrays.stream(values()).filter(k -> k.meal == meal).findFirst();
    }

    public static ReminderKind[] meals() {
        return new ReminderKind[]{BREAKFAST, LUNCH, DINNER};
    }
}
