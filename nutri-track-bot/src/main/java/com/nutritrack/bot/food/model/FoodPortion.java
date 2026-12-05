package com.nutritrack.bot.food.model;

/** A household measure of a food, e.g. "1 cup" = 158 g. */
public record FoodPortion(long id, String description, double gramWeight, boolean isDefault) {
}
