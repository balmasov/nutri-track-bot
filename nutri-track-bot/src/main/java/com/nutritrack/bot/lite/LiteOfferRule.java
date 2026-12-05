package com.nutritrack.bot.lite;

import java.time.LocalDate;

/**
 * When the one-time "Want a lighter way to log?" offer is due (pure): the user tracks in full mode, was never
 * offered lite mode, logged for the first time at least {@code minDaysOfUse} days ago, and of the
 * {@code windowDays} days before today at least {@code minMissedDays} have no entries ({@code user_day_stats}).
 * Today is not counted: it is not over yet.
 */
public record LiteOfferRule(int minDaysOfUse, int windowDays, int minMissedDays) {

    public LiteOfferRule {
        if (minDaysOfUse < 0 || windowDays < 1 || minMissedDays < 1 || minMissedDays > windowDays) {
            throw new IllegalArgumentException("Invalid lite offer rule: " + minDaysOfUse + "/" + windowDays + "/"
                    + minMissedDays);
        }
    }

    /** First day of the window; the window ends yesterday. */
    public LocalDate windowStart(LocalDate today) {
        return today.minusDays(windowDays);
    }

    /**
     * @param firstLoggedDay     the user's first day with entries (null: never logged)
     * @param loggedDaysInWindow days with entries in [{@link #windowStart}, today − 1]
     */
    public boolean due(LocalDate today, LocalDate firstLoggedDay, int loggedDaysInWindow, boolean lite,
                       boolean alreadyOffered) {
        if (lite || alreadyOffered || firstLoggedDay == null) {
            return false;
        }
        if (firstLoggedDay.plusDays(minDaysOfUse).isAfter(today)) {
            return false;
        }
        return windowDays - loggedDaysInWindow >= minMissedDays;
    }
}
