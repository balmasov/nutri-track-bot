package com.nutritrack.bot.recipe;

import com.nutritrack.bot.diary.model.DisplayUnit;
import com.nutritrack.bot.diary.model.Units;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses weights typed in the recipe dialogs: {@code 1830}, {@code 1830 g}, {@code 1 830 г}, {@code 64.5 oz},
 * {@code 1.8 kg}, {@code 4 lb}. A number without a unit is in the user's display unit (g or oz).
 * {@link #named} reads a cookware item: {@code Big pot 1250 g}.
 */
public final class WeightInput {

    static final double POUND_GRAMS = 453.59237;

    private static final String NUMBER = "(\\d{1,3}(?: \\d{3})+|\\d{1,6})(?:[.,](\\d{1,3}))?";
    private static final String UNIT = "(g|gr|grams?|г|гр|грамм(?:а|ов)?|kg|кг|oz|ounces?|унц(?:ия|ии|ий)?|lbs?|pounds?|фунт(?:а|ов)?)";
    private static final Pattern WEIGHT = Pattern.compile(NUMBER + "\\s*" + UNIT + "?\\.?",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern NAMED = Pattern.compile("(.*?\\p{L}.*?)[\\s,:\\-–—]+(" + NUMBER + "\\s*" + UNIT + "?\\.?)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** A name followed by a weight. */
    public record Named(String name, double grams) {
    }

    private WeightInput() {
    }

    /** Grams of a typed weight; empty unless the text is a positive weight. */
    public static Optional<Double> grams(String text, DisplayUnit displayUnit) {
        if (text == null) {
            return Optional.empty();
        }
        Matcher m = WEIGHT.matcher(text.strip().replaceAll("\\s+", " "));
        if (!m.matches()) {
            return Optional.empty();
        }
        double number = Double.parseDouble(m.group(1).replace(" ", "") + (m.group(2) == null ? "" : "." + m.group(2)));
        double grams = toGrams(number, m.group(3), displayUnit);
        return grams > 0 ? Optional.of(grams) : Optional.empty();
    }

    /** "Big pot 1250 g" → ("Big pot", 1250). */
    public static Optional<Named> named(String text, DisplayUnit displayUnit) {
        if (text == null) {
            return Optional.empty();
        }
        Matcher m = NAMED.matcher(text.strip().replaceAll("\\s+", " "));
        if (!m.matches()) {
            return Optional.empty();
        }
        String name = m.group(1).strip();
        return grams(m.group(2), displayUnit).filter(g -> !name.isEmpty()).map(g -> new Named(name, g));
    }

    static double toGrams(double number, String unit, DisplayUnit displayUnit) {
        if (unit == null) {
            return Units.toGrams(number, displayUnit);
        }
        String u = unit.toLowerCase(Locale.ROOT);
        if (u.equals("kg") || u.equals("кг")) {
            return number * 1000;
        }
        if (u.equals("oz") || u.startsWith("ounce") || u.startsWith("унц")) {
            return Units.ouncesToGrams(number);
        }
        if (u.startsWith("lb") || u.startsWith("pound") || u.startsWith("фунт")) {
            return number * POUND_GRAMS;
        }
        return number;
    }
}
