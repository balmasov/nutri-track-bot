package com.nutritrack.bot.barcode;

/**
 * Dialog context of the barcode flows ({@code barcode_pending}): the product whose amount is being typed
 * ({@code productRef}), or the product being added from its label (gtin, name, serving, basis, values).
 */
public record BarcodePending(String gtin, String productRef, String name, Double servingSize, String servingUnit,
                             String servingText, Basis basis, Double kcal, Double protein, Double fat, Double carbs) {

    /** What the typed label values are per. */
    public enum Basis {
        /** Per serving, as on the US Nutrition Facts label (default). */
        SERVING("serving"),
        /** Per 100 g (or 100 ml). */
        PER_100("100");

        private final String code;

        Basis(String code) {
            this.code = code;
        }

        public String code() {
            return code;
        }

        public static Basis fromCode(String code) {
            return PER_100.code.equals(code) ? PER_100 : SERVING;
        }
    }

    public boolean hasValues() {
        return kcal != null && protein != null && fat != null && carbs != null;
    }
}
