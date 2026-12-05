package com.nutritrack.bot.food.model;

/**
 * An Open Food Facts product (ODbL, lower confidence). Values per 100 g (per 100 ml for drinks);
 * {@code servingQuantity} and {@code packageQuantity} (OFF {@code product_quantity}) in g or ml.
 */
public record OffProduct(String code,
                         String productName,
                         String brands,
                         Nutrients per100,
                         String servingSize,
                         Double servingQuantity,
                         String countriesTags,
                         Long lastModifiedT,
                         String origin,
                         Double packageQuantity) {
}
