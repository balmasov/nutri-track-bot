package com.nutritrack.bot.food.model;

/**
 * Label serving of a branded food. {@link #perServing()} holds the label values; logging "1 serving"
 * must use them instead of scaling the (rounding-inflated) per-100 g values.
 */
public record BrandedServing(Double servingSize, String servingUnit, String householdText, Nutrients perServing) {
}
