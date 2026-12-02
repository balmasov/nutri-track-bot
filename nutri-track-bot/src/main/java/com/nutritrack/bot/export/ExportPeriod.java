package com.nutritrack.bot.export;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Optional;

/** Which diary entries an export contains, by the user's local date. Recipes and products are always exported in full. */
public enum ExportPeriod {

    /** The 30 local days ending today. */
    LAST_30_DAYS("30d"),
    /** January 1 of the current local year until today. */
    THIS_YEAR("year"),
    /** Every entry. */
    ALL("all");

    private final String code;

    ExportPeriod(String code) {
        this.code = code;
    }

    /** Short id used in callback data and file names. */
    public String code() {
        return code;
    }

    public static Optional<ExportPeriod> fromCode(String code) {
        return Arrays.stream(values()).filter(p -> p.code.equals(code)).findFirst();
    }

    /** First local date included, or null for {@link #ALL}. */
    public LocalDate from(LocalDate today) {
        return switch (this) {
            case LAST_30_DAYS -> today.minusDays(29);
            case THIS_YEAR -> today.withDayOfYear(1);
            case ALL -> null;
        };
    }
}
