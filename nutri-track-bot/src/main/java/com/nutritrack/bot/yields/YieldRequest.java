package com.nutritrack.bot.yields;

import com.nutritrack.bot.food.model.PrepState;

/** Result of {@link YieldTextParser}. */
public sealed interface YieldRequest {

    /**
     * "70 g dry rice → cooked": convert {@code amount} of the food from {@code from} to {@code to}.
     *
     * @param query   the food words as typed (state words kept for the search)
     * @param ounces  the amount is in ounces; null when no unit was typed (the user's display unit)
     * @param from    COOKED, or RAW for the uncooked side (raw or dry)
     * @param to      the other side
     */
    record Convert(String query, double amount, Boolean ounces, PrepState from, PrepState to) implements YieldRequest {
    }

    /** "my rice ×2.8": the user's own factor (cooked weight / raw weight) for a food. */
    record SetFactor(String query, double factor) implements YieldRequest {
    }
}
