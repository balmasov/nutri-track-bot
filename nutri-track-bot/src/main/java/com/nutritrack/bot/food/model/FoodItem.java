package com.nutritrack.bot.food.model;

/**
 * A food of the reference database ({@code nutri_bot.food}); {@link #per100()} is per 100 g, or per
 * 100 ml when {@link #basisUnit()} is {@code ml}.
 */
public record FoodItem(long id,
                       FoodSource source,
                       String sourceRef,
                       String name,
                       String brand,
                       PrepState state,
                       String cookingMethod,
                       String basisUnit,
                       Nutrients per100,
                       Integer energyNutrientId,
                       int confidence,
                       boolean generic) {
}
