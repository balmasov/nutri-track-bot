package com.nutritrack.bot.lite;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LiteOfferRuleTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 2);
    private final LiteOfferRule rule = new LiteProperties(250, 7, 7, 3).offerRule();

    @Test
    void dueAfterAWeekOfUseWithThreeMissedDaysOfTheLastSeven() {
        LocalDate firstDay = TODAY.minusDays(10);
        assertThat(rule.due(TODAY, firstDay, 4, false, false)).isTrue();   // 3 of 7 missed
        assertThat(rule.due(TODAY, firstDay, 0, false, false)).isTrue();   // lapsed completely
        assertThat(rule.due(TODAY, firstDay, 5, false, false)).isFalse();  // only 2 missed
        assertThat(rule.due(TODAY, firstDay, 7, false, false)).isFalse();
    }

    @Test
    void notBeforeSevenDaysOfUse() {
        assertThat(rule.due(TODAY, TODAY.minusDays(7), 2, false, false)).isTrue();
        assertThat(rule.due(TODAY, TODAY.minusDays(6), 2, false, false)).isFalse();
        assertThat(rule.due(TODAY, null, 0, false, false)).isFalse();
    }

    @Test
    void onlyOnceAndNotInLiteMode() {
        LocalDate firstDay = TODAY.minusDays(30);
        assertThat(rule.due(TODAY, firstDay, 1, false, true)).isFalse();
        assertThat(rule.due(TODAY, firstDay, 1, true, false)).isFalse();
    }

    @Test
    void windowIsTheSevenDaysBeforeToday() {
        assertThat(rule.windowStart(TODAY)).isEqualTo(LocalDate.of(2026, 11, 25));
    }

    @Test
    void invalidConfigurationIsRejected() {
        assertThatThrownBy(() -> new LiteOfferRule(7, 7, 8)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new LiteOfferRule(7, 0, 1)).isInstanceOf(IllegalArgumentException.class);
    }
}
