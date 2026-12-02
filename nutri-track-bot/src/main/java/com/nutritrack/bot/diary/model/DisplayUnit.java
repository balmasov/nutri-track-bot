package com.nutritrack.bot.diary.model;

import java.util.Arrays;

/** The unit amounts are shown in. Storage is always grams. */
public enum DisplayUnit {
    G("g"),
    OZ("oz");

    private final String dbValue;

    DisplayUnit(String dbValue) {
        this.dbValue = dbValue;
    }

    public String dbValue() {
        return dbValue;
    }

    public static DisplayUnit fromDb(String value) {
        return Arrays.stream(values()).filter(u -> u.dbValue.equals(value)).findFirst().orElse(G);
    }
}
