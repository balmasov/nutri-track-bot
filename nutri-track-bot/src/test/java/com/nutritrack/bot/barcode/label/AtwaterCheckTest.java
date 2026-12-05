package com.nutritrack.bot.barcode.label;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class AtwaterCheckTest {

    @Test
    void typicalLabelPasses() {
        // 230 kcal, fat 8 g, carbs 37 g, protein 3 g: 4*3 + 4*37 + 9*8 = 232
        AtwaterCheck.Result result = AtwaterCheck.check(230, 3, 8, 37);
        assertThat(result.passed()).isTrue();
        assertThat(result.computedKcal()).isEqualTo(232);
        assertThat(result.tolerance()).isCloseTo(34.5, within(1e-9));
    }

    @Test
    void toleranceIsFifteenPercentOrTwentyKcal() {
        // 1000 kcal: tolerance 150
        assertThat(AtwaterCheck.check(1000, 0, 0, 287.5).passed()).isTrue();   // 1150
        assertThat(AtwaterCheck.check(1000, 0, 0, 288).passed()).isFalse();    // 1152
        // 50 kcal: 15 % would be 7.5, the floor is 20
        assertThat(AtwaterCheck.check(50, 0, 0, 17.5).passed()).isTrue();      // 70
        assertThat(AtwaterCheck.check(50, 0, 0, 17.6).passed()).isFalse();     // 70.4
        // zero-calorie drink with no macros
        assertThat(AtwaterCheck.check(0, 0, 0, 0).passed()).isTrue();
    }

    @Test
    void typoFails() {
        // a dropped digit: 23 kcal instead of 230
        AtwaterCheck.Result result = AtwaterCheck.check(23, 3, 8, 37);
        assertThat(result.passed()).isFalse();
        assertThat(result.difference()).isEqualTo(209);
    }
}
