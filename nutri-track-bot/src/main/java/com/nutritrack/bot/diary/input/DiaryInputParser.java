package com.nutritrack.bot.diary.input;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic parser of what a user types to log food (no AI). Examples:
 * {@code oatmeal 60}, {@code oatmeal 60g}, {@code овсянка 60 г}, {@code chicken breast 5 oz}, {@code 150 g rice},
 * {@code 2 eggs}, {@code banana 1}, {@code milk 250 ml}, {@code +350}, {@code +350 p20 f10 c30}.
 * <p>
 * A number without a unit is a count of portions when it is at most {@value #MAX_COUNT} ("2 eggs",
 * "banana 1"), otherwise grams ("oatmeal 60").
 */
public final class DiaryInputParser {

    static final double MAX_COUNT = 10;

    private static final String NUMBER = "(\\d{1,5}(?:[.,]\\d{1,2})?)";
    private static final String UNIT = "(fl\\.?\\s?oz|oz|ounces?|унц(?:ия|ии|ий)?|g|gr|grams?|gramm?e?s?|г|гр|грамм(?:а|ов)?"
            + "|ml|мл|milliliters?|millilitres?|миллилитр(?:а|ов)?|pcs?|pieces?|шт|штук[аи]?)";

    private static final Pattern QUICK_ADD = Pattern.compile(
            "\\+\\s*" + NUMBER + "\\s*(?:kcal|cal|ккал|кал)?((?:\\s*[pfcбжу]\\s*\\d{1,4}(?:[.,]\\d{1,2})?)*)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern MACRO = Pattern.compile("([pfcбжу])\\s*(\\d{1,4}(?:[.,]\\d{1,2})?)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern AMOUNT_LAST = Pattern.compile(
            "(.*?\\p{L}.*?)[\\s,:\\-–—]*\\s" + NUMBER + "\\s*" + UNIT + "?\\.?",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern AMOUNT_LAST_GLUED = Pattern.compile(
            "(.*?\\p{L}.*?)\\s+" + NUMBER + UNIT + "\\.?",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern AMOUNT_FIRST = Pattern.compile(
            NUMBER + "\\s*" + UNIT + "?\\.?\\s+(?:of\\s+)?(.*\\p{L}.*)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern HAS_LETTER = Pattern.compile("\\p{L}");

    private DiaryInputParser() {
    }

    public static Optional<ParsedInput> parse(String text) {
        if (text == null) {
            return Optional.empty();
        }
        String input = text.strip().replaceAll("\\s+", " ");
        if (input.isEmpty() || input.startsWith("/")) {
            return Optional.empty();
        }
        Matcher quick = QUICK_ADD.matcher(input);
        if (quick.matches()) {
            return quickAdd(quick);
        }
        for (Pattern last : new Pattern[]{AMOUNT_LAST_GLUED, AMOUNT_LAST}) {
            Matcher m = last.matcher(input);
            if (m.matches()) {
                return food(m.group(1), m.group(2), m.group(3));
            }
        }
        Matcher first = AMOUNT_FIRST.matcher(input);
        if (first.matches()) {
            return food(first.group(3), first.group(1), first.group(2));
        }
        if (!HAS_LETTER.matcher(input).find()) {
            return Optional.empty();
        }
        return Optional.of(ParsedInput.FoodRequest.withoutAmount(cleanName(input)));
    }

    private static Optional<ParsedInput> quickAdd(Matcher quick) {
        double kcal = number(quick.group(1));
        if (kcal <= 0) {
            return Optional.empty();
        }
        Double protein = null;
        Double fat = null;
        Double carbs = null;
        Matcher macro = MACRO.matcher(quick.group(2) == null ? "" : quick.group(2));
        while (macro.find()) {
            double value = number(macro.group(2));
            switch (macro.group(1).toLowerCase(Locale.ROOT)) {
                case "p", "б" -> protein = value;
                case "f", "ж" -> fat = value;
                default -> carbs = value;
            }
        }
        return Optional.of(new ParsedInput.QuickAdd(kcal, protein, fat, carbs));
    }

    private static Optional<ParsedInput> food(String name, String number, String unitText) {
        String query = cleanName(name);
        if (query.isEmpty() || !HAS_LETTER.matcher(query).find()) {
            return Optional.empty();
        }
        double amount = number(number);
        if (amount <= 0) {
            return Optional.of(ParsedInput.FoodRequest.withoutAmount(query));
        }
        AmountUnit unit = unit(unitText, amount);
        return Optional.of(new ParsedInput.FoodRequest(query, amount, unit));
    }

    static AmountUnit unit(String unitText, double amount) {
        if (unitText == null || unitText.isEmpty()) {
            return amount <= MAX_COUNT ? AmountUnit.COUNT : AmountUnit.GRAM;
        }
        String u = unitText.toLowerCase(Locale.ROOT).replace(" ", "").replace(".", "");
        if (u.startsWith("floz")) {
            return AmountUnit.FLUID_OUNCE;
        }
        if (u.equals("oz") || u.startsWith("ounce") || u.startsWith("унц")) {
            return AmountUnit.OUNCE;
        }
        if (u.equals("ml") || u.equals("мл") || u.startsWith("milli") || u.startsWith("миллилитр")) {
            return AmountUnit.ML;
        }
        if (u.startsWith("pc") || u.startsWith("piece") || u.startsWith("шт")) {
            return AmountUnit.COUNT;
        }
        return AmountUnit.GRAM;
    }

    private static String cleanName(String name) {
        return name.strip().replaceAll("^[\\s,:\\-–—]+|[\\s,:\\-–—.]+$", "").strip();
    }

    private static double number(String text) {
        return Double.parseDouble(text.replace(',', '.'));
    }
}
