package com.nutritrack.bot.barcode.label;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses the four numbers a user types from a US Nutrition Facts label.
 * <ul>
 *     <li>Four bare numbers in label order: Calories, Total Fat, Total Carbohydrate, Protein —
 *     {@code 230 8 37 3}, {@code 230, 8, 37, 3}, {@code 230/8/37/3}.</li>
 *     <li>Labelled values in any order: {@code 230 kcal fat 8 carbs 37 protein 3}, {@code p3 f8 c37 230},
 *     {@code 230 ккал б3 ж8 у37}; an unlabelled number is the calories.</li>
 * </ul>
 * Decimal commas are accepted. Returns empty unless all four values are present and non-negative.
 */
public final class LabelInput {

    /** Values as typed (per serving or per 100 g, whichever the user chose). */
    public record Values(double kcal, double fat, double carbs, double protein) {
    }

    private static final String NUMBER = "(\\d{1,4}(?:[.,]\\d{1,2})?)";
    private static final Pattern LABELLED = Pattern.compile(
            "(kcal|calories|cal|ккал|кал|калори[йия]|protein|prot|p|белк[иа]|белок|б|fat|f|total fat|жир[ыа]?|ж"
                    + "|carbs?|carbohydrates?|total carbohydrate|c|углевод[ыа]?|у)\\s*[:=]?\\s*" + NUMBER
                    + "|" + NUMBER + "\\s*(kcal|cal|ккал|кал|g|г)?",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern BARE = Pattern.compile("\\s*" + NUMBER + "(?:\\s*[,;/\\s]\\s*" + NUMBER + "){3}\\s*");

    private LabelInput() {
    }

    public static Optional<Values> parse(String text) {
        if (text == null || text.isBlank()) {
            return Optional.empty();
        }
        String input = text.strip().toLowerCase(Locale.ROOT);
        Matcher bare = BARE.matcher(input);
        if (bare.matches()) {
            List<Double> numbers = numbers(input);
            return numbers.size() == 4
                    ? Optional.of(new Values(numbers.get(0), numbers.get(1), numbers.get(2), numbers.get(3)))
                    : Optional.empty();
        }
        Double kcal = null;
        Double protein = null;
        Double fat = null;
        Double carbs = null;
        Matcher m = LABELLED.matcher(input);
        while (m.find()) {
            if (m.group(1) != null) {
                double value = number(m.group(2));
                String label = m.group(1);
                if (label.startsWith("k") || label.startsWith("cal") || label.startsWith("кал") || label.startsWith("кк")) {
                    kcal = value;
                } else if (label.startsWith("p") || label.startsWith("б")) {
                    protein = value;
                } else if (label.startsWith("f") || label.startsWith("total f") || label.startsWith("ж")) {
                    fat = value;
                } else {
                    carbs = value;
                }
            } else if (m.group(4) == null || !m.group(4).equals("g") && !m.group(4).equals("г")) {
                if (kcal != null) {
                    return Optional.empty(); // two unlabelled numbers: ambiguous
                }
                kcal = number(m.group(3));
            }
        }
        if (kcal == null || protein == null || fat == null || carbs == null) {
            return Optional.empty();
        }
        return Optional.of(new Values(kcal, fat, carbs, protein));
    }

    private static List<Double> numbers(String text) {
        List<Double> result = new ArrayList<>();
        Matcher m = Pattern.compile(NUMBER).matcher(text);
        while (m.find()) {
            result.add(number(m.group(1)));
        }
        return result;
    }

    private static double number(String text) {
        return Double.parseDouble(text.replace(',', '.'));
    }
}
