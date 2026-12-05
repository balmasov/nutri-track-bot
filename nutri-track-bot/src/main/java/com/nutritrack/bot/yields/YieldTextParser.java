package com.nutritrack.bot.yields;

import com.nutritrack.bot.food.model.PrepState;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic parser of raw ↔ cooked questions (no AI):
 * <ul>
 *     <li>conversion: {@code 70 g dry rice → cooked}, {@code 70g buckwheat -> cooked}, {@code 200 g cooked rice to dry},
 *     {@code рис 200 варёный в сухой}, {@code гречка 70 г в готовую};</li>
 *     <li>own factor: {@code my rice ×2.8}, {@code my rice x 2.8}, {@code мой рис х2,8}, {@code rice ×2.8}.</li>
 * </ul>
 * The target state word decides the direction (to cooked = from the uncooked side, and vice versa); a state word
 * in the food part only helps the search. Anything else is not a yield request (empty), so ordinary logging
 * ("рис 200 в масле") is unaffected.
 */
public final class YieldTextParser {

    private static final String NUMBER = "(\\d{1,5}(?:[.,]\\d{1,3})?)";
    private static final Pattern CONVERT = Pattern.compile(
            "(.+?)(?:\\s*(?:→|->|=>)\\s*|\\s+(?:to|into|в|во)\\s+)(\\p{L}+)\\s*[?.!]?",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern AMOUNT = Pattern.compile(
            "(?<![\\p{L}\\d.,])" + NUMBER + "\\s*(g|gr|grams?|г|гр|грамм(?:а|ов)?|oz|ounces?|унц(?:ия|ии|ий)?)?\\.?(?![\\p{L}\\d])",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern MY_FACTOR = Pattern.compile(
            "(?:my|мой|моя|моё|мое|мои)\\s+(.*?\\p{L}.*?)\\s*[×xх*]\\s*" + NUMBER,
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern TIMES_FACTOR = Pattern.compile("(.*?\\p{L}.*?)\\s*×\\s*" + NUMBER,
            Pattern.UNICODE_CASE);
    private static final Pattern HAS_LETTER = Pattern.compile("\\p{L}");

    private YieldTextParser() {
    }

    public static Optional<YieldRequest> parse(String text) {
        if (text == null) {
            return Optional.empty();
        }
        String input = text.strip().replaceAll("\\s+", " ");
        if (input.isEmpty() || input.startsWith("/")) {
            return Optional.empty();
        }
        for (Pattern factor : new Pattern[]{MY_FACTOR, TIMES_FACTOR}) {
            Matcher m = factor.matcher(input);
            if (m.matches()) {
                return Optional.of(new YieldRequest.SetFactor(clean(m.group(1)), number(m.group(2))));
            }
        }
        Matcher m = CONVERT.matcher(input);
        if (!m.matches()) {
            return Optional.empty();
        }
        PrepState to = targetState(m.group(2));
        if (to == null) {
            return Optional.empty();
        }
        String left = m.group(1);
        Matcher amount = AMOUNT.matcher(left);
        if (!amount.find()) {
            return Optional.empty();
        }
        double value = number(amount.group(1));
        String unit = amount.group(2) == null ? null : amount.group(2).toLowerCase(Locale.ROOT);
        String query = clean(left.substring(0, amount.start()) + " " + left.substring(amount.end()));
        if (value <= 0 || !HAS_LETTER.matcher(query).find()) {
            return Optional.empty();
        }
        Boolean ounces = unit == null ? null : unit.startsWith("o") || unit.startsWith("унц");
        PrepState from = to == PrepState.COOKED ? PrepState.RAW : PrepState.COOKED;
        return Optional.of(new YieldRequest.Convert(query, value, ounces, from, to));
    }

    /** COOKED for "cooked"/"варёный"/"готовый"…, RAW for "raw"/"dry"/"сухой"/"сырой"…, else null. */
    static PrepState targetState(String word) {
        String w = word.toLowerCase(Locale.ROOT).replace('ё', 'е');
        if (w.startsWith("raw") || w.startsWith("uncooked") || w.startsWith("dry") || w.startsWith("сыр")
                || w.startsWith("сух")) {
            return PrepState.RAW;
        }
        if (w.startsWith("cooked") || w.startsWith("boiled") || w.startsWith("вар") || w.startsWith("отвар")
                || w.startsWith("готов") || w.startsWith("приготов")) {
            return PrepState.COOKED;
        }
        return null;
    }

    private static String clean(String name) {
        return name.strip().replaceAll("\\s+", " ").replaceAll("^[\\s,:\\-–—]+|[\\s,:\\-–—.]+$", "").strip();
    }

    private static double number(String text) {
        return Double.parseDouble(text.replace(',', '.'));
    }
}
