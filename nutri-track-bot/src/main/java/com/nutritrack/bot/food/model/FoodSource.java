package com.nutritrack.bot.food.model;

import java.util.Arrays;

/**
 * Where a nutrition value comes from, with its confidence tier (higher is better):
 * {@code foundation > sr_legacy = fndds > branded > off > user}.
 */
public enum FoodSource {

    FDC_FOUNDATION("fdc_foundation", 5, true),
    FDC_SR_LEGACY("fdc_sr_legacy", 4, true),
    FDC_FNDDS("fdc_fndds", 4, true),
    FDC_BRANDED("fdc_branded", 3, false),
    OFF("off", 2, false),
    USER("user", 1, false),
    LABEL_OCR("label_ocr", 1, false),
    AI_ESTIMATE("ai_estimate", 0, false);

    private final String dbValue;
    private final int confidence;
    private final boolean generic;

    FoodSource(String dbValue, int confidence, boolean generic) {
        this.dbValue = dbValue;
        this.confidence = confidence;
        this.generic = generic;
    }

    public String dbValue() {
        return dbValue;
    }

    public int confidence() {
        return confidence;
    }

    /** Generic (unbranded) reference food. */
    public boolean generic() {
        return generic;
    }

    public static FoodSource fromDb(String value) {
        return Arrays.stream(values())
                .filter(source -> source.dbValue.equals(value))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown food source " + value));
    }
}
