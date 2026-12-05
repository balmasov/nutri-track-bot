package com.nutritrack.bot.food.rawcooked;

import com.nutritrack.bot.food.model.Nutrients;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class YieldMathTest {

    @Test
    void gramsBetweenStates() {
        assertThat(YieldMath.cookedGrams(100, 2.8)).isCloseTo(280, within(1e-9));
        assertThat(YieldMath.rawGrams(280, 2.8)).isCloseTo(100, within(1e-9));
    }

    @Test
    void cookedValuePer100IsRawValueDividedByYield() {
        Nutrients raw = new Nutrients(365.0, 7.13, 0.66, 79.95, 1.3, null, 5.0);
        Nutrients cooked = YieldMath.cookedPer100(raw, 2.8);
        assertThat(cooked.kcal()).isCloseTo(130.36, within(0.01));
        assertThat(cooked.protein()).isCloseTo(2.546, within(0.001));
        assertThat(cooked.sugars()).isNull();
        assertThat(YieldMath.rawPer100(cooked, 2.8).kcal()).isCloseTo(365.0, within(1e-9));
    }

    @Test
    void yieldFromWaterBalance() {
        assertThat(YieldMath.yieldFromWater(11.62, 68.44)).isEqualTo(2.8);
        assertThat(YieldMath.yieldFromWater(74.8, 65.3)).isEqualTo(0.726);
        assertThat(YieldMath.yieldFromWater(null, 65.3)).isNull();
        assertThat(YieldMath.yieldFromWater(10.0, 100.0)).isNull();
        assertThat(YieldMath.yieldFromWater(1.0, 99.0)).isNull(); // 99x is implausible
    }

    @Test
    void yieldMustBePositive() {
        assertThatThrownBy(() -> YieldMath.cookedGrams(100, 0)).isInstanceOf(IllegalArgumentException.class);
    }
}
