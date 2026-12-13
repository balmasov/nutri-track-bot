package com.nutritrack.app.ui.recipes

import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.recipe.RecipeIngredient
import com.nutritrack.shared.recipe.RecipeVersion
import com.nutritrack.shared.recipe.VersionStatus
import kotlin.time.Instant

/** Recipe values for the tests of the Recipes screens: "Buckwheat with chicken", 900 g raw, 1,800 g cooked. */
internal object RecipeFixtures {
    val created: Instant = Instant.parse("2026-12-05T10:50:00Z")
    val startedCooking: Instant = Instant.parse("2026-12-05T11:20:00Z")
    val cooked: Instant = Instant.parse("2026-12-05T22:30:00Z")

    val buckwheat = RecipeIngredient(1, 1, 101, 300.0, "Buckwheat groats, roasted, dry", PrepState.DRY, Nutrients(346.0, 11.7, 2.7, 75.0))
    val chicken = RecipeIngredient(2, 1, 102, 600.0, "Chicken, breast, raw", PrepState.RAW, Nutrients(120.0, 22.5, 2.6, 0.0))
    val water = RecipeIngredient(3, 1, 103, 900.0, "Water, tap", PrepState.UNKNOWN, Nutrients(0.0, 0.0, 0.0, 0.0))

    /** A food whose values are not known: its energy must not be counted as zero. */
    val spice = RecipeIngredient(4, 1, 104, 10.0, "Spice mix", PrepState.UNKNOWN, Nutrients(null, null, null, null))

    /** Energy and macros of 300 g buckwheat and 600 g chicken. */
    val totals = Nutrients(1758.0, 170.1, 23.7, 225.0)

    fun unfinished(status: VersionStatus, cookingAt: Instant? = startedCooking.takeIf { status == VersionStatus.COOKING }) = RecipeVersion(
        id = 1, recipeId = 1, recipeName = "Buckwheat with chicken", versionNo = 1, rawTotalGrams = null, cookedWeightGrams = null,
        cookwareId = null, grossWeightGrams = null, tareGrams = null, totals = null, per100Cooked = null, weightOnly = false,
        status = status, createdAt = created, cookingAt = cookingAt, readyAt = null,
    )

    fun ready(rawTotal: Double? = 900.0, cookedWeight: Double = 1800.0, weightOnly: Boolean = false) = RecipeVersion(
        id = 2, recipeId = 1, recipeName = "Buckwheat with chicken", versionNo = 1, rawTotalGrams = rawTotal, cookedWeightGrams = cookedWeight,
        cookwareId = 1, grossWeightGrams = cookedWeight + 1240.0, tareGrams = 1240.0,
        totals = totals.takeIf { !weightOnly }, per100Cooked = totals.scale(100.0 / cookedWeight).takeIf { !weightOnly },
        weightOnly = weightOnly, status = VersionStatus.READY, createdAt = created, cookingAt = startedCooking, readyAt = cooked,
    )
}
