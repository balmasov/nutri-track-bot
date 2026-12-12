package com.nutritrack.shared.recipe

import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState

/** A pot or pan with its empty weight (tare) in grams. */
data class Cookware(val id: Long, val name: String, val tareGrams: Double)

/** A recipe; its numbers live in its versions. */
data class Recipe(val id: Long, val name: String, val archived: Boolean)

/** draft: ingredients being entered; cooking: waiting for the cooked weight; ready: immutable. */
enum class VersionStatus {
    DRAFT, COOKING, READY;

    val dbValue: String get() = name.lowercase()

    companion object {
        fun fromDb(value: String): VersionStatus = valueOf(value.uppercase())
    }
}

/** What a typed portion amount means: cooked grams, raw-equivalent grams (logged) or raw grams of a weight-only dish. */
enum class PortionMode { COOKED, RAW, RAW_ANSWER }

/** An ingredient of a version with the values of its food (per 100 g). */
data class RecipeIngredient(
    val id: Long,
    val versionId: Long,
    val foodId: Long,
    val grams: Double,
    val foodName: String,
    val state: PrepState,
    val per100: Nutrients,
)

/**
 * One cooking of a recipe. [totals] and [per100Cooked] are null for a weight-only version (and before it is ready);
 * single values inside them are null when unknown.
 */
data class RecipeVersion(
    val id: Long,
    val recipeId: Long,
    val recipeName: String,
    val versionNo: Int,
    val rawTotalGrams: Double?,
    val cookedWeightGrams: Double?,
    val cookwareId: Long?,
    val grossWeightGrams: Double?,
    val tareGrams: Double?,
    val totals: Nutrients?,
    val per100Cooked: Nutrients?,
    val weightOnly: Boolean,
    val status: VersionStatus,
) {
    val ready: Boolean get() = status == VersionStatus.READY

    /** Ready with calories: portions can be logged to the diary. */
    val loggable: Boolean get() = ready && !weightOnly && totals != null
}

/** A recipe with its latest ready version. */
data class ListedRecipe(val recipe: Recipe, val latest: RecipeVersion)

/** A measured yield (cooked ÷ raw) that a single-ingredient version saved for [foodId]. */
data class SavedYield(val foodId: Long, val factor: Double, val measuredAt: kotlin.time.Instant)
