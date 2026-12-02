package com.nutritrack.bot.food.fdc;

import com.nutritrack.bot.diary.model.Units;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses FDC {@code branded_food.package_weight} ("15 OZ/425 g", "425 GRM", "6 ONZ", "12 FOZ",
 * "2 x 355 ml") into the food's basis unit: grams for foods per 100 g, millilitres for foods per 100 ml.
 * A metric amount in the right dimension wins over a US one ("15 OZ/425 g" → 425 g). Anything else
 * (counts, "1 EA", a volume for a food per 100 g) gives {@code null}: the package size is unknown.
 */
public final class PackageSize {

    static final double GRAMS_PER_POUND = 453.59237;

    private static final Pattern AMOUNT = Pattern.compile(
            "(?:(\\d{1,3})\\s*[x×]\\s*)?(\\d+(?:[.,]\\d+)?)\\s*(fl\\.?\\s*oz|foz|floz|oz|onz|ounces?|lbs?|lbr|pounds?"
                    + "|kgm?|kilograms?|grams?|grm|gm|gr|g|mlt|ml|millilit(?:er|re)s?|ltr|lit(?:er|re)s?|l)\\b",
            Pattern.CASE_INSENSITIVE);

    private PackageSize() {
    }

    /** @param basisUnit {@code g} or {@code ml} */
    public static Double parse(String text, String basisUnit) {
        if (text == null || text.isBlank()) {
            return null;
        }
        boolean liquid = "ml".equals(basisUnit);
        Double metric = null;
        Double us = null;
        Matcher m = AMOUNT.matcher(text);
        while (m.find()) {
            double count = m.group(1) == null ? 1 : Double.parseDouble(m.group(1));
            double value = count * Double.parseDouble(m.group(2).replace(',', '.'));
            String unit = m.group(3).toLowerCase(Locale.ROOT).replaceAll("[\\s.]", "");
            Amount amount = convert(value, unit, liquid);
            if (amount == null) {
                continue;
            }
            if (amount.metric() && metric == null) {
                metric = amount.value();
            } else if (!amount.metric() && us == null) {
                us = amount.value();
            }
        }
        Double result = metric != null ? metric : us;
        return result == null || result <= 0 || result > 100_000 ? null : Math.round(result * 10) / 10.0;
    }

    private record Amount(double value, boolean metric) {
    }

    private static Amount convert(double value, String unit, boolean liquid) {
        if (liquid) {
            return switch (unit) {
                case "ml", "mlt", "milliliter", "milliliters", "millilitre", "millilitres" -> new Amount(value, true);
                case "l", "ltr", "liter", "liters", "litre", "litres" -> new Amount(value * 1000, true);
                // drinks labelled "20 OZ" mean fluid ounces
                case "floz", "foz", "oz", "onz", "ounce", "ounces" -> new Amount(Units.fluidOuncesToMl(value), false);
                default -> null;
            };
        }
        return switch (unit) {
            case "g", "gr", "gm", "grm", "gram", "grams" -> new Amount(value, true);
            case "kg", "kgm", "kilogram", "kilograms" -> new Amount(value * 1000, true);
            case "oz", "onz", "ounce", "ounces" -> new Amount(Units.ouncesToGrams(value), false);
            case "lb", "lbs", "lbr", "pound", "pounds" -> new Amount(value * GRAMS_PER_POUND, false);
            default -> null;
        };
    }
}
