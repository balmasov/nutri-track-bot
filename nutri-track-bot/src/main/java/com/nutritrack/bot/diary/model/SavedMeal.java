package com.nutritrack.bot.diary.model;

/** A saved meal with the number of its items. */
public record SavedMeal(long id, String name, int items) {
}
