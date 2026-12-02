package com.nutritrack.bot.recipe;

import com.nutritrack.bot.diary.model.DisplayUnit;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class WeightInputTest {

    @Test
    void gramsWithAndWithoutUnit() {
        assertThat(WeightInput.grams("1830", DisplayUnit.G)).contains(1830.0);
        assertThat(WeightInput.grams("1830 g", DisplayUnit.G)).contains(1830.0);
        assertThat(WeightInput.grams("1 830 г", DisplayUnit.G)).contains(1830.0);
        assertThat(WeightInput.grams("1830,5гр", DisplayUnit.G)).contains(1830.5);
        assertThat(WeightInput.grams("1.8 kg", DisplayUnit.G)).contains(1800.0);
        assertThat(WeightInput.grams("1,8 кг", DisplayUnit.G)).contains(1800.0);
    }

    @Test
    void ouncesPoundsAndTheDisplayUnit() {
        assertThat(WeightInput.grams("10 oz", DisplayUnit.G).orElseThrow()).isCloseTo(283.495, within(1e-9));
        assertThat(WeightInput.grams("10", DisplayUnit.OZ).orElseThrow()).isCloseTo(283.495, within(1e-9));
        assertThat(WeightInput.grams("10 g", DisplayUnit.OZ)).contains(10.0);
        assertThat(WeightInput.grams("2 lb", DisplayUnit.G).orElseThrow()).isCloseTo(907.18474, within(1e-9));
    }

    @Test
    void notAWeight() {
        assertThat(WeightInput.grams("abc", DisplayUnit.G)).isEmpty();
        assertThat(WeightInput.grams("0", DisplayUnit.G)).isEmpty();
        assertThat(WeightInput.grams("rice 200", DisplayUnit.G)).isEmpty();
        assertThat(WeightInput.grams(null, DisplayUnit.G)).isEmpty();
    }

    @Test
    void namedCookware() {
        assertThat(WeightInput.named("Big pot 1250 g", DisplayUnit.G)).contains(new WeightInput.Named("Big pot", 1250));
        assertThat(WeightInput.named("Большая кастрюля 1 250", DisplayUnit.G))
                .contains(new WeightInput.Named("Большая кастрюля", 1250));
        assertThat(WeightInput.named("Skillet - 2.5 lb", DisplayUnit.G).orElseThrow().grams())
                .isCloseTo(1133.98, within(0.01));
        assertThat(WeightInput.named("Big pot", DisplayUnit.G)).isEmpty();
        assertThat(WeightInput.named("1250", DisplayUnit.G)).isEmpty();
    }
}
