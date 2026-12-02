package com.nutritrack.bot.diary.model;

/**
 * A food the user logged before, for Recent/Frequent: the latest entry of that food (its id is what a
 * repeat button refers to) with the last-used amount, and how often it was logged in the window.
 */
public record RepeatCandidate(long entryId, long foodId, String description, double grams, int count) {
}
