package com.nutritrack.bot.food.rawcooked;

import com.nutritrack.bot.food.model.Nutrients;
import com.nutritrack.bot.food.model.PrepState;

/**
 * Result of a raw ↔ cooked conversion.
 *
 * @param fromGrams       amount given, in {@code fromState}
 * @param toGrams         equivalent amount in {@code toState}
 * @param total           energy and macros of that amount (the same food mass in either state)
 * @param toPer100        values per 100 g in {@code toState}
 * @param yieldFactor     cooked weight / raw weight used
 * @param pairId          the {@code raw_cooked_pair} the factor came from
 * @param factorSource    provenance of the factor, e.g. {@code fdc_sr_legacy:water_balance}
 * @param rawFoodId       raw/dry food of the pair
 * @param cookedFoodId    cooked food of the pair
 */
public record ConversionResult(double fromGrams, PrepState fromState, double toGrams, PrepState toState,
                               Nutrients total, Nutrients toPer100, double yieldFactor, long pairId,
                               String factorSource, long rawFoodId, long cookedFoodId) {
}
