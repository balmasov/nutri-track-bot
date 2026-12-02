package com.nutritrack.bot.diary.input;

/** Result of {@link DiaryInputParser}. */
public sealed interface ParsedInput {

    /** {@code +350}: calories (and optionally macros) without a food. Missing macros are null. */
    record QuickAdd(double kcal, Double protein, Double fat, Double carbs) implements ParsedInput {
    }

    /**
     * A food name with an optional amount.
     *
     * @param query  the food words as typed (state words such as "cooked"/"варёная" are kept for the search)
     * @param amount the number typed, null when {@code unit} is {@link AmountUnit#NONE}
     */
    record FoodRequest(String query, Double amount, AmountUnit unit) implements ParsedInput {

        public static FoodRequest withoutAmount(String query) {
            return new FoodRequest(query, null, AmountUnit.NONE);
        }
    }
}
