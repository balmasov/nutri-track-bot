package com.nutritrack.bot.food.model;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * GTIN normalization. Barcodes are stored without leading zeros, which makes the GTIN-8/12/13/14
 * representations of one product equal: UPC-A {@code 012345678905} = EAN-13 {@code 0012345678905}
 * = GTIN-14 {@code 00012345678905} = {@code 12345678905}.
 */
public final class Gtin {

    /** What a user may send as a barcode: 8 (EAN-8/UPC-E), 12 (UPC-A) or 13 (EAN-13) digits. */
    private static final Pattern BARCODE_MESSAGE = Pattern.compile("\\d{8}|\\d{12}|\\d{13}");
    private static final Pattern DIGITS = Pattern.compile("\\d{1,14}");

    private Gtin() {
    }

    /**
     * @return the digits without leading zeros, or empty if {@code raw} is not a 1–14 digit code
     * (spaces and dashes are ignored) or consists of zeros only.
     */
    public static Optional<String> normalize(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String digits = raw.strip().replace(" ", "").replace("-", "");
        if (!DIGITS.matcher(digits).matches()) {
            return Optional.empty();
        }
        int start = 0;
        while (start < digits.length() && digits.charAt(start) == '0') {
            start++;
        }
        return start == digits.length() ? Optional.empty() : Optional.of(digits.substring(start));
    }

    /** True for a chat message that is a bare 8-, 12- or 13-digit number. */
    public static boolean looksLikeBarcode(String message) {
        return message != null && BARCODE_MESSAGE.matcher(message.strip()).matches();
    }

    /** Zero-padded 13-digit form for display (EAN-13 / UPC-A with a leading 0). */
    public static String toEan13(String normalized) {
        return normalized.length() >= 13 ? normalized : "0".repeat(13 - normalized.length()) + normalized;
    }
}
