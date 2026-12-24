package com.nutritrack.bot.appapi;

/**
 * Food ids of the server and of the app share one number space on the phone: the app stores server foods
 * under their server id and numbers the user's own products from {@link #APP_USER_ID_BASE} up
 * ({@code UserProductService.USER_ID_BASE} in the app). So a server food id must stay below it.
 */
public final class FoodIdRange {

    public static final long APP_USER_ID_BASE = 1_000_000_000_000L;

    /**
     * Where the ids of USDA FoodData Central foods start. The importer gives a food that is new to its database
     * the id {@code FDC_ID_BASE + <FDC id>}, so every database, whenever and in whatever order it was filled, has
     * the same id for the same food. The app's packs and the food API carry these ids: a pack built from one
     * database (the weekly GitHub workflow starts from an empty one) fits the foods a phone took from another (our
     * server) only because of this. FDC ids are unique across its data types and stay far below the base, and so
     * do the ids of the database's own sequence, which numbered every food before this rule and still numbers the
     * bot users' own products.
     */
    public static final long FDC_ID_BASE = 10_000_000_000L;

    private FoodIdRange() {
    }

    /** The id of the food with this FDC id in a database that imported it under the rule of {@link #FDC_ID_BASE}. */
    public static long fdcFoodId(long fdcId) {
        if (fdcId <= 0 || fdcId >= APP_USER_ID_BASE - FDC_ID_BASE) {
            throw new IllegalArgumentException("Not an FDC id: " + fdcId);
        }
        return FDC_ID_BASE + fdcId;
    }

    /** @throws IllegalStateException when {@code highestId} has reached the app's range for user products */
    public static void requireBelowUserIds(long highestId) {
        if (highestId >= APP_USER_ID_BASE) {
            throw new IllegalStateException("Food id " + highestId + " has reached " + APP_USER_ID_BASE
                    + ", the first id the mobile app gives to a user's own product. Server food ids must stay "
                    + "below it (see docs/api/README.md).");
        }
    }

    /** True once half of the range is used: time to plan, long before anything breaks. */
    public static boolean pastHalf(long highestId) {
        return highestId >= APP_USER_ID_BASE / 2;
    }
}
