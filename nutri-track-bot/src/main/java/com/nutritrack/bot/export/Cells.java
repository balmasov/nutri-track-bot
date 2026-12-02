package com.nutritrack.bot.export;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Text form of export cells and size estimates. */
final class Cells {

    private Cells() {
    }

    /** CSV text: empty for null, ISO dates, plain decimals without exponent or trailing zeros. */
    static String text(Object cell) {
        if (cell == null) {
            return "";
        }
        if (cell instanceof BigDecimal d) {
            return d.stripTrailingZeros().toPlainString();
        }
        if (cell instanceof Double || cell instanceof Float) {
            return BigDecimal.valueOf(((Number) cell).doubleValue()).stripTrailingZeros().toPlainString();
        }
        if (cell instanceof LocalDate date) {
            return date.toString();
        }
        return cell.toString();
    }

    static int utf8Length(String text) {
        int bytes = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < 0x80) {
                bytes++;
            } else if (c < 0x800) {
                bytes += 2;
            } else if (Character.isHighSurrogate(c)) {
                bytes += 4;
                i++;
            } else {
                bytes += 3;
            }
        }
        return bytes;
    }

    /** UTF-8 length after XML escaping (worst case: every special character as a 6-byte entity). */
    static int xmlLength(String text) {
        int extra = 0;
        for (int i = 0; i < text.length(); i++) {
            switch (text.charAt(i)) {
                case '&', '<', '>', '"', '\'' -> extra += 5;
                default -> {
                    // no escaping
                }
            }
        }
        return utf8Length(text) + extra;
    }

    /** Excel's maximum text length of a cell. */
    static final int XLSX_MAX_TEXT = 32_767;
}
