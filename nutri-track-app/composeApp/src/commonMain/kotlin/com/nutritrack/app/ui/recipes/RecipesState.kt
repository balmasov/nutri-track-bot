package com.nutritrack.app.ui.recipes

import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.recipe.Cookware
import com.nutritrack.shared.recipe.ListedRecipe
import com.nutritrack.shared.recipe.RecipeMath
import com.nutritrack.shared.recipe.RecipeService
import com.nutritrack.shared.recipe.RecipeVersion
import com.nutritrack.shared.recipe.VersionStatus
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** The screens of the recipe builder, in the order a recipe goes through them. */
enum class BuilderStep {
    INGREDIENTS, RAW_WEIGHT, POT, COOKED_WEIGHT;

    companion object {
        /**
         * After "Start cooking": a recipe with ingredients goes on to the pot; one without them is weight-only and
         * needs its raw weight first. Null: there is no unfinished version any more.
         */
        fun afterIngredients(next: RecipeService.Next?): BuilderStep? = when (next) {
            RecipeService.Next.RAW_WEIGHT -> RAW_WEIGHT
            RecipeService.Next.COOKWARE -> POT
            null -> null
        }

        /** Where an unfinished version is taken up again: its cooked weight while it cooks, else its ingredients. */
        fun resume(status: VersionStatus): BuilderStep = if (status == VersionStatus.COOKING) COOKED_WEIGHT else INGREDIENTS

        /**
         * After "Cook again": the new version is cooking already and no screen opens (null); a weight-only recipe
         * has nothing to copy and asks for the raw weight of this pot.
         */
        fun afterCookAgain(version: RecipeVersion): BuilderStep? = if (version.status == VersionStatus.COOKING) null else RAW_WEIGHT
    }
}

/**
 * The one unfinished version: pinned on top of the Recipes list, and the Diary's banner while it cooks.
 *
 * @param since since when it waits for its cooked weight, in the user's time zone; null for a draft
 */
internal data class UnfinishedRecipe(
    val versionId: Long,
    val recipeId: Long,
    val name: String,
    val status: VersionStatus,
    val since: LocalDateTime?,
    val ingredientCount: Int,
) {
    val cooking: Boolean get() = status == VersionStatus.COOKING

    /** What its button opens: the cooked weight while it cooks ("Enter weight"), the ingredients of a draft ("Continue"). */
    val resumeAt: BuilderStep get() = BuilderStep.resume(status)

    /** While it cooks its amounts can still be changed. A weight-only cooking has none. */
    val amountsEditable: Boolean get() = cooking && ingredientCount > 0

    companion object {
        fun of(version: RecipeVersion, ingredientCount: Int, zone: TimeZone): UnfinishedRecipe = UnfinishedRecipe(
            versionId = version.id,
            recipeId = version.recipeId,
            name = version.recipeName,
            status = version.status,
            since = version.cookingSince?.toLocalDateTime(zone),
            ingredientCount = ingredientCount,
        )
    }
}

/**
 * A recipe in the list, with the numbers of its latest cooking.
 *
 * @param kcalPer100 per 100 g cooked; null when unknown, and for a weight-only recipe
 * @param yieldFactor cooked ÷ raw of the latest cooking, shown for a weight-only recipe instead of calories
 */
internal data class RecipeRow(
    val recipeId: Long,
    val name: String,
    val kcalPer100: Double?,
    val cookedOn: LocalDate?,
    val weightOnly: Boolean,
    val yieldFactor: Double?,
    val latest: RecipeVersion,
) {
    /** "Log portion" is there only for a recipe with calories. */
    val loggable: Boolean get() = latest.loggable

    companion object {
        fun of(listed: ListedRecipe, zone: TimeZone): RecipeRow {
            val v = listed.latest
            return RecipeRow(
                recipeId = listed.recipe.id,
                name = listed.recipe.name,
                kcalPer100 = v.per100Cooked?.kcal,
                cookedOn = v.cookedOn(zone),
                weightOnly = v.weightOnly,
                yieldFactor = v.yieldFactor(),
                latest = v,
            )
        }
    }
}

/** The Recipes tab: the unfinished version first, then the recipes. */
internal data class RecipesState(
    val unfinished: UnfinishedRecipe?,
    val rows: List<RecipeRow>,
    val today: LocalDate,
    val unit: DisplayUnit,
) {
    /** Nothing cooked and nothing begun: the empty state with "New recipe". */
    val empty: Boolean get() = unfinished == null && rows.isEmpty()
}

/** The day this version was cooked (its cooked weight was entered), in the user's time zone. */
internal fun RecipeVersion.cookedOn(zone: TimeZone): LocalDate? = readyAt?.toLocalDateTime(zone)?.date

/** Cooked ÷ raw of this cooking, or null while one of the weights is missing. */
internal fun RecipeVersion.yieldFactor(): Double? {
    val raw = rawTotalGrams?.takeIf { it > 0 } ?: return null
    val cooked = cookedWeightGrams?.takeIf { it > 0 } ?: return null
    return RecipeMath.yield(cooked, raw)
}

internal fun NutriCore.loadUnfinished(): UnfinishedRecipe? =
    recipes.current()?.let { UnfinishedRecipe.of(it, recipes.ingredients(it.id).size, profiles.get().zone) }

internal fun NutriCore.loadRecipes(): RecipesState {
    val profile = profiles.get()
    return RecipesState(
        unfinished = loadUnfinished(),
        rows = recipes.recipes().map { RecipeRow.of(it, profile.zone) },
        today = diary.today(),
        unit = profile.displayUnit,
    )
}

/** The Cookware tab: the saved pots and the unit their weights are shown in. */
internal data class CookwareState(val pots: List<Cookware>, val unit: DisplayUnit)

internal fun NutriCore.loadCookware(): CookwareState = CookwareState(recipes.cookware(), profiles.get().displayUnit)
