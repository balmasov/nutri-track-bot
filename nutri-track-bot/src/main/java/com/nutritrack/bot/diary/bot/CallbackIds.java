package com.nutritrack.bot.diary.bot;

import com.nutritrack.bot.diary.model.Meal;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Optional;

/** Encoding of dates and compound ids in callback data ({@code 20261202}, {@code 20261202_b}, {@code 123_-10}). */
public final class CallbackIds {

    private static final DateTimeFormatter DATE = DateTimeFormatter.BASIC_ISO_DATE;

    private CallbackIds() {
    }

    public static String date(LocalDate date) {
        return DATE.format(date);
    }

    public static Optional<LocalDate> date(String id) {
        try {
            return id == null ? Optional.empty() : Optional.of(LocalDate.parse(id, DATE));
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
    }

    public static String dateMeal(LocalDate date, Meal meal) {
        return date(date) + "_" + meal.code();
    }

    public record DateMeal(LocalDate date, Meal meal) {
    }

    public static Optional<DateMeal> dateMeal(String id) {
        String[] parts = id == null ? new String[0] : id.split("_");
        if (parts.length != 2) {
            return Optional.empty();
        }
        return date(parts[0]).flatMap(d -> Meal.fromCode(parts[1]).map(m -> new DateMeal(d, m)));
    }

    /** {@code <long>_<suffix>}. */
    public record IdAnd(long id, String suffix) {
    }

    public static Optional<IdAnd> idAnd(String id) {
        if (id == null) {
            return Optional.empty();
        }
        int sep = id.indexOf('_');
        if (sep <= 0 || sep == id.length() - 1) {
            return Optional.empty();
        }
        try {
            return Optional.of(new IdAnd(Long.parseLong(id.substring(0, sep)), id.substring(sep + 1)));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }
}
