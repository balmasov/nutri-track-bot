package com.nutritrack.bot.food.rawcooked;

import java.time.Instant;

/**
 * The factor (cooked weight / raw weight) a conversion uses and where it came from, so the answer can say it
 * ("your buckwheat, measured Nov 12: ×2.7").
 *
 * @param at              latest measurement (measured), when it was set (manual), null (reference)
 * @param measurements    how many measurements the median is of (measured), else 0
 * @param referenceSource {@code raw_cooked_pair.source} (reference), else null
 */
public record YieldFactor(double factor, Source source, Instant at, int measurements, String referenceSource) {

    /** In priority order. */
    public enum Source {
        /** The user's own measured yield of a single-ingredient recipe ({@code user_yield}, source measured). */
        MEASURED,
        /** A factor the user typed ("my rice ×2.8"; {@code user_yield}, source manual). */
        MANUAL,
        /** Reference yield of {@code raw_cooked_pair} (USDA data). */
        REFERENCE
    }

    public YieldFactor {
        if (!(factor > 0)) {
            throw new IllegalArgumentException("Yield factor must be positive: " + factor);
        }
    }
}
