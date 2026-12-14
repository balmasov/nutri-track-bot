package com.nutritrack.app.ui.recipes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.ic_delete
import com.nutritrack.app.resources.recipe_discard
import com.nutritrack.app.resources.recipe_ingredients_title
import com.nutritrack.app.resources.recipe_save
import com.nutritrack.app.resources.recipe_weight_change_pot
import com.nutritrack.app.resources.recipe_weight_error_pot
import com.nutritrack.app.resources.recipe_weight_food
import com.nutritrack.app.resources.recipe_weight_minus
import com.nutritrack.app.resources.recipe_weight_no_pot
import com.nutritrack.app.resources.recipe_weight_scale
import com.nutritrack.app.resources.recipe_weight_spoken
import com.nutritrack.app.resources.recipe_weight_spoken_pot
import com.nutritrack.app.resources.recipe_weight_title
import com.nutritrack.app.resources.recipe_weight_use_pot
import com.nutritrack.app.resources.recipe_weight_with_pot
import com.nutritrack.app.ui.components.FoundationPreviews
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.components.TopBarAction
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.format.spokenAmount
import com.nutritrack.app.ui.theme.NutriTheme
import com.nutritrack.app.ui.theme.tabular
import com.nutritrack.shared.diary.model.DisplayUnit
import org.jetbrains.compose.resources.stringResource

/**
 * Step 3 of the builder (UX foundation 3.5): the scale reading, and under it the subtraction in full, "− Big red
 * pot 1,240 g = Food 2,340 g". "Save recipe" makes the version ready. A reading that is not more than the empty
 * pot is said under the field once Save is asked for, and nothing is saved.
 *
 * @param onChangePot back to step 2 for another pot (or none)
 * @param onIngredients the amounts can still be changed before the weight is entered
 * @param onSave the scale reading in grams; only called with a reading that leaves food
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CookedWeightScreen(
    form: CookedWeightForm,
    onBack: () -> Unit,
    onChangePot: () -> Unit,
    onIngredients: () -> Unit,
    onSave: (scaleGrams: Double) -> Unit,
    onDiscard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val format = LocalFormatters.current
    val weight = rememberWeightFieldState(null, form.unit)
    val shownUnit = weight.unit
    var saveAsked by rememberSaveable { mutableStateOf(false) }
    var discarding by rememberSaveable { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val scale = weight.grams
    val reading = form.read(scale)

    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    // A new number, or another pot, is a new attempt: the error waits for the next Save.
    LaunchedEffect(weight.amount.text, form.tareGrams) { saveAsked = false }

    fun save() {
        if (scale != null && form.foodGrams(scale) != null) onSave(scale) else saveAsked = true
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            NutriTopAppBar(
                title = stringResource(Res.string.recipe_weight_title),
                onBack = onBack,
                actions = { TopBarAction(Res.drawable.ic_delete, stringResource(Res.string.recipe_discard), onClick = { discarding = true }) },
            )
        },
        snackbarHost = { NutriSnackbarHost() },
    ) { innerPadding ->
        Column(
            Modifier.fillMaxSize().padding(innerPadding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(form.recipeName, style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(if (form.potName != null) Res.string.recipe_weight_with_pot else Res.string.recipe_weight_no_pot),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            WeightInput(
                state = weight,
                label = stringResource(Res.string.recipe_weight_scale),
                modifier = Modifier.fillMaxWidth(),
                errorText = form.potError(scale, saveAsked)?.let {
                    stringResource(Res.string.recipe_weight_error_pot, format.amountWithUnit(it, shownUnit))
                },
                focusRequester = focus,
                onDone = ::save,
            )

            val potName = form.potName
            val tare = form.tareGrams
            if (potName != null && tare != null) {
                val food = (reading as? CookedWeightForm.Reading.Food)?.grams
                // One sentence for a screen reader instead of four loose pieces.
                val spoken = if (scale != null && food != null) {
                    stringResource(
                        Res.string.recipe_weight_spoken,
                        spokenAmount(scale, shownUnit), potName, spokenAmount(tare, shownUnit), spokenAmount(food, shownUnit),
                    )
                } else {
                    stringResource(Res.string.recipe_weight_spoken_pot, potName, spokenAmount(tare, shownUnit))
                }
                Column(
                    Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken },
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    SubtractionLine(stringResource(Res.string.recipe_weight_minus, potName), format.amountWithUnit(tare, shownUnit))
                    SubtractionLine(stringResource(Res.string.recipe_weight_food), format.amountWithUnit(food, shownUnit), strong = true)
                }
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onChangePot) {
                    Text(stringResource(if (potName != null) Res.string.recipe_weight_change_pot else Res.string.recipe_weight_use_pot))
                }
                if (form.hasIngredients) {
                    TextButton(onClick = onIngredients) { Text(stringResource(Res.string.recipe_ingredients_title)) }
                }
            }
            Button(onClick = ::save, enabled = reading != CookedWeightForm.Reading.Empty, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.recipe_save))
            }
        }
    }

    if (discarding) {
        DiscardDialog(form.recipeName, onDiscard = { discarding = false; onDiscard() }, onDismiss = { discarding = false })
    }
}

/** "− Big red pot" on the left, "1,240 g" on the right in tabular figures. */
@Composable
private fun SubtractionLine(label: String, value: String, strong: Boolean = false) {
    val style = if (strong) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(label, style = style, modifier = Modifier.weight(1f))
        Text(value, style = style.tabular)
    }
}

@FoundationPreviews
@Composable
private fun CookedWeightScreenPreview() = NutriTheme {
    CookedWeightScreen(CookedWeightForm("Borscht", "Big red pot", 1240.0, true, DisplayUnit.G), onBack = {}, onChangePot = {},
        onIngredients = {}, onSave = {}, onDiscard = {})
}

@FoundationPreviews
@Composable
private fun CookedWeightNoPotPreview() = NutriTheme {
    CookedWeightScreen(CookedWeightForm("Гречка", null, null, false, DisplayUnit.OZ), onBack = {}, onChangePot = {},
        onIngredients = {}, onSave = {}, onDiscard = {})
}
