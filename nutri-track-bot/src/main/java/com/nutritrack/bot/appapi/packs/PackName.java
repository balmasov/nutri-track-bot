package com.nutritrack.bot.appapi.packs;

import com.nutritrack.bot.appapi.DataLicences;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * The offline packs the mobile app can download. Open Food Facts data is under the ODbL (share-alike),
 * so it is a file of its own and is never mixed into the FDC packs.
 */
public enum PackName {

    /** FDC Foundation + SR Legacy + FNDDS: foods, portions, RU/EN aliases, raw ↔ cooked pairs, brand words. */
    GENERIC("generic", DataLicences.FDC, List.of("fdc_foundation", "fdc_sr_legacy", "fdc_fndds")),
    /** FDC Branded: products, barcodes, label servings. */
    BRANDED("branded", DataLicences.FDC, List.of("fdc_branded")),
    /** Open Food Facts products the server holds (the US part of the dump and products looked up on demand). */
    OFF_US("off_us", DataLicences.OFF, List.of("off"));

    private final String id;
    private final DataLicences.Licence licence;
    private final List<String> datasets;

    PackName(String id, DataLicences.Licence licence, List<String> datasets) {
        this.id = id;
        this.licence = licence;
        this.datasets = datasets;
    }

    /** Name in the manifest, in the URL and in {@code pack_meta}. */
    public String id() {
        return id;
    }

    public DataLicences.Licence licence() {
        return licence;
    }

    /** The source datasets ({@code food.source} values, or {@code off}) whose data the pack holds. */
    public List<String> datasets() {
        return datasets;
    }

    public static Optional<PackName> of(String id) {
        return Arrays.stream(values()).filter(name -> name.id.equals(id)).findFirst();
    }
}
