package com.nutritrack.bot.reminder;

import org.junit.jupiter.api.Test;

import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

class TimeInputTest {

    @Test
    void parsesCommonForms() {
        assertThat(TimeInput.parse("12:45")).contains(LocalTime.of(12, 45));
        assertThat(TimeInput.parse("12.45")).contains(LocalTime.of(12, 45));
        assertThat(TimeInput.parse("1245")).contains(LocalTime.of(12, 45));
        assertThat(TimeInput.parse("730")).contains(LocalTime.of(7, 30));
        assertThat(TimeInput.parse("7:30 pm")).contains(LocalTime.of(19, 30));
        assertThat(TimeInput.parse("7:30PM")).contains(LocalTime.of(19, 30));
        assertThat(TimeInput.parse("7pm")).contains(LocalTime.of(19, 0));
        assertThat(TimeInput.parse("12 am")).contains(LocalTime.MIDNIGHT);
        assertThat(TimeInput.parse("12 p.m.")).contains(LocalTime.NOON);
        assertThat(TimeInput.parse(" 19 ")).contains(LocalTime.of(19, 0));
    }

    @Test
    void rejectsNonsense() {
        assertThat(TimeInput.parse("25:00")).isEmpty();
        assertThat(TimeInput.parse("12:75")).isEmpty();
        assertThat(TimeInput.parse("13 pm")).isEmpty();
        assertThat(TimeInput.parse("lunch")).isEmpty();
        assertThat(TimeInput.parse(null)).isEmpty();
    }

    @Test
    void callbackCodes() {
        assertThat(TimeInput.code(LocalTime.of(7, 5))).isEqualTo("0705");
        assertThat(TimeInput.fromCode("1930")).contains(LocalTime.of(19, 30));
        assertThat(TimeInput.fromCode("2460")).isEmpty();
        assertThat(TimeInput.fromCode("x")).isEmpty();
    }

    @Test
    void instanceIds() {
        assertThat(ReminderScheduling.instanceId(123456789012L, ReminderKind.DINNER)).isEqualTo("123456789012-d");
        assertThat(ReminderScheduling.parse("123456789012-d"))
                .contains(new ReminderScheduling.Target(123456789012L, ReminderKind.DINNER));
        assertThat(ReminderScheduling.parse("abc-d")).isEmpty();
        assertThat(ReminderScheduling.parse("12-z")).isEmpty();
    }
}
