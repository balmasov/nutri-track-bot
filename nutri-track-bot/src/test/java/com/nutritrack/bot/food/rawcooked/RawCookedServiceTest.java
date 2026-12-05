package com.nutritrack.bot.food.rawcooked;

import com.nutritrack.bot.food.model.Nutrients;
import com.nutritrack.bot.food.model.PrepState;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class RawCookedServiceTest {

    private static final Nutrients RAW_RICE = new Nutrients(365.0, 7.13, 0.66, 79.95, null, null, null);

    @Test
    void rawToCookedFromTheRawFood() {
        ConversionResult result = RawCookedService.compute(RAW_RICE, true, 50, PrepState.DRY, PrepState.COOKED,
                2.8, 7, "fdc_sr_legacy:water_balance", 1, 2);

        assertThat(result.toGrams()).isCloseTo(140, within(1e-9));
        assertThat(result.total().kcal()).isCloseTo(182.5, within(1e-9));   // energy of 50 g raw
        assertThat(result.toPer100().kcal()).isCloseTo(130.36, within(0.01));
        assertThat(result.factorSource()).isEqualTo("fdc_sr_legacy:water_balance");
        assertThat(result.pairId()).isEqualTo(7);
    }

    @Test
    void cookedToRawFromTheRawFoodKeepsTheSameEnergy() {
        ConversionResult result = RawCookedService.compute(RAW_RICE, true, 140, PrepState.COOKED, PrepState.RAW,
                2.8, 7, "s", 1, 2);
        assertThat(result.toGrams()).isCloseTo(50, within(1e-9));
        assertThat(result.total().kcal()).isCloseTo(182.5, within(1e-9));
        assertThat(result.toPer100().kcal()).isCloseTo(365.0, within(1e-9));
    }

    @Test
    void conversionFromTheCookedFood() {
        Nutrients cookedRice = new Nutrients(130.0, 2.69, 0.28, 28.17, null, null, null);
        ConversionResult result = RawCookedService.compute(cookedRice, false, 100, PrepState.COOKED, PrepState.DRY,
                2.6, 7, "s", 1, 2);
        assertThat(result.toGrams()).isCloseTo(38.46, within(0.01));
        assertThat(result.total().kcal()).isCloseTo(130.0, within(1e-9));
        assertThat(result.toPer100().kcal()).isCloseTo(338.0, within(1e-9));
    }

    @Test
    void sameStateIsIdentity() {
        ConversionResult result = RawCookedService.compute(RAW_RICE, true, 80, PrepState.RAW, PrepState.RAW,
                2.8, 7, "s", 1, 2);
        assertThat(result.toGrams()).isEqualTo(80);
        assertThat(result.total().kcal()).isCloseTo(292, within(1e-9));
    }
}
