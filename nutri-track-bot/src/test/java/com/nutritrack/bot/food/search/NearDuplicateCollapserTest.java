package com.nutritrack.bot.food.search;

import com.nutritrack.bot.food.model.FoodSource;
import com.nutritrack.bot.food.model.PrepState;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.nutritrack.bot.food.search.TestFoods.hit;
import static org.assertj.core.api.Assertions.assertThat;

class NearDuplicateCollapserTest {

    @Test
    void collapsesSameNameWithin3PercentKeepingHigherConfidenceAtTheBetterPosition() {
        List<FoodHit> collapsed = NearDuplicateCollapser.collapse(List.of(
                hit(1, "Bananas, raw", FoodSource.FDC_SR_LEGACY, PrepState.RAW, 89.0),
                hit(2, "Apples, raw", FoodSource.FDC_SR_LEGACY, PrepState.RAW, 52.0),
                hit(3, "Banana, raw", FoodSource.FDC_FOUNDATION, PrepState.RAW, 90.0)));

        assertThat(collapsed).extracting(h -> h.food().id()).containsExactly(3L, 2L);
    }

    @Test
    void keepsTheFirstOfEqualConfidence() {
        List<FoodHit> collapsed = NearDuplicateCollapser.collapse(List.of(
                hit(10, "Sour cream, light", FoodSource.FDC_FNDDS, PrepState.UNKNOWN, 136.0),
                hit(11, "Sour cream, light", FoodSource.FDC_SR_LEGACY, PrepState.UNKNOWN, 138.0)));
        assertThat(collapsed).extracting(h -> h.food().id()).containsExactly(10L);
    }

    @Test
    void keepsBothWhenEnergyDiffersMoreThan3Percent() {
        List<FoodHit> collapsed = NearDuplicateCollapser.collapse(List.of(
                hit(1, "Sour cream, light", FoodSource.FDC_FNDDS, PrepState.UNKNOWN, 136.0),
                hit(2, "Sour cream, light", FoodSource.FDC_SR_LEGACY, PrepState.UNKNOWN, 150.0)));
        assertThat(collapsed).hasSize(2);
    }

    @Test
    void differentNamesAreNotDuplicates() {
        List<FoodHit> collapsed = NearDuplicateCollapser.collapse(List.of(
                hit(1, "Rice, white, cooked", FoodSource.FDC_FNDDS, PrepState.COOKED, 130.0),
                hit(2, "Rice, brown, cooked", FoodSource.FDC_FNDDS, PrepState.COOKED, 130.0)));
        assertThat(collapsed).hasSize(2);
    }

    @Test
    void normalizedNameIgnoresOrderPunctuationAndPlurals() {
        assertThat(NearDuplicateCollapser.normalizedName("Tomatoes, red, ripe, raw"))
                .isEqualTo(NearDuplicateCollapser.normalizedName("Tomato, raw, red ripe"));
        assertThat(NearDuplicateCollapser.normalizedName("Cherries, sweet"))
                .isEqualTo(NearDuplicateCollapser.normalizedName("Cherry, sweet"));
        assertThat(NearDuplicateCollapser.kcalClose(100.0, 103.0)).isTrue();
        assertThat(NearDuplicateCollapser.kcalClose(100.0, 104.0)).isFalse();
        assertThat(NearDuplicateCollapser.kcalClose(null, 104.0)).isFalse();
    }
}
