package com.nutritrack.app.ui.recipes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nutritrack.app.core.AppCore
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_cancel
import com.nutritrack.app.resources.action_ok
import com.nutritrack.app.resources.amount_date
import com.nutritrack.app.resources.amount_label
import com.nutritrack.app.resources.amount_log
import com.nutritrack.app.resources.entry_meal
import com.nutritrack.app.resources.recipe_cooked_amount
import com.nutritrack.app.resources.recipe_portion_as_raw
import com.nutritrack.app.resources.recipe_portion_cooked
import com.nutritrack.app.resources.recipe_portion_equals
import com.nutritrack.app.resources.recipe_portion_half
import com.nutritrack.app.resources.recipe_portion_part
import com.nutritrack.app.resources.recipe_portion_part_error
import com.nutritrack.app.resources.recipe_portion_part_hint
import com.nutritrack.app.resources.recipe_portion_part_label
import com.nutritrack.app.resources.recipe_portion_part_other
import com.nutritrack.app.resources.recipe_portion_pot
import com.nutritrack.app.resources.recipe_portion_quarter
import com.nutritrack.app.resources.recipe_portion_third
import com.nutritrack.app.resources.snackbar_logged
import com.nutritrack.app.ui.components.FoundationPreviews
import com.nutritrack.app.ui.components.UndoSnackbar
import com.nutritrack.app.ui.components.dateTitle
import com.nutritrack.app.ui.components.rememberUndoSnackbar
import com.nutritrack.app.ui.diary.DiaryTexts
import com.nutritrack.app.ui.diary.epochDay
import com.nutritrack.app.ui.diary.epochDayToDate
import com.nutritrack.app.ui.diary.nutrientsLine
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.theme.NutriTheme
import com.nutritrack.app.ui.theme.tabular
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.recipe.RecipeService
import com.nutritrack.shared.recipe.RecipeVersion
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

/**
 * What the portion sheet works with: the cooking it logs from, when that was cooked, and the user's defaults.
 *
 * @param lastGrams the cooked amount last logged of this recipe, offered again; null when there is none in Recent
 */
internal data class PortionTarget(
    val version: RecipeVersion,
    val cookedOn: LocalDate?,
    val lastGrams: Double?,
    val today: LocalDate,
    val defaultMeal: Meal,
    val unit: DisplayUnit,
)

/**
 * The cooking a portion is logged from: the latest one of the recipe, or [versionId] when a particular pot is
 * meant. Null when it has no calories (a weight-only recipe) or does not exist.
 */
internal fun NutriCore.loadPortionTarget(recipeId: Long, versionId: Long? = null): PortionTarget? {
    val found = if (versionId != null) recipes.version(versionId) else recipes.latest(recipeId)
    val version = found?.takeIf { it.loggable } ?: return null
    val profile = profiles.get()
    return PortionTarget(
        version = version,
        cookedOn = version.cookedOn(profile.zone),
        lastGrams = diary.recent().firstOrNull { it.recipeId == version.recipeId }?.grams,
        today = diary.today(),
        defaultMeal = diary.defaultMeal(),
        unit = profile.displayUnit,
    )
}

/** Logs a portion in the app scope (leaving the screen does not lose the Undo) and offers Undo in a snackbar. */
internal fun AppCore.logPortion(
    undo: UndoSnackbar,
    portion: RecipeService.Portion,
    meal: Meal,
    date: LocalDate,
    onUndone: () -> Unit = {},
) {
    scope.launch {
        val logged = io { recipes.log(portion, meal, date) }
        changed()
        if (undo.show(getString(Res.string.snackbar_logged, portion.version.recipeName))) {
            io { diary.undo(logged.batchId) }
            changed()
            onUndone()
        }
    }
}

/**
 * "Log portion" of a recipe from the Recipes screens: the sheet for its latest cooking (or for [versionId]), logged
 * to the diary with an Undo snackbar. A recipe that cannot be logged closes it at once.
 */
@Composable
internal fun LogPortionSheet(recipeId: Long, onDismiss: () -> Unit, versionId: Long? = null) {
    val app = LocalAppCore.current
    val undo = rememberUndoSnackbar()
    val loaded by produceState<Loaded<PortionTarget>?>(null, recipeId, versionId) {
        value = Loaded(app.io { loadPortionTarget(recipeId, versionId) })
    }
    val target = loaded?.value
    LaunchedEffect(loaded) { if (loaded != null && target == null) onDismiss() }
    if (target != null) {
        RecipePortionSheet(
            target = target,
            initialMeal = target.defaultMeal,
            initialDate = target.today,
            onLog = { portion, meal, date ->
                onDismiss()
                app.logPortion(undo, portion, meal, date)
            },
            onDismiss = onDismiss,
        )
    }
}

/**
 * The amount sheet of a recipe (UX foundation 3.3, recipe variant): a portion as cooked grams, as a part of the pot
 * (½, ⅓, ¼ or another) or "as raw" grams, with the cooking it comes from ("Pot of Dec 3 · 2,340 g cooked"), live
 * values, the meal and the date. Weights are typed in g or oz and logged in grams.
 *
 * @param initialGrams the cooked amount to offer first (the last one logged)
 * @param onLog logs the portion; the caller shows the Undo snackbar
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun RecipePortionSheet(
    target: PortionTarget,
    initialMeal: Meal,
    initialDate: LocalDate,
    onLog: (RecipeService.Portion, Meal, LocalDate) -> Unit,
    onDismiss: () -> Unit,
    initialGrams: Double? = target.lastGrams,
) {
    val format = LocalFormatters.current
    val form = remember(target.version) { PortionForm(target.version) }
    var input by rememberSaveable { mutableStateOf(PortionInput.COOKED) }
    // The unit chips belong to both weight fields: the one that is not on screen changes with the other.
    val cooked = rememberWeightFieldState(initialGrams, target.unit)
    val raw = rememberWeightFieldState(null, target.unit)
    val shownUnit = cooked.unit
    var part by rememberSaveable { mutableStateOf<PotPart?>(null) }
    var ownPart by rememberSaveable { mutableStateOf(false) }
    var partText by rememberSaveable { mutableStateOf("") }
    var meal by rememberSaveable { mutableStateOf(initialMeal) }
    var epochDay by rememberSaveable { mutableIntStateOf(initialDate.epochDay()) }
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    val date = epochDayToDate(epochDay.toLong())
    val focus = remember { FocusRequester() }

    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    val typedPart = if (ownPart) PortionForm.parsePart(partText) else part?.fraction
    val grams = when (input) {
        PortionInput.COOKED -> cooked.grams
        PortionInput.RAW -> raw.grams
        PortionInput.PART -> null
    }
    val portion = form.portion(input, grams, typedPart)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 16.dp)
                .navigationBarsPadding().imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(target.version.recipeName, style = MaterialTheme.typography.titleLarge)
            val potWeight = stringResource(Res.string.recipe_cooked_amount, format.amountWithUnit(target.version.cookedWeightGrams, shownUnit))
            Text(
                target.cookedOn?.let { stringResource(Res.string.recipe_portion_pot, format.dates.shortDate(it), potWeight) } ?: potWeight,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                form.inputs.forEach { i ->
                    FilterChip(
                        selected = i == input,
                        onClick = { input = i },
                        label = {
                            Text(
                                stringResource(
                                    when (i) {
                                        PortionInput.COOKED -> Res.string.recipe_portion_cooked
                                        PortionInput.PART -> Res.string.recipe_portion_part
                                        PortionInput.RAW -> Res.string.recipe_portion_as_raw
                                    },
                                ),
                            )
                        },
                    )
                }
            }

            when (input) {
                PortionInput.COOKED -> WeightInput(
                    state = cooked,
                    label = stringResource(Res.string.amount_label),
                    modifier = Modifier.fillMaxWidth(),
                    focusRequester = focus,
                    onUnitChange = raw::changeUnit,
                )
                PortionInput.RAW -> WeightInput(
                    state = raw,
                    label = stringResource(Res.string.amount_label),
                    modifier = Modifier.fillMaxWidth(),
                    onUnitChange = cooked::changeUnit,
                )
                PortionInput.PART -> {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PotPart.entries.forEach { p ->
                            val spoken = stringResource(
                                when (p) {
                                    PotPart.HALF -> Res.string.recipe_portion_half
                                    PotPart.THIRD -> Res.string.recipe_portion_third
                                    PotPart.QUARTER -> Res.string.recipe_portion_quarter
                                },
                            )
                            FilterChip(
                                selected = !ownPart && p == part,
                                onClick = { part = p; ownPart = false },
                                label = { Text(p.symbol) },
                                modifier = Modifier.semantics { contentDescription = spoken },
                            )
                        }
                        FilterChip(
                            selected = ownPart,
                            onClick = { ownPart = true },
                            label = { Text(stringResource(Res.string.recipe_portion_part_other)) },
                        )
                    }
                    if (ownPart) {
                        val wrong = partText.isNotEmpty() && typedPart == null
                        OutlinedTextField(
                            value = partText,
                            onValueChange = { partText = PortionForm.sanitizePart(it) },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(Res.string.recipe_portion_part_label)) },
                            supportingText = {
                                Text(stringResource(if (wrong) Res.string.recipe_portion_part_error else Res.string.recipe_portion_part_hint))
                            },
                            isError = wrong,
                            singleLine = true,
                            // A part is typed as "1/5" as well as "0.2", so the keyboard has to offer the slash.
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        )
                    }
                }
            }

            if (input != PortionInput.COOKED) {
                Text(
                    stringResource(Res.string.recipe_portion_equals, format.amountWithUnit(portion?.cookedGrams, shownUnit)),
                    style = MaterialTheme.typography.bodyMedium.tabular,
                )
            }
            Text(
                nutrientsLine(format, portion?.let { form.nutrients(it, meal) } ?: Nutrients.EMPTY),
                style = MaterialTheme.typography.bodyLarge.tabular,
            )

            Text(stringResource(Res.string.entry_meal), style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Meal.entries.forEach { m ->
                    FilterChip(selected = m == meal, onClick = { meal = m }, label = { Text(stringResource(DiaryTexts.mealName(m))) })
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.amount_date), style = MaterialTheme.typography.labelLarge)
                TextButton(onClick = { pickingDate = true }) { Text(dateTitle(date, target.today)) }
            }
            Button(
                onClick = { if (portion != null) onLog(portion, meal, date) },
                enabled = portion != null,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(Res.string.amount_log)) }
        }
    }

    if (pickingDate) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = epochDay * MILLIS_PER_DAY)
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { epochDay = (it / MILLIS_PER_DAY).toInt() }
                    pickingDate = false
                }) { Text(stringResource(Res.string.action_ok)) }
            },
            dismissButton = { TextButton(onClick = { pickingDate = false }) { Text(stringResource(Res.string.action_cancel)) } },
        ) { DatePicker(pickerState) }
    }
}

private const val MILLIS_PER_DAY = 86_400_000L

@FoundationPreviews
@Composable
private fun RecipePortionSheetPreview() = NutriTheme {
    val today = LocalDate(2026, 12, 5)
    RecipePortionSheet(
        PortionTarget(sampleVersion(name = "Borscht"), LocalDate(2026, 12, 3), 250.0, today, Meal.LUNCH, DisplayUnit.G),
        initialMeal = Meal.LUNCH, initialDate = today, onLog = { _, _, _ -> }, onDismiss = {},
    )
}
