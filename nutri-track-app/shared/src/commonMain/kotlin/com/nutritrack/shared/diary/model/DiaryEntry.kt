package com.nutritrack.shared.diary.model

import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.food.rawcooked.WeighedAs
import com.nutritrack.shared.food.rawcooked.YieldFactor
import kotlinx.datetime.LocalDate
import kotlin.time.Instant

/**
 * A logged food with its nutrient snapshot. [grams] is null for a quick add; nutrient values are null when
 * unknown. [offCode]: an Open Food Facts product; [servings]: logged as label servings. [amountUnit]: the unit of
 * [grams], `ml` for a product measured by volume (60 ml of syrup is 60, not a weight); `g` otherwise.
 * [uid]: the entry's name on every phone (a UUID), for a change that comes from another phone. [author]: null when
 * the user made or last changed the entry, else the device id of the contact who did. [edited]: kcal and macros
 * were typed by hand over the food's values. [addedBy]: the device id of the coach who made the entry in this diary
 * (S5-03 part 4); null: the user made it. It never changes.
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
    val weighed: Weighed? = null,
    val amountUnit: String = Units.G,
    val uid: String = "",
    val author: String? = null,
    val edited: Boolean = false,
    /** The name shared by the entries one action wrote in one go (a template applied, a copy); null otherwise. */
    val batchUid: String? = null,
    val addedBy: String? = null,
) {
    /** The amount is a volume (millilitres): its weight is unknown. */
    val volume: Boolean get() = amountUnit == Units.ML

    val nutrients: Nutrients get() = Nutrients(kcal, protein, fat, carbs)

    /** Everything that can be written of it again, as it is: what an edit is compared with, and what Undo puts back. */
    fun asNew() = NewEntry(meal, foodId, recipeVersionId, savedMealId, description, grams, nutrients, source, offCode,
        servings, weighed, amountUnit, edited, uid, author, addedBy)

    /** A food, product or recipe with an amount: can be logged again, saved in a meal. */
    val repeatable: Boolean get() = (foodId != null || recipeVersionId != null || offCode != null) && grams != null

    val quickAdd: Boolean get() = foodId == null && recipeVersionId == null && offCode == null
}

/**
 * An entry about to be logged (snapshot already computed). [offCode]: an Open Food Facts product (then [foodId]
 * is null); [servings]: logged as that many label servings; [amountUnit]: `g` or `ml` (the product's basis unit).
 * [edited]: the values were typed by hand. [uid]: given by whoever made the entry on another phone; null: a new one.
 * [author]: that contact's device id; null: the user. [addedBy]: the coach who makes the entry (read only when it
 * is inserted; an edit never changes who made an entry).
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
    val weighed: Weighed? = null,
    val amountUnit: String = Units.G,
    val edited: Boolean = false,
    val uid: String? = null,
    val author: String? = null,
    val addedBy: String? = null,
)

/**
 * How a food logged by its dry/raw or cooked weight was weighed (UX foundation 3.3): the entry's grams are in
 * [state]; [otherGrams] is the same amount in the other state; [factor] (cooked / raw weight) and its [source] are
 * the ones used when it was logged or last edited. The entry's snapshot is the raw food's values for the raw grams.
 *
 * @param state RAW, DRY (the uncooked side of grains, pasta and legumes) or COOKED
 */
data class Weighed(val state: PrepState, val otherGrams: Double, val factor: Double, val source: YieldFactor.Source) {
    init {
        require(state == PrepState.RAW || state == PrepState.DRY || state == PrepState.COOKED) { "Not a weighed state: $state" }
    }

    val cooked: Boolean get() = state == PrepState.COOKED

    /** The switch position of the amount sheet. */
    val weighedAs: WeighedAs get() = if (cooked) WeighedAs.COOKED else WeighedAs.RAW

    /** The raw (uncooked) grams of an entry of [grams] in [state]. */
    fun rawGrams(grams: Double): Double = if (cooked) otherGrams else grams

    companion object {
        fun sourceDbValue(source: YieldFactor.Source): String = source.name.lowercase()

        /** From the entry's columns; null for an ordinary entry or an unknown value (a newer app's). */
        fun fromDb(state: String?, otherGrams: Double?, factor: Double?, source: String?): Weighed? {
            if (state == null || otherGrams == null || factor == null || factor <= 0 || source == null) return null
            val s = PrepState.fromDb(state).takeIf { it == PrepState.RAW || it == PrepState.DRY || it == PrepState.COOKED } ?: return null
            val src = YieldFactor.Source.entries.firstOrNull { it.name.lowercase() == source } ?: return null
            return Weighed(s, otherGrams, factor, src)
        }
    }
}

/**
 * A food or recipe logged before, for Recent/Frequent: the latest entry of it (what a repeat refers to) with the
 * last-used amount, and how often it was logged in the window. Exactly one of [foodId], [offCode] and
 * [recipeId] is set. [energyDense]: for lite mode. [servings], [weighedState] and [amountUnit]: how that entry was
 * logged (label servings; the dry/raw or cooked weight; g or ml), so that opening it again opens on the same.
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
    val servings: Double? = null,
    val weighedState: PrepState? = null,
    val amountUnit: String = Units.G,
) {
    /** The amount is a volume (millilitres): its weight is unknown. */
    val volume: Boolean get() = amountUnit == Units.ML

    /** The "I weighed it" position of that entry; null when it was not logged by dry/raw or cooked weight. */
    val weighedAs: WeighedAs? get() = weighedState?.let { if (it == PrepState.COOKED) WeighedAs.COOKED else WeighedAs.RAW }

    /** Identity of the item: the same food or product, or the same recipe whatever its version. */
    val key: String
        get() = when {
            foodId != null -> "f$foodId"
            offCode != null -> "o$offCode"
            else -> "r$recipeId"
        }
}

/** An amount logged before: [grams] in [amountUnit] (`g` or `ml`), [servings] when logged as label servings. */
data class LastAmount(val grams: Double, val servings: Double?, val amountUnit: String = Units.G)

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
