package com.nutritrack.bot.food.fdc;

import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * FDC nutrients the importer keeps, by {@code nutrient.id} (verified against nutrient.csv of the
 * 2018-04 SR Legacy, 2024-10-31 FNDDS, 2026-10-29 Foundation and Branded releases; see
 * docs/data/fdc-mapping.md). {@link #key()} names the nutrient in {@code food_nutrient_source}.
 */
public enum FdcNutrient {

    ENERGY_KCAL(1008, "208", "energy"),
    ENERGY_ATWATER_GENERAL(2047, "957", "energy"),
    ENERGY_ATWATER_SPECIFIC(2048, "958", "energy"),
    PROTEIN(1003, "203", "protein"),
    FAT(1004, "204", "fat"),
    CARBS_BY_DIFFERENCE(1005, "205", "carbs"),
    FIBER(1079, "291", "fiber"),
    SUGARS(2000, "269", "sugars"),
    SODIUM(1093, "307", "sodium"),
    WATER(1051, "255", "water");

    private static final Map<Integer, FdcNutrient> BY_ID = Arrays.stream(values())
            .collect(Collectors.toMap(FdcNutrient::id, Function.identity()));

    private final int id;
    private final String nutrientNbr;
    private final String key;

    FdcNutrient(int id, String nutrientNbr, String key) {
        this.id = id;
        this.nutrientNbr = nutrientNbr;
        this.key = key;
    }

    public int id() {
        return id;
    }

    /** Legacy SR nutrient number; FNDDS food_nutrient.csv uses it in its nutrient_id column. */
    public String nutrientNbr() {
        return nutrientNbr;
    }

    public String key() {
        return key;
    }

    public static Optional<FdcNutrient> byId(int id) {
        return Optional.ofNullable(BY_ID.get(id));
    }
}
