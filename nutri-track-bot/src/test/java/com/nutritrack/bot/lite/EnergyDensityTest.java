package com.nutritrack.bot.lite;

import com.nutritrack.bot.diary.DiaryService;
import com.nutritrack.bot.diary.model.RepeatCandidate;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EnergyDensityTest {

    @Test
    void thresholdIsInclusiveAndMissingIsNotEnergyDense() {
        LiteProperties lite = new LiteProperties(250, 7, 7, 3);
        assertThat(lite.energyDense(250.0)).isTrue();
        assertThat(lite.energyDense(884.0)).isTrue();
        assertThat(lite.energyDense(249.9)).isFalse();
        assertThat(lite.energyDense(15.0)).isFalse();
        assertThat(lite.energyDense(null)).isFalse();
        assertThat(EnergyDensity.energyDense(130.0, 120)).isTrue();
    }

    @Test
    void liteListsKeepOnlyEnergyDenseItemsUpToTheLimit() {
        List<RepeatCandidate> candidates = List.of(
                new RepeatCandidate(1, 10L, null, "Cucumber", 100, 1, null, false),
                new RepeatCandidate(2, 11L, null, "Olive oil", 15, 1, null, true),
                new RepeatCandidate(3, null, 5L, "Plov", 300, 1, null, true),
                new RepeatCandidate(4, 12L, null, "Walnuts", 30, 1, null, true));
        assertThat(DiaryService.energyDense(candidates, 2)).extracting(RepeatCandidate::description)
                .containsExactly("Olive oil", "Plov");
    }
}
