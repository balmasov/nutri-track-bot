package com.nutritrack.app.ui.recipes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_cancel
import com.nutritrack.app.resources.action_save
import com.nutritrack.app.resources.amount_label
import com.nutritrack.app.resources.ic_delete
import com.nutritrack.app.resources.ic_search
import com.nutritrack.app.resources.ic_swap
import com.nutritrack.app.resources.recipe_add_ingredient
import com.nutritrack.app.resources.recipe_discard
import com.nutritrack.app.resources.recipe_discard_question
import com.nutritrack.app.resources.recipe_enter_cooked_weight
import com.nutritrack.app.resources.recipe_ingredient_remove
import com.nutritrack.app.resources.recipe_ingredients_empty
import com.nutritrack.app.resources.recipe_kcal_incomplete_note
import com.nutritrack.app.resources.recipe_not_in_raw_weight
import com.nutritrack.app.resources.recipe_raw_total
import com.nutritrack.app.resources.recipe_raw_total_note_water
import com.nutritrack.app.resources.recipe_start_cooking
import com.nutritrack.app.resources.recipe_switch_state
import com.nutritrack.app.resources.recipe_weigh_only
import com.nutritrack.app.resources.recipe_weigh_only_hint
import com.nutritrack.app.resources.recipe_weighed_as
import com.nutritrack.app.resources.state_raw
import com.nutritrack.app.ui.components.FoundationPreviews
import com.nutritrack.app.ui.components.NutriListRow
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.components.RowActionButton
import com.nutritrack.app.ui.components.TopBarAction
import com.nutritrack.app.ui.diary.DiaryTexts
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.theme.NutriTheme
import com.nutritrack.app.ui.theme.tabular
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.recipe.RecipeMath
import com.nutritrack.shared.recipe.VersionStatus
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * Step 1 of the builder (UX foundation 3.5): the ingredients of the unfinished version, each with its weight, and
 * their running total. "Start cooking" moves the version to "cooking"; while it cooks the same screen still changes
 * the amounts, and its button leads to the cooked weight.
 *
 * The screen shows [state] and reports what was tapped. Its own are the sheet of one ingredient (amount, raw ⇄ cooked,
 * remove) and the question before a discard.
 *
 * @param onWeighOnly a recipe without ingredients: only its weights, no calories
 * @param onEnterWeight the version is cooking: go on to its cooked weight
 */
@Composable
internal fun RecipeBuilderScreen(
    state: RecipeBuilderState,
    onBack: () -> Unit,
    onAddIngredient: () -> Unit,
    onSetGrams: (IngredientLine, Double) -> Unit,
    onSwitch: (IngredientLine) -> Unit,
    onRemove: (IngredientLine) -> Unit,
    onStartCooking: () -> Unit,
    onWeighOnly: () -> Unit,
    onEnterWeight: () -> Unit,
    onDiscard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var discarding by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        modifier = modifier,
        topBar = {
            NutriTopAppBar(
                title = state.name,
                onBack = onBack,
                actions = { TopBarAction(Res.drawable.ic_delete, stringResource(Res.string.recipe_discard), onClick = { discarding = true }) },
            )
        },
        snackbarHost = { NutriSnackbarHost() },
    ) { innerPadding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = innerPadding) {
            item(key = "add") {
                NutriListRow(
                    headline = stringResource(Res.string.recipe_add_ingredient),
                    leading = { Icon(painterResource(Res.drawable.ic_search), contentDescription = null) },
                    onClick = onAddIngredient,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            if (state.lines.isEmpty()) {
                item(key = "empty") {
                    Text(
                        stringResource(Res.string.recipe_ingredients_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            items(state.lines, key = { it.id }) { line ->
                IngredientRow(line, state.unit, onEdit = { editing = line.id }, onSwitch = { onSwitch(line) })
            }
            item(key = "total") { RunningTotal(state) }
            item(key = "actions") { BuilderActions(state, onStartCooking, onWeighOnly, onEnterWeight) }
        }
    }

    state.lines.firstOrNull { it.id == editing }?.let { line ->
        key(line.id) {
            IngredientSheet(
                line = line,
                unit = state.unit,
                canRemove = state.canRemove(line),
                onSave = { grams -> editing = null; onSetGrams(line, grams) },
                onSwitch = { onSwitch(line) },
                onRemove = { editing = null; onRemove(line) },
                onDismiss = { editing = null },
            )
        }
    }
    if (discarding) {
        DiscardDialog(state.name, onDiscard = { discarding = false; onDiscard() }, onDismiss = { discarding = false })
    }
}

/** "Rice, white, dry · 80 g · 292 kcal", with the raw ⇄ cooked switch when the food has a pair. Tapping it edits. */
@Composable
private fun IngredientRow(line: IngredientLine, unit: DisplayUnit, onEdit: () -> Unit, onSwitch: () -> Unit) {
    val format = LocalFormatters.current
    val stateName = DiaryTexts.stateChip(line.state)?.let { stringResource(it) }
    val notCounted = if (line.inRawWeight) null else stringResource(Res.string.recipe_not_in_raw_weight)
    val switchTo = line.switchTo
    NutriListRow(
        headline = line.name,
        supporting = listOfNotNull(stateName, notCounted).joinToString(" · ").ifEmpty { null },
        value = format.amountWithUnit(line.grams, unit),
        valueSupporting = format.kcalWithUnit(line.kcal),
        trailingAction = if (switchTo == null) null else {
            {
                RowActionButton(
                    painterResource(Res.drawable.ic_swap),
                    stringResource(Res.string.recipe_switch_state, line.name, prepStateName(switchTo)),
                    onClick = onSwitch,
                )
            }
        },
        onClick = onEdit,
    )
}

/** "Raw total 1,640 g · 1,980 kcal", and what the two numbers leave out. */
@Composable
private fun RunningTotal(state: RecipeBuilderState) {
    if (state.lines.isEmpty()) return
    val format = LocalFormatters.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        HorizontalDivider(Modifier.padding(bottom = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            stringResource(Res.string.recipe_raw_total, format.amountWithUnit(state.rawTotalGrams, state.unit), kcalSoFarText(state.kcal)),
            style = MaterialTheme.typography.titleMedium.tabular,
            modifier = Modifier.semantics { heading() },
        )
        if (state.hasUncounted) Note(stringResource(Res.string.recipe_raw_total_note_water))
        if (state.kcal.atLeast) Note(stringResource(Res.string.recipe_kcal_incomplete_note))
    }
}

@Composable
private fun BuilderActions(state: RecipeBuilderState, onStartCooking: () -> Unit, onWeighOnly: () -> Unit, onEnterWeight: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (state.cooking) {
            Button(onClick = onEnterWeight, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.recipe_enter_cooked_weight))
            }
        } else {
            Button(onClick = onStartCooking, enabled = state.canStartCooking, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.recipe_start_cooking))
            }
        }
        if (state.offersWeightOnly) {
            TextButton(onClick = onWeighOnly) { Text(stringResource(Res.string.recipe_weigh_only)) }
            Note(stringResource(Res.string.recipe_weigh_only_hint), Modifier.padding(horizontal = 12.dp))
        }
    }
}

@Composable
private fun Note(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

@Composable
internal fun prepStateName(state: PrepState): String = stringResource(DiaryTexts.stateChip(state) ?: Res.string.state_raw)

/**
 * One ingredient: its weight in g or oz, "I weighed it: (raw) (cooked)" when the food has a pair (the switch
 * changes the food, not the typed number), and Remove.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun IngredientSheet(
    line: IngredientLine,
    unit: DisplayUnit,
    canRemove: Boolean,
    onSave: (Double) -> Unit,
    onSwitch: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    val weight = rememberWeightFieldState(line.grams, unit)
    val grams = weight.grams
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 16.dp).navigationBarsPadding().imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(line.name, style = MaterialTheme.typography.titleLarge)
            WeightInput(
                state = weight,
                label = stringResource(Res.string.amount_label),
                modifier = Modifier.fillMaxWidth(),
            )
            line.switchTo?.let { other ->
                Text(stringResource(Res.string.recipe_weighed_as), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // The uncooked side first, as in the amount sheet.
                    listOf(line.state, other).sortedBy { it == PrepState.COOKED }.forEach { s ->
                        FilterChip(
                            selected = s == line.state,
                            onClick = { if (s != line.state) onSwitch() },
                            label = { Text(prepStateName(s)) },
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onRemove, enabled = canRemove) { Text(stringResource(Res.string.recipe_ingredient_remove)) }
                Button(
                    onClick = { if (grams != null) onSave(grams) },
                    enabled = grams != null && grams > 0,
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(Res.string.action_save)) }
            }
        }
    }
}

/** "Discard Borscht?": the unfinished version goes; what was cooked before stays. */
@Composable
internal fun DiscardDialog(name: String, onDiscard: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(stringResource(Res.string.recipe_discard_question, name)) },
        confirmButton = { TextButton(onClick = onDiscard) { Text(stringResource(Res.string.recipe_discard)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) } },
    )
}

private fun sampleBuilder(status: VersionStatus) = RecipeBuilderState(
    name = "Borscht",
    status = status,
    lines = listOf(
        IngredientLine(1, 11, "Beef, chuck, raw", 500.0, PrepState.RAW, 1105.0, PrepState.COOKED, true),
        IngredientLine(2, 12, "Свёкла сырая, очищенная, нарезанная кубиками", 300.0, PrepState.RAW, 129.0, null, true),
        IngredientLine(3, 13, "Rice, white, dry", 80.0, PrepState.DRY, null, PrepState.COOKED, true),
        IngredientLine(4, 14, "Water, tap", 1500.0, PrepState.UNKNOWN, 0.0, null, false),
    ),
    rawTotalGrams = 880.0,
    kcal = RecipeMath.Partial(1234.0, atLeast = true),
    unit = DisplayUnit.G,
)

@FoundationPreviews
@Composable
private fun RecipeBuilderScreenPreview() = NutriTheme {
    RecipeBuilderScreen(sampleBuilder(VersionStatus.DRAFT), onBack = {}, onAddIngredient = {}, onSetGrams = { _, _ -> }, onSwitch = {},
        onRemove = {}, onStartCooking = {}, onWeighOnly = {}, onEnterWeight = {}, onDiscard = {})
}

@FoundationPreviews
@Composable
private fun RecipeBuilderEmptyPreview() = NutriTheme {
    val empty = sampleBuilder(VersionStatus.DRAFT).copy(lines = emptyList(), rawTotalGrams = null, kcal = RecipeMath.Partial(null, false))
    RecipeBuilderScreen(empty, onBack = {}, onAddIngredient = {}, onSetGrams = { _, _ -> }, onSwitch = {}, onRemove = {},
        onStartCooking = {}, onWeighOnly = {}, onEnterWeight = {}, onDiscard = {})
}
