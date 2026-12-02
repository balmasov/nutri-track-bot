package com.nutritrack.bot.reminder;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZonedDateTime;

/**
 * Whether a due reminder is actually sent (pure; the facts come from {@link ReminderService}).
 * Order of the checks: switched off → quiet hours → stale (the scheduled local time is not "now", e.g. after
 * downtime or a time-zone change) → weekend → already sent today → daily cap → meal already logged →
 * nothing to summarize.
 *
 * @param quietHours  no bot-initiated messages in these local hours
 * @param maxPerDay   bot-initiated messages per user and local day
 * @param maxLateness a reminder later than this after its local time is skipped (the next one is scheduled)
 */
public record ReminderPolicy(QuietHours quietHours, int maxPerDay, Duration maxLateness) {

    /** Allowed earliness (scheduler clocks and polling are not exact). */
    static final Duration EARLY_TOLERANCE = Duration.ofMinutes(2);

    public enum Outcome {
        SEND,
        SKIP_DISABLED,
        SKIP_QUIET_HOURS,
        SKIP_STALE,
        SKIP_WEEKEND,
        SKIP_ALREADY_SENT,
        SKIP_DAILY_CAP,
        SKIP_MEAL_LOGGED,
        SKIP_NOTHING_LOGGED
    }

    /**
     * @param snooze           a snoozed meal reminder (fires at any time; no staleness check)
     * @param sentToday        bot-initiated messages already sent to the user today (local date)
     * @param kindSentToday    this kind was already sent today
     * @param mealLogged       the reminder's meal already has an entry today
     * @param somethingToShow  summary: something is logged today; weekly: something is logged this week
     */
    public record Facts(ReminderKind kind, boolean snooze, ZonedDateTime localNow, ReminderSettings settings,
                        int sentToday, boolean kindSentToday, boolean mealLogged, boolean somethingToShow) {
    }

    public Outcome decide(Facts f) {
        ReminderSettings s = f.settings();
        ReminderKind kind = f.kind();
        if (s.blockedAt() != null || !s.active(kind) && !(f.snooze() && s.enabled())) {
            return Outcome.SKIP_DISABLED;
        }
        LocalTime localTime = f.localNow().toLocalTime();
        if (quietHours.contains(localTime)) {
            return Outcome.SKIP_QUIET_HOURS;
        }
        if (!f.snooze() && stale(kind, s, f.localNow())) {
            return Outcome.SKIP_STALE;
        }
        if (kind != ReminderKind.WEEKLY && !s.weekendNudges() && isWeekend(f.localNow().getDayOfWeek())) {
            return Outcome.SKIP_WEEKEND;
        }
        if (!f.snooze() && f.kindSentToday()) {
            return Outcome.SKIP_ALREADY_SENT;
        }
        if (f.sentToday() >= maxPerDay) {
            return Outcome.SKIP_DAILY_CAP;
        }
        if (kind.isMeal() && f.mealLogged()) {
            return Outcome.SKIP_MEAL_LOGGED;
        }
        if (!kind.isMeal() && !f.somethingToShow()) {
            return Outcome.SKIP_NOTHING_LOGGED;
        }
        return Outcome.SEND;
    }

    /** The scheduled local time is not within [−2 min, +maxLateness] of now (or the weekday is wrong). */
    boolean stale(ReminderKind kind, ReminderSettings s, ZonedDateTime localNow) {
        LocalTime time = s.time(kind);
        if (time == null) {
            return true;
        }
        if (kind == ReminderKind.WEEKLY && localNow.getDayOfWeek() != s.weeklyDay()) {
            return true;
        }
        LocalDateTime now = localNow.toLocalDateTime();
        LocalDateTime scheduled = now.toLocalDate().atTime(time);
        // A late evening reminder may be checked just after midnight: compare with yesterday's occurrence too.
        Duration lateness = Duration.between(scheduled, now);
        if (lateness.isNegative() && lateness.abs().compareTo(Duration.ofHours(12)) > 0) {
            lateness = Duration.between(scheduled.minusDays(1), now);
        }
        return lateness.compareTo(EARLY_TOLERANCE.negated()) < 0 || lateness.compareTo(maxLateness) > 0;
    }

    public static boolean isWeekend(DayOfWeek day) {
        return day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY;
    }

    /** A time the user may choose: not inside quiet hours. */
    public boolean allowedTime(LocalTime time) {
        return !quietHours.contains(time);
    }
}
