package com.nutritrack.bot.reminder;

import java.time.LocalTime;

/**
 * Local hours without bot-initiated messages, e.g. 22:00–08:00 (may wrap midnight). {@code start == end}
 * means no quiet hours.
 */
public record QuietHours(LocalTime start, LocalTime end) {

    public boolean contains(LocalTime time) {
        if (start.equals(end)) {
            return false;
        }
        if (start.isBefore(end)) {
            return !time.isBefore(start) && time.isBefore(end);
        }
        return !time.isBefore(start) || time.isBefore(end);
    }
}
