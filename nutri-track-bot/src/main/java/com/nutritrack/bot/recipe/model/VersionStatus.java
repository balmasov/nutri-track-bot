package com.nutritrack.bot.recipe.model;

import java.util.Locale;

/** draft: ingredients being entered; cooking: waiting for the cooked weight; ready: immutable. */
public enum VersionStatus {
    DRAFT,
    COOKING,
    READY;

    public String dbValue() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static VersionStatus fromDb(String value) {
        return valueOf(value.toUpperCase(Locale.ROOT));
    }
}
