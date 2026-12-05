package com.nutritrack.bot.food.model;

import java.util.ArrayList;
import java.util.List;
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

    /**
     * Expands an 8-digit UPC-E code (number system 0 or 1, six data digits, check digit) to its
     * 12-digit UPC-A form, e.g. {@code 04252614} → {@code 042100005264}. The check digit is kept;
     * empty if the input is not 8 digits with number system 0/1 or the check digit does not match.
     */
    public static Optional<String> expandUpcE(String upcE) {
        if (upcE == null || !upcE.matches("[01]\\d{7}")) {
            return Optional.empty();
        }
        char numberSystem = upcE.charAt(0);
        String d = upcE.substring(1, 7);
        char check = upcE.charAt(7);
        String body = switch (d.charAt(5)) {
            case '0', '1', '2' -> d.substring(0, 2) + d.charAt(5) + "0000" + d.substring(2, 5);
            case '3' -> d.substring(0, 3) + "00000" + d.substring(3, 5);
            case '4' -> d.substring(0, 4) + "00000" + d.charAt(4);
            default -> d.substring(0, 5) + "0000" + d.charAt(5);
        };
        String upcA = numberSystem + body + check;
        return hasValidCheckDigit(upcA) ? Optional.of(upcA) : Optional.empty();
    }

    /** GS1 mod-10 check digit (EAN-8, UPC-A, EAN-13, GTIN-14). */
    public static boolean hasValidCheckDigit(String digits) {
        if (digits == null || !digits.matches("\\d{8,14}")) {
            return false;
        }
        int sum = 0;
        int length = digits.length();
        for (int i = 0; i < length - 1; i++) {
            int digit = digits.charAt(i) - '0';
            // weights 3,1,3,1… from the digit left of the check digit
            sum += ((length - 1 - i) % 2 == 1) ? digit * 3 : digit;
        }
        return (10 - sum % 10) % 10 == digits.charAt(length - 1) - '0';
    }

    /**
     * Normalized GTINs a scanned or typed code may stand for, most likely first. 12-, 13- and 14-digit
     * codes have one; an 8-digit code is an EAN-8 and, when it is also a valid UPC-E (number system
     * 0/1), possibly the zero-suppressed form of a UPC-A, which is tried second.
     */
    public static List<String> candidates(String raw) {
        List<String> result = new ArrayList<>();
        normalize(raw).ifPresent(result::add);
        if (raw != null) {
            String digits = raw.strip().replace(" ", "").replace("-", "");
            if (digits.length() == 8) {
                expandUpcE(digits).flatMap(Gtin::normalize).filter(g -> !result.contains(g)).ifPresent(result::add);
            }
        }
        return result;
    }

    /**
     * The normalized GTIN of a decoded symbol: UPC-E is expanded to UPC-A; EAN-13, UPC-A and EAN-8
     * only lose their leading zeros.
     */
    public static Optional<String> fromScan(String text, boolean upcE) {
        if (upcE) {
            return expandUpcE(text).flatMap(Gtin::normalize);
        }
        return normalize(text);
    }

    /** Zero-padded 13-digit form for display (EAN-13 / UPC-A with a leading 0). */
    public static String toEan13(String normalized) {
        return normalized.length() >= 13 ? normalized : "0".repeat(13 - normalized.length()) + normalized;
    }
}
