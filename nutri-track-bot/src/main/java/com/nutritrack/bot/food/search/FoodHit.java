package com.nutritrack.bot.food.search;

import com.nutritrack.bot.food.model.FoodItem;

/** A reference food found by a search, with its text-match bucket (higher is better). */
public record FoodHit(FoodItem food, int match) {

    /** Exact alias match. */
    public static final int ALIAS_EXACT = 5;
    /** All words match an alias. */
    public static final int ALIAS = 4;
    /** All words match the name and the name starts with the first word. */
    public static final int NAME_HEAD = 3;
    /** All words match the name. */
    public static final int NAME = 2;
    /** Similar spelling (trigram). */
    public static final int FUZZY = 1;
}
