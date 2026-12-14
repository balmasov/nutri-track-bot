package com.nutritrack.app.ui.recipes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.recipe_done
import com.nutritrack.app.resources.recipe_log_a_portion
import com.nutritrack.app.resources.recipe_per_100_cooked
import com.nutritrack.app.resources.recipe_result_cooked_on
import com.nutritrack.app.resources.recipe_result_saved_factor
import com.nutritrack.app.resources.recipe_result_weight_only
import com.nutritrack.app.resources.recipe_result_yield
import com.nutritrack.app.ui.components.FoundationPreviews
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.diary.nutrientsLine
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.theme.NutriTheme
import com.nutritrack.app.ui.theme.tabular
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.recipe.RecipeVersion
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource

/** The measured yield a single-ingredient cooking saved for its food ("Saved your factor…"). */
internal data class SavedFactor(val foodName: String, val factor: Double)

/**
 * A finished cooking: its weights, its values per 100 g cooked, and what it saved along the way.
 *
 * @param savedFactor set for a single-ingredient recipe, whose yield is remembered for that food
 */
internal data class RecipeResultState(
    val version: RecipeVersion,
    val cookedOn: LocalDate?,
    val savedFactor: SavedFactor?,
    val unit: DisplayUnit,
)

/** The result of a ready version, or null when there is no such version. */
internal fun NutriCore.loadResult(versionId: Long): RecipeResultState? {
    val version = recipes.version(versionId)?.takeIf { it.ready } ?: return null
    val saved = recipes.savedYield(versionId)?.let { y -> foods.findById(y.foodId)?.let { SavedFactor(it.name, y.factor) } }
    val profile = profiles.get()
    return RecipeResultState(version, version.cookedOn(profile.zone), saved, profile.displayUnit)
}

/**
 * The result of a cooking (UX foundation 3.5): "2,340 g cooked from 1,640 g raw (×1.43)", the values per 100 g
 * cooked, "Log a portion" and "Done". A single-ingredient recipe says which factor it saved; a weight-only one
 * shows its yield and says that it cannot be logged.
 */
@Composable
internal fun RecipeResultScreen(
    result: RecipeResultState,
    onBack: () -> Unit,
    onLogPortion: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val format = LocalFormatters.current
    val version = result.version
    Scaffold(
        modifier = modifier,
        topBar = { NutriTopAppBar(title = version.recipeName, onBack = onBack) },
        snackbarHost = { NutriSnackbarHost() },
    ) { innerPadding ->
        Column(
            Modifier.fillMaxSize().padding(innerPadding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            result.cookedOn?.let {
                Text(
                    stringResource(Res.string.recipe_result_cooked_on, format.dates.longDate(it)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            version.yieldFactor()?.let { factor ->
                Text(
                    stringResource(
                        Res.string.recipe_result_yield,
                        format.amountWithUnit(version.cookedWeightGrams, result.unit),
                        format.amountWithUnit(version.rawTotalGrams, result.unit),
                        yieldFactorText(factor),
                    ),
                    style = MaterialTheme.typography.titleMedium.tabular,
                )
            }
            if (version.weightOnly) {
                Text(stringResource(Res.string.recipe_result_weight_only), style = MaterialTheme.typography.bodyMedium)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(Res.string.recipe_per_100_cooked), style = MaterialTheme.typography.labelLarge)
                    Text(
                        nutrientsLine(format, version.per100Cooked ?: Nutrients.EMPTY),
                        style = MaterialTheme.typography.bodyLarge.tabular,
                    )
                }
            }
            result.savedFactor?.let { saved ->
                Text(
                    stringResource(Res.string.recipe_result_saved_factor, saved.foodName, yieldFactorText(saved.factor)),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (version.loggable) {
                Button(onClick = onLogPortion, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(Res.string.recipe_log_a_portion))
                }
            }
            OutlinedButton(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.recipe_done)) }
        }
    }
}

@FoundationPreviews
@Composable
private fun RecipeResultScreenPreview() = NutriTheme {
    RecipeResultScreen(
        RecipeResultState(sampleVersion(name = "Borscht"), LocalDate(2026, 12, 5), null, DisplayUnit.G),
        onBack = {}, onLogPortion = {}, onDone = {},
    )
}

@FoundationPreviews
@Composable
private fun RecipeResultSingleFoodPreview() = NutriTheme {
    RecipeResultScreen(
        RecipeResultState(sampleVersion(name = "Рис"), LocalDate(2026, 12, 5), SavedFactor("Rice, white, long-grain, raw", 2.7), DisplayUnit.G),
        onBack = {}, onLogPortion = {}, onDone = {},
    )
}

@FoundationPreviews
@Composable
private fun RecipeResultWeightOnlyPreview() = NutriTheme {
    RecipeResultScreen(
        RecipeResultState(sampleVersion(name = "Buckwheat", weightOnly = true), LocalDate(2026, 12, 5), null, DisplayUnit.OZ),
        onBack = {}, onLogPortion = {}, onDone = {},
    )
}
