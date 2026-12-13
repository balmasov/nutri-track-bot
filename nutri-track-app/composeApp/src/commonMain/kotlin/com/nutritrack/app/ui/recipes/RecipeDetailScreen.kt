package com.nutritrack.app.ui.recipes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_cancel
import com.nutritrack.app.resources.action_edit
import com.nutritrack.app.resources.ic_archive
import com.nutritrack.app.resources.recipe_archive
import com.nutritrack.app.resources.recipe_archive_question
import com.nutritrack.app.resources.recipe_cook_again
import com.nutritrack.app.resources.recipe_edit_note
import com.nutritrack.app.resources.recipe_ingredients_title
import com.nutritrack.app.resources.recipe_log_portion
import com.nutritrack.app.resources.recipe_version_no
import com.nutritrack.app.resources.recipe_version_summary
import com.nutritrack.app.resources.recipe_versions_title
import com.nutritrack.app.resources.recipe_weight_only
import com.nutritrack.app.ui.components.FoundationPreviews
import com.nutritrack.app.ui.components.NutriListRow
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.components.TopBarAction
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.theme.NutriTheme
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.recipe.RecipeVersion
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource

/**
 * One version of a recipe in its detail list. A ready one has its date, cooked weight and values; the unfinished
 * one says what it waits for.
 *
 * @param since since when it waits for its cooked weight; null unless it is cooking
 */
internal data class VersionLine(
    val versionId: Long,
    val versionNo: Int,
    val ready: Boolean,
    val cookedOn: LocalDate?,
    val since: LocalDateTime?,
    val cookedGrams: Double?,
    val kcalPer100: Double?,
    val weightOnly: Boolean,
    val yieldFactor: Double?,
) {
    companion object {
        fun of(version: RecipeVersion, zone: TimeZone): VersionLine = VersionLine(
            versionId = version.id,
            versionNo = version.versionNo,
            ready = version.ready,
            cookedOn = version.cookedOn(zone),
            since = version.cookingSince?.toLocalDateTime(zone),
            cookedGrams = version.cookedWeightGrams,
            kcalPer100 = version.per100Cooked?.kcal,
            weightOnly = version.weightOnly,
            yieldFactor = version.yieldFactor(),
        )
    }
}

/** An ingredient of the latest cooking, as the detail screen lists it. */
internal data class DetailIngredient(val name: String, val grams: Double)

/**
 * A recipe with its versions, newest first, and the ingredients of its latest cooking.
 *
 * @param loggable the latest cooking has calories, so a portion of it can be logged
 */
internal data class RecipeDetailState(
    val recipeId: Long,
    val name: String,
    val loggable: Boolean,
    val versions: List<VersionLine>,
    val ingredients: List<DetailIngredient>,
    val today: LocalDate,
    val unit: DisplayUnit,
)

/** The recipe for its detail screen, or null when it does not exist or was archived. */
internal fun NutriCore.loadRecipeDetail(recipeId: Long): RecipeDetailState? {
    val recipe = recipes.recipe(recipeId)?.takeIf { !it.archived } ?: return null
    val latest = recipes.latest(recipeId)
    val profile = profiles.get()
    return RecipeDetailState(
        recipeId = recipe.id,
        name = recipe.name,
        loggable = latest?.loggable == true,
        versions = recipes.versions(recipeId).map { VersionLine.of(it, profile.zone) },
        ingredients = latest?.let { v -> recipes.ingredients(v.id).map { DetailIngredient(it.foodName, it.grams) } }.orEmpty(),
        today = diary.today(),
        unit = profile.displayUnit,
    )
}

/**
 * A recipe (UX foundation 3.5): its versions newest first, each with date, cooked weight and kcal per 100 g, the
 * ingredients of the latest cooking, and Log portion, Cook again, Edit and Archive. Edit makes a new version: what
 * was cooked before, and the diary entries logged from it, stay as they are.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RecipeDetailScreen(
    state: RecipeDetailState,
    onBack: () -> Unit,
    onLogPortion: () -> Unit,
    onCookAgain: () -> Unit,
    onEdit: () -> Unit,
    onArchive: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var archiving by rememberSaveable { mutableStateOf(false) }
    val format = LocalFormatters.current

    Scaffold(
        modifier = modifier,
        topBar = {
            NutriTopAppBar(
                title = state.name,
                onBack = onBack,
                actions = { TopBarAction(Res.drawable.ic_archive, stringResource(Res.string.recipe_archive), onClick = { archiving = true }) },
            )
        },
        snackbarHost = { NutriSnackbarHost() },
    ) { innerPadding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = innerPadding) {
            item(key = "actions") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (state.loggable) {
                            Button(onClick = onLogPortion) { Text(stringResource(Res.string.recipe_log_portion)) }
                        }
                        OutlinedButton(onClick = onCookAgain) { Text(stringResource(Res.string.recipe_cook_again)) }
                        OutlinedButton(onClick = onEdit) { Text(stringResource(Res.string.action_edit)) }
                    }
                    Text(
                        stringResource(Res.string.recipe_edit_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (state.ingredients.isNotEmpty()) {
                item(key = "ingredients") { SectionHeader(stringResource(Res.string.recipe_ingredients_title)) }
                items(state.ingredients) { ingredient ->
                    NutriListRow(headline = ingredient.name, value = format.amountWithUnit(ingredient.grams, state.unit))
                }
            }
            item(key = "versions") { SectionHeader(stringResource(Res.string.recipe_versions_title)) }
            items(state.versions, key = { it.versionId }) { version ->
                VersionRow(version, state.today, state.unit)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }

    if (archiving) {
        AlertDialog(
            onDismissRequest = { archiving = false },
            text = { Text(stringResource(Res.string.recipe_archive_question, state.name)) },
            confirmButton = {
                TextButton(onClick = { archiving = false; onArchive() }) { Text(stringResource(Res.string.recipe_archive)) }
            },
            dismissButton = { TextButton(onClick = { archiving = false }) { Text(stringResource(Res.string.action_cancel)) } },
        )
    }
}

/** "December 3 · Version 2 · 2,340 g cooked · 62 kcal/100 g"; the unfinished version says what it waits for. */
@Composable
private fun VersionRow(version: VersionLine, today: LocalDate, unit: DisplayUnit) {
    val format = LocalFormatters.current
    val number = format.numbers.whole(version.versionNo.toDouble())
    val since = version.since
    if (!version.ready) {
        NutriListRow(
            headline = stringResource(Res.string.recipe_version_no, number),
            supporting = if (since != null) cookingSinceText(since, today) else null,
        )
        return
    }
    val summary = stringResource(Res.string.recipe_version_summary, number, format.amountWithUnit(version.cookedGrams, unit))
    NutriListRow(
        headline = version.cookedOn?.let { format.dates.longDate(it) } ?: stringResource(Res.string.recipe_version_no, number),
        supporting = if (version.weightOnly) "$summary · ${stringResource(Res.string.recipe_weight_only)}" else summary,
        value = if (version.weightOnly) version.yieldFactor?.let { yieldFactorText(it) } else kcalPer100Text(version.kcalPer100),
    )
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp).semantics { heading() },
    )
}

@FoundationPreviews
@Composable
private fun RecipeDetailScreenPreview() = NutriTheme {
    val state = RecipeDetailState(
        recipeId = 1,
        name = "Гречка с курицей",
        loggable = true,
        versions = listOf(
            VersionLine(3, 3, false, null, LocalDateTime(2026, 12, 5, 14, 20), null, null, false, null),
            VersionLine(2, 2, true, LocalDate(2026, 12, 3), null, 2340.0, 142.4, false, 1.43),
            VersionLine(1, 1, true, LocalDate(2026, 11, 28), null, 2210.0, 150.9, false, 1.35),
        ),
        ingredients = listOf(DetailIngredient("Buckwheat groats, roasted, dry", 300.0), DetailIngredient("Chicken, breast, raw", 600.0)),
        today = LocalDate(2026, 12, 5),
        unit = DisplayUnit.G,
    )
    RecipeDetailScreen(state, onBack = {}, onLogPortion = {}, onCookAgain = {}, onEdit = {}, onArchive = {})
}
