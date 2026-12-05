package com.nutritrack.bot.food.fdc;

import java.time.LocalDate;
import java.util.Locale;

/** One row of FDC branded_food.csv with a normalized GTIN and serving unit. */
public record BrandedRecord(long fdcId,
                            String gtin,
                            String brand,
                            Double servingSize,
                            String servingUnit,
                            String householdText,
                            LocalDate modifiedDate,
                            LocalDate availableDate,
                            LocalDate discontinuedDate,
                            String packageWeight) {

    public boolean discontinued() {
        return discontinuedDate != null;
    }

    /** "g" or "ml" when the label serving is a weight/volume, i.e. per-serving values can be derived. */
    public boolean hasMeasurableServing() {
        return servingSize != null && servingSize > 0 && ("g".equals(servingUnit) || "ml".equals(servingUnit));
    }

    /** FDC branded values are per 100 g, or per 100 ml for products whose serving is in ml. */
    public String basisUnit() {
        return "ml".equals(servingUnit) ? "ml" : "g";
    }

    /** Package size in the basis unit, from {@code package_weight}; null when unknown. */
    public Double packageSize() {
        return PackageSize.parse(packageWeight, basisUnit());
    }

    /** FDC uses g, GRM, GM for grams and ml, MLT for millilitres; other units are kept lower-cased. */
    public static String normalizeUnit(String unit) {
        if (unit == null || unit.isBlank()) {
            return null;
        }
        return switch (unit.strip().toLowerCase(Locale.ROOT)) {
            case "g", "grm", "gm" -> "g";
            case "ml", "mlt" -> "ml";
            default -> unit.strip().toLowerCase(Locale.ROOT);
        };
    }
}
