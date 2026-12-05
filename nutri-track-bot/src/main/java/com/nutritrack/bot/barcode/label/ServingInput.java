package com.nutritrack.bot.barcode.label;

import com.nutritrack.bot.diary.model.Units;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses a label serving size: {@code 40 g}, {@code 1.4 oz}, {@code 240 ml}, {@code 8 fl oz}, or the
 * household text as printed ({@code 1/4 cup (40g)}, {@code 1 can (355 mL)}): the last weight or volume
 * in the text is used, ounces converted to grams and fluid ounces to millilitres. A bare number is grams.
 */
public final class ServingInput {

    /** Size in {@code unit} ({@code g} or {@code ml}); {@code text} is what the user typed. */
    public record Serving(double size, String unit, String text) {
    }

    private static final Pattern AMOUNT = Pattern.compile(
            "(\\d{1,4}(?:[.,]\\d{1,2})?)\\s*(fl\\.?\\s*oz|oz|ounces?|унц(?:ия|ии|ий)?|g|gr|grams?|г|гр|грамм(?:а|ов)?"
                    + "|ml|мл|milliliters?|millilitres?)(?![\\p{L}])",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern BARE = Pattern.compile("\\s*(\\d{1,4}(?:[.,]\\d{1,2})?)\\s*");

    private ServingInput() {
    }

    public static Optional<Serving> parse(String text) {
        if (text == null || text.isBlank()) {
            return Optional.empty();
        }
        String input = text.strip();
        Matcher bare = BARE.matcher(input);
        if (bare.matches()) {
            double grams = number(bare.group(1));
            return grams > 0 ? Optional.of(new Serving(grams, "g", input + " g")) : Optional.empty();
        }
        Matcher m = AMOUNT.matcher(input);
        Serving last = null;
        while (m.find()) {
            double value = number(m.group(1));
            String unit = m.group(2).toLowerCase(Locale.ROOT).replaceAll("[\\s.]", "");
            if (unit.startsWith("floz")) {
                last = new Serving(Units.fluidOuncesToMl(value), "ml", input);
            } else if (unit.equals("oz") || unit.startsWith("ounce") || unit.startsWith("унц")) {
                last = new Serving(Units.ouncesToGrams(value), "g", input);
            } else if (unit.equals("ml") || unit.equals("мл") || unit.startsWith("milli")) {
                last = new Serving(value, "ml", input);
            } else {
                last = new Serving(value, "g", input);
            }
        }
        return last == null || last.size() <= 0 || last.size() > 5000 ? Optional.empty()
                : Optional.of(new Serving(Math.round(last.size() * 10) / 10.0, last.unit(), last.text()));
    }

    private static double number(String text) {
        return Double.parseDouble(text.replace(',', '.'));
    }
}
