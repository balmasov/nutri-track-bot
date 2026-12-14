package com.nutritrack.shared.diary.model

import com.nutritrack.shared.food.model.Nutrients
import kotlinx.datetime.LocalDate
import kotlin.time.Instant

/**
 * A logged food with its nutrient snapshot. [grams] is null for a quick add; nutrient values are null when
 * unknown. [offCode]: an Open Food Facts product; [servings]: logged as label servings.
 */
data class DiaryEntry(
    val id: Long,
    val localDate: LocalDate,
    val meal: Meal,
    val foodId: Long?,
    val recipeVersionId: Long?,
    val savedMealId: Long?,
    val description: String,
    val grams: Double?,
    val kcal: Double?,
    val protein: Double?,
    val fat: Double?,
    val carbs: Double?,
    val source: String,
    val batchId: Long,
    val createdAt: Instant,
    val offCode: String? = null,
    val servings: Double? = null,
) {
    /** A food, product or recipe with an amount: can be logged again, saved in a meal. */
    val repeatable: Boolean get() = (foodId != null || recipeVersionId != null || offCode != null) && grams != null

    val quickAdd: Boolean get() = foodId == null && recipeVersionId == null && offCode == null
}

/**
 * An entry about to be logged (snapshot already computed). [offCode]: an Open Food Facts product (then [foodId]
 * is null); [servings]: logged as that many label servings.
 */
data class NewEntry(
    val meal: Meal,
    val foodId: Long?,
    val recipeVersionId: Long?,
    val savedMealId: Long?,
    val description: String,
    val grams: Double?,
    val nutrients: Nutrients,
    val source: String,
    val offCode: String? = null,
    val servings: Double? = null,
)

/**
 * A food or recipe logged before, for Recent/Frequent: the latest entry of it (what a repeat refers to) with the
 * last-used amount, and how often it was logged in the window. Exactly one of [foodId], [offCode] and
 * [recipeId] is set. [energyDense]: for lite mode.
 */
data class RepeatCandidate(
    val entryId: Long,
    val foodId: Long?,
    val recipeId: Long?,
    val description: String,
    val grams: Double,
    val count: Int,
    val offCode: String? = null,
    val energyDense: Boolean = false,
) {
    /** Identity of the item: the same food or product, or the same recipe whatever its version. */
    val key: String
        get() = when {
            foodId != null -> "f$foodId"
            offCode != null -> "o$offCode"
            else -> "r$recipeId"
        }
}

/** A saved meal with the number of its items. */
data class SavedMeal(val id: Long, val name: String, val items: Int)

/** What a deleted saved meal was, so that Undo brings it back as it was (also for the entries logged from it). */
data class DeletedSavedMeal(
    val meal: SavedMeal,
    val createdAt: Long,
    val items: List<SavedMealItem>,
    val entryIds: List<Long>,
)

/** A saved-meal item: a food, an Open Food Facts product or a recipe; servings when logged as label servings. */
data class SavedMealItem(
    val foodId: Long?,
    val recipeVersionId: Long?,
    val grams: Double,
    val offCode: String? = null,
    val servings: Double? = null,
)

/** Totals of one diary day; days without entries are absent from a range. */
data class DayTotal(
    val date: LocalDate,
    val entries: Int,
    val kcal: Double?,
    val protein: Double?,
    val fat: Double?,
    val carbs: Double?,
    val incomplete: Boolean,
)

/** Sum of entry snapshots. A value is null only if no entry has it; [incomplete] if some entries lack one. */
data class Totals(val kcal: Double?, val protein: Double?, val fat: Double?, val carbs: Double?, val incomplete: Boolean) {
    companion object {
        fun of(entries: Collection<DiaryEntry>): Totals {
            val kcal = Sum()
            val protein = Sum()
            val fat = Sum()
            val carbs = Sum()
            for (e in entries) {
                kcal.add(e.kcal)
                protein.add(e.protein)
                fat.add(e.fat)
                carbs.add(e.carbs)
            }
            val incomplete = kcal.missing || protein.missing || fat.missing || carbs.missing
            return Totals(kcal.value(), protein.value(), fat.value(), carbs.value(), incomplete && entries.isNotEmpty())
        }
    }

    private class Sum {
        private var total = 0.0
        private var any = false
        var missing = false
            private set

        fun add(value: Double?) {
            if (value == null) {
                missing = true
            } else {
                total += value
                any = true
            }
        }

        fun value(): Double? = if (any) total else null
    }
}
