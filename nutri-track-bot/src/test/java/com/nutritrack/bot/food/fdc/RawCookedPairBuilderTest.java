package com.nutritrack.bot.food.fdc;

import com.nutritrack.bot.food.model.PrepState;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RawCookedPairBuilderTest {

    private static RawCookedPairBuilder.Candidate food(long id, String name, PrepState state, String method, Double water) {
        return new RawCookedPairBuilder.Candidate(id, "fdc_sr_legacy", name, state, method, water);
    }

    @Test
    void pairsRawAndCookedVariantsOfTheSameBaseFoodWithAWaterBalanceYield() {
        List<RawCookedPairBuilder.Pair> pairs = RawCookedPairBuilder.pairs(List.of(
                food(1, "Rice, white, long-grain, regular, raw, enriched", PrepState.RAW, null, 11.62),
                food(2, "Rice, white, long-grain, regular, enriched, cooked", PrepState.COOKED, "cooked", 68.44),
                food(3, "Rice, brown, long-grain, raw", PrepState.RAW, null, 10.37)));

        assertThat(pairs).singleElement().satisfies(pair -> {
            assertThat(pair.rawId()).isEqualTo(1);
            assertThat(pair.cookedId()).isEqualTo(2);
            assertThat(pair.yield()).isEqualTo(2.8);
            assertThat(pair.source()).isEqualTo("fdc_sr_legacy:water_balance");
        });
    }

    @Test
    void noYieldForFriedOrBatteredFoodsOrMissingWater() {
        List<RawCookedPairBuilder.Pair> pairs = RawCookedPairBuilder.pairs(List.of(
                food(1, "Chicken, broilers or fryers, breast, meat only, raw", PrepState.RAW, null, 74.8),
                food(2, "Chicken, broilers or fryers, breast, meat only, cooked, fried", PrepState.COOKED, "fried", 60.2),
                food(3, "Chicken, broilers or fryers, breast, meat only, cooked, roasted", PrepState.COOKED, "roasted", null)));

        assertThat(pairs).hasSize(2).allSatisfy(pair -> {
            assertThat(pair.yield()).isNull();
            assertThat(pair.source()).isEqualTo("fdc_sr_legacy");
        });
    }

    @Test
    void doesNotPairAcrossSources() {
        List<RawCookedPairBuilder.Pair> pairs = RawCookedPairBuilder.pairs(List.of(
                new RawCookedPairBuilder.Candidate(1, "fdc_sr_legacy", "Millet, raw", PrepState.RAW, null, 8.7),
                new RawCookedPairBuilder.Candidate(2, "fdc_fndds", "Millet, cooked", PrepState.COOKED, "cooked", 71.4)));
        assertThat(pairs).isEmpty();
    }
}
