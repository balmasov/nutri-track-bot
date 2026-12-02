package com.nutritrack.bot.diary.input;

/** Unit of an amount typed by the user. */
public enum AmountUnit {
    GRAM,
    OUNCE,
    ML,
    FLUID_OUNCE,
    /** A number of pieces/portions ("2 eggs", "banana 1"): multiplied by the food's default portion. */
    COUNT,
    /** No amount given: the user picks a portion. */
    NONE;

    public boolean liquid() {
        return this == ML || this == FLUID_OUNCE;
    }
}
