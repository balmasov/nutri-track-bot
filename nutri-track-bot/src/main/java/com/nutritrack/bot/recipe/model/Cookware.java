package com.nutritrack.bot.recipe.model;

/** A pot or pan with its empty weight (tare) in grams. */
public record Cookware(long id, long userId, String name, double tareGrams) {
}
