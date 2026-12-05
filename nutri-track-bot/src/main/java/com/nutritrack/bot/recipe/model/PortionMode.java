package com.nutritrack.bot.recipe.model;

import java.util.Arrays;
import java.util.Optional;

/** What a typed portion amount means: cooked grams, raw-equivalent grams (logged) or raw grams of a weight-only dish (answer only). */
public enum PortionMode {
    COOKED("c"),
    RAW("r"),
    RAW_ANSWER("a");

    private final String code;

    PortionMode(String code) {
        this.code = code;
    }

    public String code() {
        return code;
    }

    public static Optional<PortionMode> fromCode(String code) {
        return Arrays.stream(values()).filter(m -> m.code.equals(code)).findFirst();
    }
}
