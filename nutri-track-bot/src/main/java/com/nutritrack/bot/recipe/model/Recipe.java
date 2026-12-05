package com.nutritrack.bot.recipe.model;

/** A user's recipe; its numbers live in its versions. */
public record Recipe(long id, long userId, String name, boolean archived) {
}
