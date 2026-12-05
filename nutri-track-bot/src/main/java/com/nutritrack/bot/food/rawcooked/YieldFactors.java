package com.nutritrack.bot.food.rawcooked;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Factor priority of raw ↔ cooked conversions (pure): (1) the user's measured yields of the food, the median of
 * the last {@value #MEASURED_COUNT}; (2) the user's latest manual factor; (3) the reference yield; otherwise none
 * (the bot asks the user to weigh the food once).
 */
public final class YieldFactors {

    public static final int MEASURED_COUNT = 3;

    private YieldFactors() {
    }

    /** One stored factor of the user. */
    public record Stored(double factor, Instant at) {
    }

    /** A reference yield. */
    public record Reference(double factor, String source) {
    }

    /**
     * @param measured  the user's measured factors of the food (any order; the latest {@value #MEASURED_COUNT} count)
     * @param manual    the user's latest manual factor, or null
     * @param reference the reference yield, or null
     */
    public static Optional<YieldFactor> choose(List<Stored> measured, Stored manual, Reference reference) {
        if (measured != null && !measured.isEmpty()) {
            List<Stored> latest = measured.stream()
                    .sorted(Comparator.comparing(Stored::at).reversed())
                    .limit(MEASURED_COUNT)
                    .toList();
            double median = median(latest.stream().map(Stored::factor).toList());
            return Optional.of(new YieldFactor(median, YieldFactor.Source.MEASURED, latest.get(0).at(), latest.size(),
                    null));
        }
        if (manual != null) {
            return Optional.of(new YieldFactor(manual.factor(), YieldFactor.Source.MANUAL, manual.at(), 0, null));
        }
        if (reference != null) {
            return Optional.of(new YieldFactor(reference.factor(), YieldFactor.Source.REFERENCE, null, 0,
                    reference.source()));
        }
        return Optional.empty();
    }

    /** Median; the mean of the middle two for an even count. */
    static double median(List<Double> values) {
        if (values.isEmpty()) {
            throw new IllegalArgumentException("No values");
        }
        List<Double> sorted = values.stream().sorted().toList();
        int n = sorted.size();
        return n % 2 == 1 ? sorted.get(n / 2) : (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2;
    }

    /** A factor a user may type: within the plausible range of a cooking yield. */
    public static boolean plausible(double factor) {
        return factor >= YieldMath.MIN_YIELD && factor <= YieldMath.MAX_YIELD;
    }
}
