package com.nutritrack.bot.food.fdc;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class EnergyNormalizerTest {

    @Test
    void prefersEnergyKcal() {
        assertThat(EnergyNormalizer.pick(Map.of(1008, 229.0, 2047, 243.0, 2048, 229.5)))
                .contains(new EnergyNormalizer.Energy(229.0, 1008));
    }

    @Test
    void fallsBackToAtwaterSpecificThenGeneral() {
        assertThat(EnergyNormalizer.pick(Map.of(2047, 106.0, 2048, 112.2)))
                .contains(new EnergyNormalizer.Energy(112.2, 2048));
        assertThat(EnergyNormalizer.pick(Map.of(2047, 106.0, 1003, 22.5)))
                .contains(new EnergyNormalizer.Energy(106.0, 2047));
    }

    @Test
    void emptyWhenNoEnergyIsReported() {
        assertThat(EnergyNormalizer.pick(Map.of(1003, 22.5, 1004, 1.9))).isEmpty();
    }

    @Test
    void zeroIsAValueNotMissing() {
        assertThat(EnergyNormalizer.pick(Map.of(1008, 0.0, 2047, 5.0)))
                .contains(new EnergyNormalizer.Energy(0.0, 1008));
    }

    @Test
    void sqlUsesTheSamePreference() {
        assertThat(EnergyNormalizer.sqlValue("n")).isEqualTo("COALESCE(n1008, n2048, n2047)");
        assertThat(EnergyNormalizer.sqlNutrientId("n"))
                .isEqualTo("CASE WHEN n1008 IS NOT NULL THEN 1008 WHEN n2048 IS NOT NULL THEN 2048 "
                        + "WHEN n2047 IS NOT NULL THEN 2047 END");
    }
}
