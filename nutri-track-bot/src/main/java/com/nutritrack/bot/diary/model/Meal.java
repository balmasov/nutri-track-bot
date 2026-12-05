package com.nutritrack.bot.diary.model;

import java.time.LocalTime;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/** Meal of a diary entry, in display order. {@link #code()} is the one-letter form used in callback data. */
public enum Meal {
    BREAKFAST('b'),
    LUNCH('l'),
    DINNER('d'),
    SNACK('s');

    private static final LocalTime BREAKFAST_UNTIL = LocalTime.of(10, 30);
    private static final LocalTime LUNCH_UNTIL = LocalTime.of(15, 0);
    private static final LocalTime DINNER_UNTIL = LocalTime.of(21, 0);

    private final char code;

    Meal(char code) {
        this.code = code;
    }

    public char code() {
        return code;
    }

    public String dbValue() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Meal fromDb(String value) {
        return Meal.valueOf(value.toUpperCase(Locale.ROOT));
    }

    public static Optional<Meal> fromCode(String code) {
        if (code == null || code.length() != 1) {
            return Optional.empty();
        }
        return Arrays.stream(values()).filter(m -> m.code == code.charAt(0)).findFirst();
    }

    /** Default meal for the user's local time: before 10:30 breakfast, before 15:00 lunch, before 21:00 dinner, else snack. */
    public static Meal forLocalTime(LocalTime time) {
        if (time.isBefore(BREAKFAST_UNTIL)) {
            return BREAKFAST;
        }
        if (time.isBefore(LUNCH_UNTIL)) {
            return LUNCH;
        }
        if (time.isBefore(DINNER_UNTIL)) {
            return DINNER;
        }
        return SNACK;
    }
}
