package com.nutritrack.bot.reminder;

import java.time.LocalTime;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Typed reminder times: {@code 12:45}, {@code 12.45}, {@code 1245}, {@code 7:30 pm}, {@code 7pm}, {@code 19}. */
public final class TimeInput {

    private static final Pattern TIME = Pattern.compile(
            "(\\d{1,2})(?:[:.h ]?(\\d{2}))?\\s*(a\\.?m\\.?|p\\.?m\\.?)?");

    private TimeInput() {
    }

    public static Optional<LocalTime> parse(String text) {
        if (text == null) {
            return Optional.empty();
        }
        Matcher m = TIME.matcher(text.strip().toLowerCase(Locale.ROOT));
        if (!m.matches()) {
            return Optional.empty();
        }
        int hour = Integer.parseInt(m.group(1));
        int minute = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
        String half = m.group(3);
        if (half != null) {
            if (hour < 1 || hour > 12) {
                return Optional.empty();
            }
            boolean pm = half.startsWith("p");
            hour = hour % 12 + (pm ? 12 : 0);
        }
        if (hour > 23 || minute > 59) {
            return Optional.empty();
        }
        return Optional.of(LocalTime.of(hour, minute));
    }

    /** {@code 1230} as used in callback data. */
    public static String code(LocalTime time) {
        return String.format(Locale.ROOT, "%02d%02d", time.getHour(), time.getMinute());
    }

    public static Optional<LocalTime> fromCode(String code) {
        if (code == null || !code.matches("\\d{4}")) {
            return Optional.empty();
        }
        int hour = Integer.parseInt(code.substring(0, 2));
        int minute = Integer.parseInt(code.substring(2));
        return hour <= 23 && minute <= 59 ? Optional.of(LocalTime.of(hour, minute)) : Optional.empty();
    }
}
