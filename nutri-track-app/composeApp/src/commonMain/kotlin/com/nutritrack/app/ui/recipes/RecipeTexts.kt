package com.nutritrack.app.ui.recipes

import androidx.compose.runtime.Composable
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.add_food_per_100
import com.nutritrack.app.resources.diary_at_least
import com.nutritrack.app.resources.recipe_cooked_on
import com.nutritrack.app.resources.recipe_cooking_since
import com.nutritrack.app.resources.recipe_cooking_since_date
import com.nutritrack.app.resources.recipe_draft
import com.nutritrack.app.resources.recipe_draft_with
import com.nutritrack.app.resources.recipe_ingredients
import com.nutritrack.app.resources.recipe_yield_factor
import com.nutritrack.app.resources.unit_g
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.shared.recipe.RecipeMath
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private const val YIELD_FRACTION_DIGITS = 2

/** "×1.43": cooked ÷ raw. */
@Composable
internal fun yieldFactorText(factor: Double): String =
    stringResource(Res.string.recipe_yield_factor, LocalFormatters.current.numbers.decimal(factor, YIELD_FRACTION_DIGITS))

/** "62 kcal/100 g" of the cooked dish; an unknown value is "–". */
@Composable
internal fun kcalPer100Text(kcal: Double?): String =
    stringResource(Res.string.add_food_per_100, LocalFormatters.current.kcalWithUnit(kcal), stringResource(Res.string.unit_g))

/** "cooked Dec 3" */
@Composable
internal fun cookedOnText(date: LocalDate): String =
    stringResource(Res.string.recipe_cooked_on, LocalFormatters.current.dates.shortDate(date))

/** "cooking since 14:20", or "cooking since Dec 3, 14:20" when that was not today. */
@Composable
internal fun cookingSinceText(since: LocalDateTime, today: LocalDate): String {
    val dates = LocalFormatters.current.dates
    val time = dates.time(since.time)
    return if (since.date == today) stringResource(Res.string.recipe_cooking_since, time)
    else stringResource(Res.string.recipe_cooking_since_date, dates.shortDate(since.date), time)
}

/** "2 ingredients" */
@Composable
internal fun ingredientsCountText(count: Int): String =
    pluralStringResource(Res.plurals.recipe_ingredients, count, LocalFormatters.current.numbers.whole(count.toDouble()))

/** What an unfinished version is waiting for: "cooking since 14:20", "draft, 2 ingredients" or "draft". */
@Composable
internal fun unfinishedStateText(unfinished: UnfinishedRecipe, today: LocalDate): String {
    val since = unfinished.since
    return when {
        since != null -> cookingSinceText(since, today)
        unfinished.ingredientCount > 0 -> stringResource(Res.string.recipe_draft_with, ingredientsCountText(unfinished.ingredientCount))
        else -> stringResource(Res.string.recipe_draft)
    }
}

/** "1,980 kcal", or "at least 1,980 kcal" while an ingredient has no value; nothing known is "–". */
@Composable
internal fun kcalSoFarText(kcal: RecipeMath.Partial): String {
    val value = LocalFormatters.current.kcalWithUnit(kcal.value)
    return if (kcal.atLeast) stringResource(Res.string.diary_at_least, value) else value
}
