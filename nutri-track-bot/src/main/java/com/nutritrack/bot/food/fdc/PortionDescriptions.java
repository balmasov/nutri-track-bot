package com.nutritrack.bot.food.fdc;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Builds a household measure text from an FDC food_portion row:
 * FNDDS keeps it in {@code portion_description} ("1 cup"; {@code modifier} is a numeric portion code),
 * SR Legacy in {@code amount} + {@code modifier} ("1" + "cup, chopped"), Foundation in
 * {@code amount} + measure unit + {@code modifier} ("1.0" cup "drained").
 */
public final class PortionDescriptions {

    private static final String UNDETERMINED = "undetermined";

    private PortionDescriptions() {
    }

    /** @return the description, or {@code null} if the row says nothing beyond a number */
    public static String describe(String amount, String unitName, String portionDescription, String modifier) {
        if (notBlank(portionDescription)) {
            return portionDescription.strip();
        }
        List<String> parts = new ArrayList<>();
        if (notBlank(amount)) {
            parts.add(formatAmount(amount.strip()));
        }
        boolean hasWords = false;
        if (notBlank(unitName) && !UNDETERMINED.equalsIgnoreCase(unitName.strip())) {
            parts.add(unitName.strip());
            hasWords = true;
        }
        if (notBlank(modifier) && !modifier.strip().chars().allMatch(Character::isDigit)) {
            parts.add(modifier.strip());
            hasWords = true;
        }
        return hasWords ? String.join(" ", parts) : null;
    }

    private static String formatAmount(String amount) {
        try {
            return new BigDecimal(amount).stripTrailingZeros().toPlainString();
        } catch (NumberFormatException e) {
            return amount;
        }
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
