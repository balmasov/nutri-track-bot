package com.nutritrack.bot.food.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PlausibilityTest {

    @Test
    void pureFatIsTheEnergyLimit() {
        assertThat(Plausibility.plausible(new Nutrients(884.0, 0.0, 100.0, 0.0, null, null, null))).isTrue();
        assertThat(Plausibility.plausible(new Nutrients(1180.0, 0.0, 10.0, 5.0, null, null, null))).isFalse();
        assertThat(Plausibility.plausible(new Nutrients(-1.0, null, null, null, null, null, null))).isFalse();
    }

    @Test
    void macrosCannotExceed100GramsPer100Grams() {
        assertThat(Plausibility.plausible(new Nutrients(400.0, 10.0, 0.5, 92.0, null, null, null))).isTrue();
        assertThat(Plausibility.plausible(new Nutrients(400.0, 30.0, 40.0, 60.0, null, null, null))).isFalse();
        assertThat(Plausibility.plausible(Nutrients.EMPTY)).isTrue();
    }
}
