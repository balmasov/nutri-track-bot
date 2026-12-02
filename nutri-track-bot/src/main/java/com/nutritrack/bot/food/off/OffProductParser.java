package com.nutritrack.bot.food.off;

import com.fasterxml.jackson.databind.JsonNode;
import com.nutritrack.bot.food.model.Gtin;
import com.nutritrack.bot.food.model.Nutrients;
import com.nutritrack.bot.food.model.OffProduct;
import com.nutritrack.bot.food.model.Plausibility;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Maps an OFF product (dump line or API {@code product} object) to {@link OffProduct}. Uses the
 * documented {@code nutriments.*_100g} fields; energy from {@code energy-kcal_100g}, else converted
 * from {@code energy-kj_100g} (kJ / 4.184). Products without a barcode or energy, and physically
 * impossible ones (more than 900 kcal or more than 105 g of macros per 100 g), are rejected.
 * {@code sodium_100g} is in grams and stored in mg. {@code product_quantity} (g/ml) is the package size.
 */
public final class OffProductParser {

    public static final String US_TAG = "en:united-states";

    private static final double KJ_PER_KCAL = 4.184;

    private OffProductParser() {
    }

    public static Optional<OffProduct> parse(JsonNode product, String origin) {
        if (product == null || !product.isObject()) {
            return Optional.empty();
        }
        Optional<String> code = Gtin.normalize(text(product, "code"));
        JsonNode nutriments = product.path("nutriments");
        Double kcal = number(nutriments, "energy-kcal_100g");
        if (kcal == null) {
            Double kj = number(nutriments, "energy-kj_100g");
            kcal = kj == null ? null : kj / KJ_PER_KCAL;
        }
        if (code.isEmpty() || kcal == null) {
            return Optional.empty();
        }
        Double sodiumG = number(nutriments, "sodium_100g");
        Nutrients per100 = new Nutrients(kcal, number(nutriments, "proteins_100g"), number(nutriments, "fat_100g"),
                number(nutriments, "carbohydrates_100g"), number(nutriments, "fiber_100g"),
                number(nutriments, "sugars_100g"), sodiumG == null ? null : sodiumG * 1000.0);
        if (!Plausibility.plausible(per100)) {
            return Optional.empty(); // e.g. per-serving values typed in as per 100 g
        }
        String name = text(product, "product_name_en");
        if (name == null) {
            name = text(product, "product_name");
        }
        List<String> countries = new ArrayList<>();
        product.path("countries_tags").forEach(tag -> countries.add(tag.asText()));
        JsonNode modified = product.get("last_modified_t");
        return Optional.of(new OffProduct(code.get(), name, text(product, "brands"), per100,
                text(product, "serving_size"), number(product, "serving_quantity"),
                countries.isEmpty() ? null : String.join(",", countries),
                modified != null && modified.canConvertToLong() ? modified.asLong() : null, origin,
                packageQuantity(product)));
    }

    /** {@code product_quantity} when it is a weight or volume in g/ml (the unit defaults to g). */
    static Double packageQuantity(JsonNode product) {
        Double quantity = number(product, "product_quantity");
        String unit = text(product, "product_quantity_unit");
        if (quantity == null || quantity <= 0 || quantity > 100_000) {
            return null;
        }
        return unit == null || unit.equalsIgnoreCase("g") || unit.equalsIgnoreCase("ml") ? quantity : null;
    }

    public static boolean soldInUs(OffProduct product) {
        return product.countriesTags() != null && product.countriesTags().contains(US_TAG);
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        String text = value.asText();
        return text.isBlank() ? null : text.strip();
    }

    private static Double number(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        double result;
        if (value.isNumber()) {
            result = value.asDouble();
        } else {
            try {
                String text = value.asText().strip();
                if (text.isEmpty()) {
                    return null;
                }
                result = Double.parseDouble(text);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return Double.isFinite(result) ? result : null;
    }
}
