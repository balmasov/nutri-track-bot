package com.nutritrack.app.ui.recipes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.ic_add
import com.nutritrack.app.resources.recipe_done
import com.nutritrack.app.resources.recipe_enter_cooked_weight
import com.nutritrack.app.resources.recipe_pot_add
import com.nutritrack.app.resources.recipe_pot_later
import com.nutritrack.app.resources.recipe_pot_later_hint
import com.nutritrack.app.resources.recipe_pot_none
import com.nutritrack.app.resources.recipe_pot_title
import com.nutritrack.app.resources.recipe_raw_weight_text
import com.nutritrack.app.resources.recipe_raw_weight_title
import com.nutritrack.app.resources.recipe_start_cooking
import com.nutritrack.app.ui.components.FoundationPreviews
import com.nutritrack.app.ui.components.NutriListRow
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.theme.NutriTheme
import com.nutritrack.app.ui.theme.tabular
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.recipe.Cookware
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** Step 2 of the builder: the saved pots and the one the unfinished version is weighed in (null: no pot). */
internal data class PotChoice(val recipeName: String, val pots: List<Cookware>, val selectedId: Long?, val unit: DisplayUnit)

/** Step 2 for the unfinished version, or null when there is none. */
internal fun NutriCore.loadPotChoice(): PotChoice? {
    val version = recipes.current() ?: return null
    val pots = recipes.cookware()
    // A pot that was deleted meanwhile is no longer the choice.
    val selected = recipes.currentCookware()?.takeIf { id -> pots.any { it.id == id } }
    return PotChoice(version.recipeName, pots, selected, profiles.get().displayUnit)
}

/**
 * Step 2 of the builder (UX foundation 3.5): "What is it cooked in?" A saved pot, or no pot (then the food itself
 * is weighed), and a new pot can be added on the spot. A choice is stored at once, so the step can be left at any
 * time: the cooked weight is often entered hours later, from the Diary's banner or the Recipes list.
 *
 * @param changing opened from step 3 to change the pot: one button that goes back there
 * @param onChoose the pot was chosen (null: no pot)
 * @param onAddPot a new pot; the caller also makes it the choice
 */
@Composable
internal fun PotScreen(
    state: PotChoice,
    changing: Boolean,
    onBack: () -> Unit,
    onChoose: (Long?) -> Unit,
    onAddPot: (CookwareForm) -> Unit,
    onEnterWeight: () -> Unit,
    onLater: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var addingPot by rememberSaveable { mutableStateOf(false) }
    val format = LocalFormatters.current

    Scaffold(
        modifier = modifier,
        topBar = { NutriTopAppBar(title = stringResource(Res.string.recipe_pot_title), onBack = onBack) },
        snackbarHost = { NutriSnackbarHost() },
    ) { innerPadding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = innerPadding) {
            item(key = "name") {
                Text(
                    state.recipeName,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            items(state.pots, key = { it.id }) { pot ->
                PotOption(
                    title = pot.name,
                    weight = format.amountWithUnit(pot.tareGrams, state.unit),
                    selected = pot.id == state.selectedId,
                    onClick = { onChoose(pot.id) },
                )
            }
            item(key = "none") {
                PotOption(
                    title = stringResource(Res.string.recipe_pot_none),
                    weight = null,
                    selected = state.selectedId == null,
                    onClick = { onChoose(null) },
                )
            }
            item(key = "add") {
                NutriListRow(
                    headline = stringResource(Res.string.recipe_pot_add),
                    leading = { Icon(painterResource(Res.drawable.ic_add), contentDescription = null) },
                    onClick = { addingPot = true },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            item(key = "actions") {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (changing) {
                        Button(onClick = onLater, modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.recipe_done)) }
                    } else {
                        Button(onClick = onEnterWeight, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(Res.string.recipe_enter_cooked_weight))
                        }
                        OutlinedButton(onClick = onLater, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(Res.string.recipe_pot_later))
                        }
                        Text(
                            stringResource(Res.string.recipe_pot_later_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    if (addingPot) {
        PotDialog(pot = null, unit = state.unit, onSave = { addingPot = false; onAddPot(it) }, onDismiss = { addingPot = false })
    }
}

/** A pot as a radio option: its name and empty weight are read and tapped as one item. */
@Composable
private fun PotOption(title: String, weight: String?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (weight != null) {
            Text(weight, style = MaterialTheme.typography.bodyMedium.tabular, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * A weight-only recipe (no ingredients) starts here: the raw weight of the food, then the pot and the cooked
 * weight as for any recipe. It gives raw → cooked grams and no calories.
 */
@Composable
internal fun RawWeightScreen(
    recipeName: String,
    unit: DisplayUnit,
    onBack: () -> Unit,
    onStart: (rawGrams: Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    val weight = rememberWeightFieldState(null, unit)
    val focus = remember { FocusRequester() }
    val grams = weight.grams
    val usable = grams != null && grams > 0
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    Scaffold(
        modifier = modifier,
        topBar = { NutriTopAppBar(title = stringResource(Res.string.recipe_raw_weight_title), onBack = onBack) },
        snackbarHost = { NutriSnackbarHost() },
    ) { innerPadding ->
        Column(
            Modifier.fillMaxSize().padding(innerPadding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(recipeName, style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(Res.string.recipe_raw_weight_text),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            WeightInput(
                state = weight,
                label = stringResource(Res.string.recipe_raw_weight_title),
                modifier = Modifier.fillMaxWidth(),
                focusRequester = focus,
                onDone = { if (grams != null && usable) onStart(grams) },
            )
            Button(onClick = { if (grams != null) onStart(grams) }, enabled = usable, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.recipe_start_cooking))
            }
        }
    }
}

@FoundationPreviews
@Composable
private fun PotScreenPreview() = NutriTheme {
    val pots = listOf(Cookware(1, "Big red pot", 1240.0), Cookware(2, "Сковорода чугунная, большая", 890.0))
    PotScreen(PotChoice("Borscht", pots, 1, DisplayUnit.G), changing = false, onBack = {}, onChoose = {}, onAddPot = {},
        onEnterWeight = {}, onLater = {})
}

@FoundationPreviews
@Composable
private fun RawWeightScreenPreview() = NutriTheme {
    RawWeightScreen("Buckwheat", DisplayUnit.G, onBack = {}, onStart = {})
}
