package com.nutritrack.bot.food.model;

/** An Open Food Facts product (ODbL, lower confidence). Values per 100 g. */
public record OffProduct(String code,
                         String productName,
                         String brands,
                         Nutrients per100,
                         String servingSize,
                         Double servingQuantity,
                         String countriesTags,
                         Long lastModifiedT,
                         String origin) {
}
