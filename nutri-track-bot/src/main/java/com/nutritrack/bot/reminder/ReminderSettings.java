package com.nutritrack.bot.reminder;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;

/**
 * A user's {@code /reminders} settings ({@code reminder_settings}). Times are local times in the user's time zone.
 *
 * @param enabled       master switch of meal reminders and the evening summary
 * @param breakfastTime null = no breakfast reminder (likewise lunch, dinner, summary)
 * @param weekendNudges meal reminders and the evening summary also on Saturday and Sunday
 * @param weeklyEnabled the weekly report (its own opt-in)
 * @param blockedAt     the user blocked the bot (Telegram 403); everything was switched off then
 */
public record ReminderSettings(long userId, boolean enabled, LocalTime breakfastTime, LocalTime lunchTime,
                               LocalTime dinnerTime, LocalTime summaryTime, boolean weekendNudges,
                               boolean weeklyEnabled, DayOfWeek weeklyDay, LocalTime weeklyTime,
                               ReminderKind inputTarget, Instant blockedAt) {

    public static final LocalTime DEFAULT_LUNCH = LocalTime.of(12, 30);
    public static final LocalTime DEFAULT_DINNER = LocalTime.of(19, 30);
    public static final LocalTime DEFAULT_SUMMARY = LocalTime.of(21, 0);
    public static final DayOfWeek DEFAULT_WEEKLY_DAY = DayOfWeek.SUNDAY;
    public static final LocalTime DEFAULT_WEEKLY_TIME = LocalTime.of(18, 0);

    /** A user who never opened /reminders: everything off, default times offered. */
    public static ReminderSettings defaults(long userId) {
        return new ReminderSettings(userId, false, null, DEFAULT_LUNCH, DEFAULT_DINNER, DEFAULT_SUMMARY, true,
                false, DEFAULT_WEEKLY_DAY, DEFAULT_WEEKLY_TIME, null, null);
    }

    /** The configured local time of a kind (null = off); ignores the switches. */
    public LocalTime time(ReminderKind kind) {
        return switch (kind) {
            case BREAKFAST -> breakfastTime;
            case LUNCH -> lunchTime;
            case DINNER -> dinnerTime;
            case SUMMARY -> summaryTime;
            case WEEKLY -> weeklyTime;
        };
    }

    /** Whether this kind should be scheduled at all. */
    public boolean active(ReminderKind kind) {
        if (kind == ReminderKind.WEEKLY) {
            return weeklyEnabled;
        }
        return enabled && time(kind) != null;
    }
}
