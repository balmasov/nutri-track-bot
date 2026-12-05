package com.nutritrack.bot.food.rawcooked;

import com.nutritrack.bot.food.model.FoodItem;
import com.nutritrack.bot.food.model.FoodSource;
import com.nutritrack.bot.food.model.Nutrients;
import com.nutritrack.bot.food.model.PrepState;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class YieldFactorsTest {

    private static final Instant NOV_10 = Instant.parse("2026-11-10T18:00:00Z");
    private static final Instant NOV_12 = Instant.parse("2026-11-12T18:00:00Z");
    private static final Instant NOV_20 = Instant.parse("2026-11-20T18:00:00Z");
    private static final YieldFactors.Stored MANUAL = new YieldFactors.Stored(2.8, NOV_20);
    private static final YieldFactors.Reference REFERENCE = new YieldFactors.Reference(2.6, "fdc_sr_legacy:water_balance");

    @Test
    void measuredWinsOverManualAndReference() {
        YieldFactor factor = YieldFactors.choose(List.of(new YieldFactors.Stored(2.7, NOV_12)), MANUAL, REFERENCE)
                .orElseThrow();
        assertThat(factor.source()).isEqualTo(YieldFactor.Source.MEASURED);
        assertThat(factor.factor()).isEqualTo(2.7);
        assertThat(factor.at()).isEqualTo(NOV_12);
        assertThat(factor.measurements()).isEqualTo(1);
    }

    @Test
    void medianOfTheLastThreeMeasurements() {
        List<YieldFactors.Stored> measured = List.of(
                new YieldFactors.Stored(2.5, NOV_10),
                new YieldFactors.Stored(3.4, NOV_12),
                new YieldFactors.Stored(2.7, NOV_20),
                new YieldFactors.Stored(2.9, Instant.parse("2026-11-01T00:00:00Z")));   // older than the last 3
        YieldFactor factor = YieldFactors.choose(measured, null, null).orElseThrow();
        assertThat(factor.factor()).isEqualTo(2.7);
        assertThat(factor.measurements()).isEqualTo(3);
        assertThat(factor.at()).isEqualTo(NOV_20);

        assertThat(YieldFactors.choose(List.of(new YieldFactors.Stored(2.6, NOV_10), new YieldFactors.Stored(2.8, NOV_12)),
                null, null).orElseThrow().factor()).isCloseTo(2.7, within(1e-9));
    }

    @Test
    void manualThenReferenceThenNothing() {
        assertThat(YieldFactors.choose(List.of(), MANUAL, REFERENCE)).hasValueSatisfying(f -> {
            assertThat(f.source()).isEqualTo(YieldFactor.Source.MANUAL);
            assertThat(f.factor()).isEqualTo(2.8);
            assertThat(f.at()).isEqualTo(NOV_20);
        });
        assertThat(YieldFactors.choose(List.of(), null, REFERENCE)).hasValueSatisfying(f -> {
            assertThat(f.source()).isEqualTo(YieldFactor.Source.REFERENCE);
            assertThat(f.referenceSource()).isEqualTo("fdc_sr_legacy:water_balance");
        });
        assertThat(YieldFactors.choose(List.of(), null, null)).isEmpty();
    }

    @Test
    void plausibleFactors() {
        assertThat(YieldFactors.plausible(2.8)).isTrue();
        assertThat(YieldFactors.plausible(0.7)).isTrue();
        assertThat(YieldFactors.plausible(0.1)).isFalse();
        assertThat(YieldFactors.plausible(28)).isFalse();
    }

    @Test
    void conversionsBothWaysUseTheRawFoodsEnergy() {
        FoodItem dry = new FoodItem(1, FoodSource.FDC_SR_LEGACY, "170685", "Buckwheat groats, roasted, dry", null,
                PrepState.DRY, null, "g", new Nutrients(346.0, 11.7, 2.7, 75.0, null, null, null), 1008, 4, true);
        FoodItem cooked = new FoodItem(2, FoodSource.FDC_SR_LEGACY, "170686", "Buckwheat groats, roasted, cooked", null,
                PrepState.COOKED, null, "g", new Nutrients(92.0, 3.4, 0.6, 19.9, null, null, null), 1008, 4, true);
        YieldConversionService.Target target = new YieldConversionService.Target(dry, cooked);
        YieldFactor factor = new YieldFactor(2.8, YieldFactor.Source.MEASURED, NOV_12, 1, null);

        YieldConversionService.Conversion toCooked = YieldConversionService.convert(target, factor, 70, PrepState.DRY);
        assertThat(toCooked.cookedGrams()).isCloseTo(196, within(1e-9));
        assertThat(toCooked.rawGrams()).isEqualTo(70);
        assertThat(toCooked.fromCooked()).isFalse();
        assertThat(toCooked.total().kcal()).isCloseTo(242.2, within(1e-9));

        YieldConversionService.Conversion toDry = YieldConversionService.convert(target, factor, 196, PrepState.COOKED);
        assertThat(toDry.rawGrams()).isCloseTo(70, within(1e-9));
        assertThat(toDry.fromCooked()).isTrue();
        assertThat(toDry.total().kcal()).isCloseTo(242.2, within(1e-9));
    }
}
