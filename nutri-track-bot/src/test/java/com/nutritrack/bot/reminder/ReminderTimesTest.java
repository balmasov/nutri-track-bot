package com.nutritrack.bot.reminder;

import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

/** Next local occurrence of reminders across US time zones and DST changes. */
class ReminderTimesTest {

    static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
    static final ZoneId LOS_ANGELES = ZoneId.of("America/Los_Angeles");
    static final ZoneId PHOENIX = ZoneId.of("America/Phoenix");
    static final ZoneId HONOLULU = ZoneId.of("Pacific/Honolulu");
    static final LocalTime LUNCH = LocalTime.of(12, 30);

    @Test
    void sameDayWhenTheTimeIsStillAhead() {
        Instant next = ReminderTimes.nextDaily(LUNCH, NEW_YORK, Instant.parse("2026-12-02T15:00:00Z"));
        assertThat(next).isEqualTo(Instant.parse("2026-12-02T17:30:00Z")); // 12:30 EST = UTC−5
    }

    @Test
    void nextDayWhenTheTimeHasPassedOrIsNow() {
        assertThat(ReminderTimes.nextDaily(LUNCH, NEW_YORK, Instant.parse("2026-12-02T17:30:00Z")))
                .isEqualTo(Instant.parse("2026-12-03T17:30:00Z"));
        assertThat(ReminderTimes.nextDaily(LUNCH, NEW_YORK, Instant.parse("2026-12-02T20:00:00Z")))
                .isEqualTo(Instant.parse("2026-12-03T17:30:00Z"));
    }

    @Test
    void springForwardKeepsTheLocalTime() {
        // 2026-03-08: US clocks go 02:00 → 03:00. Lunch the day before is 17:30Z (EST), on the day 16:30Z (EDT).
        Instant saturdayLunch = Instant.parse("2026-03-07T17:30:00Z");
        Instant sunday = ReminderTimes.nextDaily(LUNCH, NEW_YORK, saturdayLunch);
        assertThat(sunday).isEqualTo(Instant.parse("2026-03-08T16:30:00Z"));
        assertThat(sunday.atZone(NEW_YORK).toLocalTime()).isEqualTo(LUNCH);
        // Pacific: 12:30 PST = 20:30Z, 12:30 PDT = 19:30Z
        assertThat(ReminderTimes.nextDaily(LUNCH, LOS_ANGELES, Instant.parse("2026-03-07T20:30:00Z")))
                .isEqualTo(Instant.parse("2026-03-08T19:30:00Z"));
    }

    @Test
    void fallBackKeepsTheLocalTime() {
        // 2026-11-01: US clocks go 02:00 → 01:00.
        Instant saturdayDinner = Instant.parse("2026-10-31T23:30:00Z"); // 19:30 EDT
        Instant sunday = ReminderTimes.nextDaily(LocalTime.of(19, 30), NEW_YORK, saturdayDinner);
        assertThat(sunday).isEqualTo(Instant.parse("2026-11-02T00:30:00Z")); // 19:30 EST
        assertThat(sunday.atZone(NEW_YORK).toLocalTime()).isEqualTo(LocalTime.of(19, 30));
    }

    @Test
    void zonesWithoutDstDoNotMove() {
        // Arizona and Hawaii have no DST: the UTC instant is the same before and after the US change.
        assertThat(ReminderTimes.nextDaily(LUNCH, PHOENIX, Instant.parse("2026-03-07T19:30:00Z")))
                .isEqualTo(Instant.parse("2026-03-08T19:30:00Z"));
        assertThat(ReminderTimes.nextDaily(LUNCH, HONOLULU, Instant.parse("2026-11-01T12:00:00Z")))
                .isEqualTo(Instant.parse("2026-11-01T22:30:00Z"));
    }

    @Test
    void aLocalTimeInTheSpringGapMovesForward() {
        Instant next = ReminderTimes.nextDaily(LocalTime.of(2, 30), NEW_YORK, Instant.parse("2026-03-08T05:00:00Z"));
        assertThat(next.atZone(NEW_YORK).toLocalTime()).isEqualTo(LocalTime.of(3, 30));
    }

    @Test
    void weeklyOnTheChosenDayAcrossDst() {
        // Sunday 18:00 New York; asked on Wednesday 2026-10-28 → Sunday 2026-11-01 18:00 EST (after fall back)
        Instant next = ReminderTimes.nextWeekly(DayOfWeek.SUNDAY, LocalTime.of(18, 0), NEW_YORK,
                Instant.parse("2026-10-28T12:00:00Z"));
        assertThat(next).isEqualTo(Instant.parse("2026-11-01T23:00:00Z"));
        // right after it fired → a week later
        assertThat(ReminderTimes.nextWeekly(DayOfWeek.SUNDAY, LocalTime.of(18, 0), NEW_YORK, next))
                .isEqualTo(Instant.parse("2026-11-08T23:00:00Z"));
        // on Sunday morning → the same day
        assertThat(ReminderTimes.nextWeekly(DayOfWeek.SUNDAY, LocalTime.of(18, 0), NEW_YORK,
                Instant.parse("2026-11-08T15:00:00Z"))).isEqualTo(Instant.parse("2026-11-08T23:00:00Z"));
    }

    @Test
    void nextFollowsTheSwitches() {
        ReminderSettings off = ReminderSettings.defaults(1);
        assertThat(ReminderTimes.next(ReminderKind.LUNCH, off, NEW_YORK, Instant.EPOCH)).isNull();
        ReminderSettings on = new ReminderSettings(1, true, null, LUNCH, null, LocalTime.of(21, 0), true, false,
                DayOfWeek.SUNDAY, LocalTime.of(18, 0), null, null);
        assertThat(ReminderTimes.next(ReminderKind.LUNCH, on, NEW_YORK, Instant.parse("2026-12-02T15:00:00Z")))
                .isEqualTo(Instant.parse("2026-12-02T17:30:00Z"));
        assertThat(ReminderTimes.next(ReminderKind.BREAKFAST, on, NEW_YORK, Instant.EPOCH)).isNull();
        assertThat(ReminderTimes.next(ReminderKind.DINNER, on, NEW_YORK, Instant.EPOCH)).isNull();
        assertThat(ReminderTimes.next(ReminderKind.WEEKLY, on, NEW_YORK, Instant.EPOCH)).isNull();
    }
}
