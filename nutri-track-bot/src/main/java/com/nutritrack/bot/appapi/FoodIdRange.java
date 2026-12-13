package com.nutritrack.bot.appapi;

/**
 * Food ids of the server and of the app share one number space on the phone: the app stores server foods
 * under their server id and numbers the user's own products from {@link #APP_USER_ID_BASE} up
 * ({@code UserProductService.USER_ID_BASE} in the app). So a server food id must stay below it.
 */
public final class FoodIdRange {

    public static final long APP_USER_ID_BASE = 1_000_000_000_000L;

    private FoodIdRange() {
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
