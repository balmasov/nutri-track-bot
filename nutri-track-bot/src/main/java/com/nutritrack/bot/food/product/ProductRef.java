package com.nutritrack.bot.food.product;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * What a diary entry or draft card logs: a food of the {@code food} table (FDC, user products) or an
 * Open Food Facts product, which stays in {@code off_product} (ODbL, never copied into {@code food}).
 * Encoded in callback data as the food id ({@code 123}) or {@code o<code>} ({@code o41143051603}).
 */
public sealed interface ProductRef {

    String encode();

    record Food(long foodId) implements ProductRef {
        @Override
        public String encode() {
            return String.valueOf(foodId);
        }
    }

    record Off(String code) implements ProductRef {
        public Off {
            if (code == null || !OFF_CODE.matcher(code).matches()) {
                throw new IllegalArgumentException("Not a normalized barcode: " + code);
            }
        }

        @Override
        public String encode() {
            return "o" + code;
        }
    }

    Pattern OFF_CODE = Pattern.compile("[1-9]\\d{0,13}");

    static ProductRef food(long foodId) {
        return new Food(foodId);
    }

    static ProductRef off(String code) {
        return new Off(code);
    }

    static Optional<ProductRef> decode(String text) {
        if (text == null || text.isEmpty()) {
            return Optional.empty();
        }
        if (text.charAt(0) == 'o') {
            String code = text.substring(1);
            return OFF_CODE.matcher(code).matches() ? Optional.of(new Off(code)) : Optional.empty();
        }
        try {
            return Optional.of(new Food(Long.parseLong(text)));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }
}
