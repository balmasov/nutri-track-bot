package com.nutritrack.bot.reminder;

import com.nutritrack.bot.reminder.ReminderPolicy.Facts;
import com.nutritrack.bot.reminder.ReminderPolicy.Outcome;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class ReminderPolicyTest {

    static final ZoneId NY = ZoneId.of("America/New_York");
    static final ReminderPolicy POLICY = new ReminderPolicy(new QuietHours(LocalTime.of(22, 0), LocalTime.of(8, 0)),
            3, Duration.ofMinutes(30));
    /** Wednesday. */
    static final LocalDateTime WED_LUNCH = LocalDateTime.of(2026, 12, 2, 12, 30, 5);

    static ReminderSettings settings(boolean enabled, boolean weekends) {
        return new ReminderSettings(7, enabled, LocalTime.of(8, 30), LocalTime.of(12, 30), LocalTime.of(19, 30),
                LocalTime.of(21, 0), weekends, true, DayOfWeek.SUNDAY, LocalTime.of(18, 0), null, null);
    }

    static Facts facts(ReminderKind kind, LocalDateTime local, int sentToday, boolean mealLogged) {
        return new Facts(kind, false, ZonedDateTime.of(local, NY), settings(true, true), sentToday, false, mealLogged,
                true);
    }

    @Test
    void mealReminderIsSentWhenTheMealIsNotLogged() {
        assertThat(POLICY.decide(facts(ReminderKind.LUNCH, WED_LUNCH, 0, false))).isEqualTo(Outcome.SEND);
    }

    @Test
    void mealReminderIsSkippedWhenTheMealIsAlreadyLogged() {
        assertThat(POLICY.decide(facts(ReminderKind.LUNCH, WED_LUNCH, 0, true))).isEqualTo(Outcome.SKIP_MEAL_LOGGED);
        // a snooze too
        Facts snooze = new Facts(ReminderKind.LUNCH, true, ZonedDateTime.of(WED_LUNCH.plusMinutes(30), NY),
                settings(true, true), 1, false, true, true);
        assertThat(POLICY.decide(snooze)).isEqualTo(Outcome.SKIP_MEAL_LOGGED);
    }

    @Test
    void atMostThreeBotMessagesPerDay() {
        assertThat(POLICY.decide(facts(ReminderKind.LUNCH, WED_LUNCH, 2, false))).isEqualTo(Outcome.SEND);
        assertThat(POLICY.decide(facts(ReminderKind.LUNCH, WED_LUNCH, 3, false))).isEqualTo(Outcome.SKIP_DAILY_CAP);
        Facts summary = new Facts(ReminderKind.SUMMARY, false, ZonedDateTime.of(WED_LUNCH.withHour(21).withMinute(0), NY),
                settings(true, true), 3, false, false, true);
        assertThat(POLICY.decide(summary)).isEqualTo(Outcome.SKIP_DAILY_CAP);
    }

    @Test
    void sameKindOnlyOncePerDay() {
        Facts again = new Facts(ReminderKind.LUNCH, false, ZonedDateTime.of(WED_LUNCH, NY), settings(true, true), 1,
                true, false, true);
        assertThat(POLICY.decide(again)).isEqualTo(Outcome.SKIP_ALREADY_SENT);
    }

    @Test
    void quietHours() {
        QuietHours quiet = new QuietHours(LocalTime.of(22, 0), LocalTime.of(8, 0));
        assertThat(quiet.contains(LocalTime.of(22, 0))).isTrue();
        assertThat(quiet.contains(LocalTime.of(23, 59))).isTrue();
        assertThat(quiet.contains(LocalTime.of(0, 0))).isTrue();
        assertThat(quiet.contains(LocalTime.of(7, 59))).isTrue();
        assertThat(quiet.contains(LocalTime.of(8, 0))).isFalse();
        assertThat(quiet.contains(LocalTime.of(21, 59))).isFalse();
        QuietHours afternoon = new QuietHours(LocalTime.of(13, 0), LocalTime.of(15, 0));
        assertThat(afternoon.contains(LocalTime.of(14, 0))).isTrue();
        assertThat(afternoon.contains(LocalTime.of(15, 0))).isFalse();
        assertThat(new QuietHours(LocalTime.MIDNIGHT, LocalTime.MIDNIGHT).contains(LocalTime.of(3, 0))).isFalse();

        // a snooze that lands at 22:10 is not sent
        Facts lateSnooze = new Facts(ReminderKind.DINNER, true, ZonedDateTime.of(WED_LUNCH.withHour(22).withMinute(10), NY),
                settings(true, true), 1, false, false, true);
        assertThat(POLICY.decide(lateSnooze)).isEqualTo(Outcome.SKIP_QUIET_HOURS);
        assertThat(POLICY.allowedTime(LocalTime.of(7, 30))).isFalse();
        assertThat(POLICY.allowedTime(LocalTime.of(21, 30))).isTrue();
    }

    @Test
    void lateOrEarlyRunsAreStale() {
        // after downtime: lunch reminder at 13:15 is 45 min late
        assertThat(POLICY.decide(facts(ReminderKind.LUNCH, WED_LUNCH.withHour(13).withMinute(15), 0, false)))
                .isEqualTo(Outcome.SKIP_STALE);
        // within 30 min: still sent
        assertThat(POLICY.decide(facts(ReminderKind.LUNCH, WED_LUNCH.withMinute(55), 0, false))).isEqualTo(Outcome.SEND);
        // an instance planned in the old time zone fires an hour early in the new one
        assertThat(POLICY.decide(facts(ReminderKind.LUNCH, WED_LUNCH.withHour(11), 0, false)))
                .isEqualTo(Outcome.SKIP_STALE);
        // a snooze has no fixed time
        Facts snooze = new Facts(ReminderKind.LUNCH, true, ZonedDateTime.of(WED_LUNCH.withHour(15), NY),
                settings(true, true), 1, false, false, true);
        assertThat(POLICY.decide(snooze)).isEqualTo(Outcome.SEND);
    }

    @Test
    void weekendNudgesSwitch() {
        LocalDateTime saturday = LocalDateTime.of(2026, 12, 5, 12, 30);
        Facts noWeekends = new Facts(ReminderKind.LUNCH, false, ZonedDateTime.of(saturday, NY), settings(true, false),
                0, false, false, true);
        assertThat(POLICY.decide(noWeekends)).isEqualTo(Outcome.SKIP_WEEKEND);
        assertThat(POLICY.decide(facts(ReminderKind.LUNCH, saturday, 0, false))).isEqualTo(Outcome.SEND);
        // the weekly report is not a weekend nudge
        Facts weekly = new Facts(ReminderKind.WEEKLY, false, ZonedDateTime.of(LocalDateTime.of(2026, 12, 6, 18, 0), NY),
                settings(true, false), 0, false, false, true);
        assertThat(POLICY.decide(weekly)).isEqualTo(Outcome.SEND);
    }

    @Test
    void switchedOffOrBlocked() {
        Facts off = new Facts(ReminderKind.LUNCH, false, ZonedDateTime.of(WED_LUNCH, NY), settings(false, true), 0,
                false, false, true);
        assertThat(POLICY.decide(off)).isEqualTo(Outcome.SKIP_DISABLED);
        ReminderSettings s = settings(true, true);
        ReminderSettings blocked = new ReminderSettings(s.userId(), true, s.breakfastTime(), s.lunchTime(), s.dinnerTime(),
                s.summaryTime(), true, true, s.weeklyDay(), s.weeklyTime(), null, Instant.EPOCH);
        assertThat(POLICY.decide(new Facts(ReminderKind.LUNCH, false, ZonedDateTime.of(WED_LUNCH, NY), blocked, 0,
                false, false, true))).isEqualTo(Outcome.SKIP_DISABLED);
    }

    @Test
    void summaryAndWeeklyNeedSomethingLogged() {
        Facts emptyDay = new Facts(ReminderKind.SUMMARY, false, ZonedDateTime.of(WED_LUNCH.withHour(21).withMinute(0), NY),
                settings(true, true), 0, false, false, false);
        assertThat(POLICY.decide(emptyDay)).isEqualTo(Outcome.SKIP_NOTHING_LOGGED);
        Facts emptyWeek = new Facts(ReminderKind.WEEKLY, false, ZonedDateTime.of(LocalDateTime.of(2026, 12, 6, 18, 0), NY),
                settings(true, true), 0, false, false, false);
        assertThat(POLICY.decide(emptyWeek)).isEqualTo(Outcome.SKIP_NOTHING_LOGGED);
        // the weekly report on the wrong day (time zone changed) is stale
        Facts wrongDay = new Facts(ReminderKind.WEEKLY, false, ZonedDateTime.of(LocalDateTime.of(2026, 12, 5, 18, 0), NY),
                settings(true, true), 0, false, false, true);
        assertThat(POLICY.decide(wrongDay)).isEqualTo(Outcome.SKIP_STALE);
    }

    @Test
    void localTimeIsUsedAcrossZonesAndDst() {
        // The same instant is lunch in Los Angeles and mid-afternoon in New York.
        Instant instant = Instant.parse("2026-07-15T19:30:00Z");
        Facts la = new Facts(ReminderKind.LUNCH, false, instant.atZone(ZoneId.of("America/Los_Angeles")),
                settings(true, true), 0, false, false, true);
        Facts ny = new Facts(ReminderKind.LUNCH, false, instant.atZone(NY), settings(true, true), 0, false, false, true);
        assertThat(POLICY.decide(la)).isEqualTo(Outcome.SEND);
        assertThat(POLICY.decide(ny)).isEqualTo(Outcome.SKIP_STALE);
        // first day of DST: the job planned for 12:30 EDT runs at 16:30Z and finds 12:30 local
        Facts dst = new Facts(ReminderKind.LUNCH, false, Instant.parse("2026-03-08T16:30:00Z").atZone(NY),
                settings(true, true), 0, false, false, true);
        assertThat(POLICY.decide(dst)).isEqualTo(Outcome.SEND);
    }
}
