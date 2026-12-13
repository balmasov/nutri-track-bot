package com.nutritrack.bot.appapi;

/**
 * Licence and attribution of the two data sources, as sent with API answers, written into the pack
 * manifest and stored inside every pack ({@code pack_meta}).
 */
public final class DataLicences {

    /**
     * @param id          short licence id
     * @param url         the licence text
     * @param notice      the notice that must travel with the data
     * @param attribution how to name the source
     */
    public record Licence(String id, String url, String notice, String attribution) {
    }

    /** USDA FoodData Central: public domain. */
    public static final Licence FDC = new Licence(
            "CC0-1.0",
            "https://creativecommons.org/publicdomain/zero/1.0/",
            "USDA FoodData Central data are in the public domain and published under CC0 1.0 Universal "
                    + "(https://creativecommons.org/publicdomain/zero/1.0/). No permission is needed to use them.",
            "U.S. Department of Agriculture, Agricultural Research Service. FoodData Central. https://fdc.nal.usda.gov");

    /** Open Food Facts: Open Database License; kept apart from the FDC data (share-alike). */
    public static final Licence OFF = new Licence(
            "ODbL-1.0",
            "https://opendatacommons.org/licenses/odbl/1-0/",
            "This database is made available under the Open Database License (ODbL) 1.0: "
                    + "https://opendatacommons.org/licenses/odbl/1-0/. Any rights in individual contents of the "
                    + "database are licensed under the Database Contents License (DbCL) 1.0: "
                    + "https://opendatacommons.org/licenses/dbcl/1-0/.",
            "Data: Open Food Facts (https://world.openfoodfacts.org), © Open Food Facts contributors, ODbL 1.0");

    private DataLicences() {
    }
}
