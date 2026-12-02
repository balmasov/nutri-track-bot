package com.nutritrack.bot.reminder;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;

/**
 * When a reminder fires next: the next instant after {@code after} whose local time in {@code zone} is the
 * configured time. Works across DST changes because every occurrence is computed from the local date and time
 * (a "12:30" reminder stays at 12:30 local, i.e. 17:30Z in winter and 16:30Z in summer in New York). A local
 * time that does not exist on a spring-forward day is moved forward by the gap; on a fall-back day the earlier
 * of the two instants is used.
 */
public final class ReminderTimes {

    private ReminderTimes() {
    }

    /** Next daily occurrence of {@code time} strictly after {@code after}. */
    public static Instant nextDaily(LocalTime time, ZoneId zone, Instant after) {
        LocalDate date = after.atZone(zone).toLocalDate();
        for (int i = 0; i < 3; i++) {
            Instant candidate = ZonedDateTime.of(date.plusDays(i), time, zone).toInstant();
            if (candidate.isAfter(after)) {
                return candidate;
            }
        }
        throw new IllegalStateException("No next occurrence of " + time + " in " + zone + " after " + after);
    }

    /** Next weekly occurrence of {@code day} {@code time} strictly after {@code after}. */
    public static Instant nextWeekly(DayOfWeek day, LocalTime time, ZoneId zone, Instant after) {
        LocalDate date = after.atZone(zone).toLocalDate().with(TemporalAdjusters.nextOrSame(day));
        for (int i = 0; i < 3; i++) {
            Instant candidate = ZonedDateTime.of(date.plusWeeks(i), time, zone).toInstant();
            if (candidate.isAfter(after)) {
                return candidate;
            }
        }
        throw new IllegalStateException("No next occurrence of " + day + " " + time + " in " + zone);
    }

    /** Next occurrence of a kind for these settings, or null when it is not active. */
    public static Instant next(ReminderKind kind, ReminderSettings settings, ZoneId zone, Instant after) {
        if (!settings.active(kind)) {
            return null;
        }
        return kind == ReminderKind.WEEKLY
                ? nextWeekly(settings.weeklyDay(), settings.weeklyTime(), zone, after)
                : nextDaily(settings.time(kind), zone, after);
    }
}
