package com.nutritrack.bot.food.model;

/**
 * Label serving of a branded food (or of a product a user added from its label). {@link #perServing()}
 * holds the label values; logging "1 serving" must use them instead of scaling the (rounding-inflated)
 * per-100 g values. {@link #packageSize()}: net contents in the food's basis unit, null when unknown.
 */
public record BrandedServing(Double servingSize, String servingUnit, String householdText, Nutrients perServing,
                             Double packageSize) {
}
