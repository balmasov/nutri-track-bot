package com.nutritrack.bot.appapi;

/**
 * Food ids of the server and of the app share one number space on the phone: the app stores server foods
 * under their server id and numbers the user's own products from {@link #APP_USER_ID_BASE} up
 * ({@code UserProductService.USER_ID_BASE} in the app). So a server food id must stay below it.
 *
 * <p>Below it, the space is cut into blocks of {@link #BLOCK_SIZE} ids, one per source of reference foods
 * ({@link Block}). Blocks 0 to 9 are not a source's: they hold the ids of the database's own sequence, which
 * numbered every food before the blocks and still numbers the bot users' own products.
 */
public final class FoodIdRange {

    public static final long APP_USER_ID_BASE = 1_000_000_000_000L;

    /** The ids of one {@link Block}. A source's own key of a food must be below it. */
    public static final long BLOCK_SIZE = 1_000_000_000L;

    /** The first block a source can have; the ones below belong to the database's sequence. */
    public static final int FIRST_SOURCE_BLOCK = 10;

    /**
     * A source of reference foods and its block of ids. A food's id is the block's base + the source's own key of
     * the food, so every database, whenever and in whatever order it was filled, has the same id for the same
     * food. The app's packs and the food API carry these ids: a pack built from one database (the weekly GitHub
     * workflow starts from an empty one) fits the foods a phone took from another (our server) only because of this.
     *
     * <p><b>A new source</b> is one line here with the next free number, and its importer calls {@link #id}; the
     * tests of this class check the rest (no block twice, every block below the app's ids). <b>Never change the
     * number of a block that was released</b>: phones and published packs hold its ids.
     *
     * <p>Numbers that are spoken for (S5-04): 11 CoFID, 12 AUSNUT, 13 TFDA, 14 MEXT, 15 computed recipes.
     */
    public enum Block {

        /** USDA FoodData Central, all its data types; the key is the FDC id, which is unique across them. */
        FDC(10);

        private final int number;

        Block(int number) {
            this.number = number;
        }

        /** Which block of {@link #BLOCK_SIZE} ids this is: its ids are {@code number} thousand million and up. */
        public int number() {
            return number;
        }

        /** The id before this block's first one: a food's id is the base + its key. */
        public long base() {
            return number * BLOCK_SIZE;
        }

        /**
         * The id of the food with this key of the source.
         *
         * @throws IllegalArgumentException when the key is not positive or does not fit the block: its id would
         *                                  be a food of the next source
         */
        public long id(long key) {
            if (key <= 0 || key >= BLOCK_SIZE) {
                throw new IllegalArgumentException("Not a key of " + name() + " that fits its block of "
                        + BLOCK_SIZE + " food ids: " + key);
            }
            return base() + key;
        }

        /** True when the id is one this block gives out. */
        public boolean holds(long id) {
            return id > base() && id < base() + BLOCK_SIZE;
        }
    }

    /**
     * Where the ids of USDA FoodData Central foods start: {@code Block.FDC.base()}, as a constant for SQL. The
     * importer gives a food that is new to its database the id {@code FDC_ID_BASE + <FDC id>}.
     */
    public static final long FDC_ID_BASE = FIRST_SOURCE_BLOCK * BLOCK_SIZE;

    private FoodIdRange() {
    }

    /** The id of the food with this FDC id in a database that imported it under the rule of {@link Block#FDC}. */
    public static long fdcFoodId(long fdcId) {
        return Block.FDC.id(fdcId);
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
