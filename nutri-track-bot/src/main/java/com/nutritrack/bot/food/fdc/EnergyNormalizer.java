package com.nutritrack.bot.food.fdc;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Picks the single energy value of a food: {@code 1008} (Energy, kcal) if present, otherwise
 * {@code 2048} (Atwater specific factors), otherwise {@code 2047} (Atwater general factors).
 * Foundation foods typically only have the Atwater values.
 */
public final class EnergyNormalizer {

    public static final List<FdcNutrient> PREFERENCE = List.of(
            FdcNutrient.ENERGY_KCAL, FdcNutrient.ENERGY_ATWATER_SPECIFIC, FdcNutrient.ENERGY_ATWATER_GENERAL);

    private EnergyNormalizer() {
    }

    public record Energy(double kcal, int nutrientId) {
    }

    /** @param amountsByNutrientId per-100 g amounts keyed by FDC nutrient id (absent = not reported) */
    public static Optional<Energy> pick(Map<Integer, Double> amountsByNutrientId) {
        for (FdcNutrient candidate : PREFERENCE) {
            Double value = amountsByNutrientId.get(candidate.id());
            if (value != null) {
                return Optional.of(new Energy(value, candidate.id()));
            }
        }
        return Optional.empty();
    }

    /** SQL {@code COALESCE(<prefix>1008, <prefix>2048, <prefix>2047)} in preference order. */
    static String sqlValue(String columnPrefix) {
        return PREFERENCE.stream().map(n -> columnPrefix + n.id()).collect(Collectors.joining(", ", "COALESCE(", ")"));
    }

    /** SQL expression returning the id of the nutrient {@link #sqlValue} picked, NULL if none. */
    static String sqlNutrientId(String columnPrefix) {
        return PREFERENCE.stream()
                .map(n -> "WHEN " + columnPrefix + n.id() + " IS NOT NULL THEN " + n.id())
                .collect(Collectors.joining(" ", "CASE ", " END"));
    }
}
