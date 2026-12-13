package com.nutritrack.bot.food.fdc;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the file name of an FDC CSV download says, e.g.
 * {@code FoodData_Central_branded_food_csv_2026-10-29.zip}: the dataset and the release date.
 *
 * @param date release date as written in the name: {@code yyyy-MM-dd} or {@code yyyy-MM} (SR Legacy is
 *             {@code 2018-04}); such dates order correctly as text
 */
public record FdcReleaseName(FdcDataset dataset, String date) {

    /** The part of a link or file name that identifies a per-dataset CSV download (not the "all data types" zip). */
    public static final Pattern PATTERN = Pattern.compile(
            "FoodData_Central_(foundation_food|sr_legacy_food|survey_food|branded_food)_csv_(?:%20|\\s)*"
                    + "(\\d{4}-\\d{2}(?:-\\d{2})?)\\.zip", Pattern.CASE_INSENSITIVE);

    public static Optional<FdcReleaseName> parse(String fileName) {
        Matcher matcher = fileName == null ? null : PATTERN.matcher(fileName);
        if (matcher == null || !matcher.find()) {
            return Optional.empty();
        }
        return Optional.of(new FdcReleaseName(dataset(matcher.group(1)), matcher.group(2)));
    }

    /** True when this release is older than {@code other} (same dataset assumed). */
    public boolean isOlderThan(FdcReleaseName other) {
        return date.compareTo(other.date) < 0;
    }

    private static FdcDataset dataset(String type) {
        return switch (type.toLowerCase()) {
            case "foundation_food" -> FdcDataset.FOUNDATION;
            case "sr_legacy_food" -> FdcDataset.SR_LEGACY;
            case "survey_food" -> FdcDataset.FNDDS;
            default -> FdcDataset.BRANDED;
        };
    }
}
