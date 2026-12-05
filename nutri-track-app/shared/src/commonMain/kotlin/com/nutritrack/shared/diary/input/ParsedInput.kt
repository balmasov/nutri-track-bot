package com.nutritrack.shared.diary.input

/** Unit of an amount typed by the user. */
enum class AmountUnit {
    GRAM,
    OUNCE,
    ML,
    FLUID_OUNCE,

    /** A number of pieces/portions ("2 eggs", "banana 1"): multiplied by the food's default portion. */
    COUNT,

    /** No amount given: the user picks a portion. */
    NONE;

    val liquid: Boolean get() = this == ML || this == FLUID_OUNCE
}

/** Result of [DiaryInputParser]. */
sealed interface ParsedInput {
    /** `+350`: calories (and optionally macros) without a food. Missing macros are null. */
    data class QuickAdd(val kcal: Double, val protein: Double?, val fat: Double?, val carbs: Double?) : ParsedInput

    /**
     * A food name with an optional amount.
     *
     * @param query  the food words as typed (state words such as "cooked"/"варёная" are kept for the search)
     * @param amount the number typed, null when [unit] is [AmountUnit.NONE]
     */
    data class FoodRequest(val query: String, val amount: Double?, val unit: AmountUnit) : ParsedInput {
        companion object {
            fun withoutAmount(query: String) = FoodRequest(query, null, AmountUnit.NONE)
        }
    }
}
