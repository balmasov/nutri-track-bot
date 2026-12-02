package com.nutritrack.bot.food.search;

import com.nutritrack.bot.food.model.FoodSource;
import com.nutritrack.bot.food.model.PrepState;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.nutritrack.bot.food.search.TestFoods.hit;
import static org.assertj.core.api.Assertions.assertThat;

class StateDiversifierTest {

    private final List<FoodHit> ranked = List.of(
            hit(1, "Chicken breast, roasted", FoodSource.FDC_FNDDS, PrepState.COOKED, 165.0),
            hit(2, "Chicken breast, baked", FoodSource.FDC_FNDDS, PrepState.COOKED, 160.0),
            hit(3, "Chicken breast, grilled", FoodSource.FDC_FNDDS, PrepState.COOKED, 151.0),
            hit(4, "Chicken breast, raw", FoodSource.FDC_SR_LEGACY, PrepState.RAW, 120.0),
            hit(5, "Chicken breast, nfs", FoodSource.FDC_FNDDS, PrepState.UNKNOWN, 150.0));

    @Test
    void bringsARawVariantOntoTheFirstPage() {
        List<FoodHit> result = StateDiversifier.diversify(ranked, 3, null);
        assertThat(result.subList(0, 3)).extracting(h -> h.food().id()).containsExactly(1L, 2L, 4L);
        assertThat(result).hasSize(5);
    }

    @Test
    void leavesTheOrderAloneWhenAStateWasRequestedOrThePageIsMixed() {
        assertThat(StateDiversifier.diversify(ranked, 3, PrepState.COOKED)).isEqualTo(ranked);
        assertThat(StateDiversifier.diversify(ranked, 4, null)).isEqualTo(ranked);
        assertThat(StateDiversifier.diversify(ranked, 10, null)).isEqualTo(ranked);
    }
}
