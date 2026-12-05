package com.nutritrack.shared.support

import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState

/**
 * A small reference database in the shape of the FDC import: generic foods with Russian aliases, raw/cooked pairs,
 * a branded product with a label serving and barcode. Values are test fixtures (taken from FDC SR Legacy where they
 * stand for a real food), not app data.
 */
object Fixtures {
    const val RICE_RAW = 1L
    const val RICE_COOKED = 2L
    const val BUCKWHEAT_DRY = 3L
    const val BUCKWHEAT_COOKED = 4L
    const val CHICKEN_RAW = 5L
    const val CHICKEN_ROASTED = 6L
    const val BANANA_SR = 7L
    const val BANANA_FOUNDATION = 8L
    const val APRICOTS_DRIED = 9L
    const val APRICOTS_RAW = 10L
    const val WATER = 11L
    const val OIL = 12L
    const val SALMON_RAW = 13L
    const val GRANOLA = 100L
    const val COLA = 101L

    const val GRANOLA_GTIN = "0041143051603"

    fun seed(core: NutriCore) = core.referenceData.transaction {
        fun generic(id: Long, name: String, state: PrepState, n: Nutrients, source: FoodSource = FoodSource.FDC_SR_LEGACY) =
            food(TestFoods.food(id, name, source, state, n))
        generic(RICE_RAW, "Rice, white, long-grain, regular, raw, enriched", PrepState.RAW, Nutrients(365.0, 7.13, 0.66, 79.95))
        generic(RICE_COOKED, "Rice, white, long-grain, regular, enriched, cooked", PrepState.COOKED, Nutrients(130.0, 2.69, 0.28, 28.17))
        generic(BUCKWHEAT_DRY, "Buckwheat groats, roasted, dry", PrepState.DRY, Nutrients(346.0, 11.73, 2.71, 74.95))
        generic(BUCKWHEAT_COOKED, "Buckwheat groats, roasted, cooked", PrepState.COOKED, Nutrients(92.0, 3.38, 0.62, 19.94))
        generic(CHICKEN_RAW, "Chicken, broilers or fryers, breast, meat only, raw", PrepState.RAW, Nutrients(120.0, 22.5, 2.62, 0.0))
        generic(CHICKEN_ROASTED, "Chicken, broilers or fryers, breast, meat only, cooked, roasted", PrepState.COOKED, Nutrients(165.0, 31.02, 3.57, 0.0))
        generic(BANANA_SR, "Bananas, raw", PrepState.RAW, Nutrients(89.0, 1.09, 0.33, 22.84))
        generic(BANANA_FOUNDATION, "Banana, raw", PrepState.RAW, Nutrients(90.0, 0.74, 0.29, 23.0), FoodSource.FDC_FOUNDATION)
        generic(APRICOTS_DRIED, "Apricots, dried, sulfured, uncooked", PrepState.UNKNOWN, Nutrients(241.0, 3.39, 0.51, 62.64))
        generic(APRICOTS_RAW, "Apricots, raw", PrepState.RAW, Nutrients(48.0, 1.4, 0.39, 11.12))
        generic(WATER, "Beverages, water, tap, drinking", PrepState.UNKNOWN, Nutrients(0.0, 0.0, 0.0, 0.0))
        generic(OIL, "Oil, olive, salad or cooking", PrepState.UNKNOWN, Nutrients(884.0, 0.0, 100.0, 0.0))
        generic(SALMON_RAW, "Fish, salmon, Atlantic, wild, raw", PrepState.RAW, Nutrients(142.0, 19.84, 6.34, 0.0))

        rawCookedPair(RICE_RAW, RICE_COOKED, "cooked", 2.8, "fdc_sr_legacy:water_balance")
        rawCookedPair(BUCKWHEAT_DRY, BUCKWHEAT_COOKED, "cooked", 2.6, "fdc_sr_legacy:water_balance")
        rawCookedPair(CHICKEN_RAW, CHICKEN_ROASTED, "roasted", 0.727, "fdc_sr_legacy:water_balance")

        alias(BUCKWHEAT_DRY, "ru", "гречка")
        alias(BUCKWHEAT_COOKED, "ru", "гречка")
        alias(RICE_RAW, "ru", "рис")
        alias(RICE_COOKED, "ru", "рис")
        alias(CHICKEN_RAW, "ru", "куриная грудка")
        alias(CHICKEN_ROASTED, "ru", "куриная грудка")
        alias(BANANA_FOUNDATION, "ru", "банан")
        alias(SALMON_RAW, "ru", "лосось")
        alias(SALMON_RAW, "en", "salmon")

        food(TestFoods.food(GRANOLA, "Crunchy Granola, Oats & Honey", FoodSource.FDC_BRANDED, PrepState.AS_SOLD,
            Nutrients(471.0, 7.84, 17.65, 72.55), brand = "Nature Valley"))
        brandedServing(GRANOLA, 51.0, "g", "2 BARS", Nutrients(230.0, 4.0, 8.0, 37.0), packageSize = 253.0)
        barcode(GRANOLA_GTIN, GRANOLA)
        brandWord("nature valley")
        food(TestFoods.food(COLA, "Cola", FoodSource.FDC_BRANDED, PrepState.AS_SOLD, Nutrients(42.0, 0.0, 0.0, 10.6),
            brand = "Coca-Cola", basisUnit = "ml"))
        brandWord("coca cola")
    }
}
