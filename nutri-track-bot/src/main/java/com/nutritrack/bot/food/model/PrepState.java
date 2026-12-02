package com.nutritrack.bot.food.model;

import java.util.Arrays;
import java.util.Locale;

/** Preparation state of a food as described by its source ({@code food.state}). */
public enum PrepState {
    RAW,
    DRY,
    COOKED,
    AS_SOLD,
    PREPARED,
    UNKNOWN;

    public String dbValue() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Raw or dry: the uncooked side of a raw/cooked pair. */
    public boolean uncooked() {
        return this == RAW || this == DRY;
    }

    public static PrepState fromDb(String value) {
        return Arrays.stream(values())
                .filter(state -> state.dbValue().equals(value))
                .findFirst()
                .orElse(UNKNOWN);
    }
}
