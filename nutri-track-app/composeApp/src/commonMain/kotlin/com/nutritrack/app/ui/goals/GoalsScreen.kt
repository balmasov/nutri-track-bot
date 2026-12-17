package com.nutritrack.app.ui.goals

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.goals_adds_up_to
import com.nutritrack.app.resources.goals_calculator_hint
import com.nutritrack.app.resources.goals_calculator_link
import com.nutritrack.app.resources.goals_error_max
import com.nutritrack.app.resources.goals_macros_in
import com.nutritrack.app.resources.goals_optional
import com.nutritrack.app.resources.goals_percent_needs_kcal
import com.nutritrack.app.resources.goals_percent_symbol
import com.nutritrack.app.resources.goals_percent_total
import com.nutritrack.app.resources.goals_save
import com.nutritrack.app.resources.goals_set_by_coach
import com.nutritrack.app.resources.goals_switch_clears
import com.nutritrack.app.resources.goals_title
import com.nutritrack.app.resources.goals_unit_grams
import com.nutritrack.app.resources.goals_unit_percent
import com.nutritrack.app.resources.macro_carbs
import com.nutritrack.app.resources.macro_fat
import com.nutritrack.app.resources.macro_protein
import com.nutritrack.app.resources.nutrient_calories
import com.nutritrack.app.ui.components.AmountField
import com.nutritrack.app.ui.components.AmountFieldState
import com.nutritrack.app.ui.components.FoundationPreviews
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.components.PreviewSurface
import com.nutritrack.app.ui.format.Formatters
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.goals.GoalsForm.Field
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.app.ui.theme.tabular
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.goals.DailyGoals
import com.nutritrack.shared.goals.GoalSetter
import com.nutritrack.shared.goals.MacroUnit
import org.jetbrains.compose.resources.StringResource

/** The USDA DRI calculator (UX 3.6): the app has no body data, so it links out instead of suggesting a goal. */
const val USDA_CALCULATOR_URL = "https://www.nal.usda.gov/human-nutrition-and-food-safety/dri-calculator"

/** What the Goals screen loads. */
data class GoalsData(val goals: DailyGoals?, val lite: Boolean)

/** More → Goals (UX 3.6): loads the goal, saves it, and goes back (which also refreshes the diary). */
@Composable
fun GoalsScreen(onBack: () -> Unit) {
    val app = LocalAppCore.current
    val data by produceState<GoalsData?>(null) {
        value = app.io { GoalsData(goals.forDate(diary.today()), profiles.get().lite) }
    }
    GoalsContent(
        data = data,
        onBack = onBack,
        onSave = { goals -> app.write({ this.goals.save(goals) }, after = onBack) },
    )
}

/**
 * The Goals screen without data access: [data] null while loading. Fields keep what the user typed; the other
 * macro form, "adds up to" and the percent total are information, never errors.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoalsContent(data: GoalsData?, onBack: () -> Unit, onSave: (DailyGoals) -> Unit) {
    Scaffold(
        topBar = { NutriTopAppBar(title = stringResource(Res.string.goals_title), onBack = onBack) },
    ) { innerPadding ->
        if (data == null) {
            Column(Modifier.fillMaxSize().padding(innerPadding), horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(Modifier.padding(32.dp))
            }
        } else {
            GoalsFields(data, onSave, Modifier.padding(innerPadding))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GoalsFields(data: GoalsData, onSave: (DailyGoals) -> Unit, modifier: Modifier) {
    val format = LocalFormatters.current
    val uriHandler = LocalUriHandler.current
    val initial = remember(data) { GoalsForm.of(data.goals) }
    val readOnly = data.goals?.setBy == GoalSetter.COACH
    fun text(value: Double?) = format.amountForInput(value, DisplayUnit.G)
    val kcal = rememberSaveable(saver = AmountFieldState.Saver) { AmountFieldState(text(initial.kcal)) }
    val protein = rememberSaveable(saver = AmountFieldState.Saver) { AmountFieldState(text(initial.protein)) }
    val fat = rememberSaveable(saver = AmountFieldState.Saver) { AmountFieldState(text(initial.fat)) }
    val carbs = rememberSaveable(saver = AmountFieldState.Saver) { AmountFieldState(text(initial.carbs)) }
    var unit by rememberSaveable { mutableStateOf(initial.unit) }

    val form = GoalsForm(
        kcal = kcal.amount, unit = unit, protein = protein.amount, fat = fat.amount, carbs = carbs.amount,
        typedError = kcal.isError || protein.isError || fat.isError || carbs.isError,
    )
    val percentSymbol = stringResource(Res.string.goals_percent_symbol)
    val macroSymbol = if (unit == MacroUnit.GRAMS) format.units.gram else percentSymbol
    val maxError = { field: Field ->
        if (field in form.outOfRange) {
            val max = if (field == Field.KCAL) format.kcalWithUnit(DailyGoals.KCAL_MAX)
            else format.withUnit(format.numbers.whole(GoalsForm.macroMax(unit)), macroSymbol)
            max
        } else {
            null
        }
    }
    val other = if (unit == MacroUnit.GRAMS) MacroUnit.PERCENT else MacroUnit.GRAMS

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (readOnly) {
            Text(stringResource(Res.string.goals_set_by_coach), style = MaterialTheme.typography.bodyMedium)
        } else {
            Text(
                stringResource(Res.string.goals_optional),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AmountField(
            state = kcal,
            unitSymbol = format.units.kcal,
            label = stringResource(Res.string.nutrient_calories),
            errorText = maxError(Field.KCAL)?.let { stringResource(Res.string.goals_error_max, it) },
            enabled = !readOnly,
            imeAction = ImeAction.Next,
            modifier = Modifier.fillMaxWidth(),
        )

        Text(stringResource(Res.string.goals_macros_in), style = MaterialTheme.typography.labelLarge)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf(MacroUnit.GRAMS to Res.string.goals_unit_grams, MacroUnit.PERCENT to Res.string.goals_unit_percent)
                .forEachIndexed { index, (option, label) ->
                    SegmentedButton(
                        selected = unit == option,
                        onClick = {
                            if (unit != option) {
                                val switched = form.switchTo(option)
                                protein.updateText(text(switched.protein))
                                fat.updateText(text(switched.fat))
                                carbs.updateText(text(switched.carbs))
                                unit = option
                            }
                        },
                        shape = SegmentedButtonDefaults.itemShape(index, 2),
                        enabled = !readOnly,
                        label = { Text(stringResource(label)) },
                    )
                }
        }
        if (!readOnly && form.losesValuesOn(other)) {
            Hint(stringResource(Res.string.goals_switch_clears))
        }

        val macros = buildList {
            add(Triple(Field.PROTEIN, protein, Res.string.macro_protein))
            if (!data.lite) { // lite mode shows kcal and protein only
                add(Triple(Field.FAT, fat, Res.string.macro_fat))
                add(Triple(Field.CARBS, carbs, Res.string.macro_carbs))
            }
        }
        macros.forEachIndexed { i, (field, state, label) ->
            MacroRow(
                state = state,
                label = label,
                unitSymbol = macroSymbol,
                derived = derivedText(form, field, format, percentSymbol),
                errorText = maxError(field)?.let { stringResource(Res.string.goals_error_max, it) },
                enabled = !readOnly,
                last = i == macros.lastIndex,
            )
        }
        if (unit == MacroUnit.PERCENT && form.kcal == null && listOf(form.protein, form.fat, form.carbs).any { it != null }) {
            Hint(stringResource(Res.string.goals_percent_needs_kcal))
        }
        form.addsUpToKcal?.let { Info(stringResource(Res.string.goals_adds_up_to, format.kcalWithUnit(it))) }
        form.percentTotal?.let {
            Info(stringResource(Res.string.goals_percent_total, format.withUnit(format.numbers.decimal(it), percentSymbol)))
        }

        if (!readOnly) {
            Button(onClick = { onSave(form.goals) }, enabled = form.canSave, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.goals_save))
            }
        }
        Column {
            Hint(stringResource(Res.string.goals_calculator_hint))
            TextButton(onClick = { uriHandler.openUri(USDA_CALCULATOR_URL) }) {
                Text(stringResource(Res.string.goals_calculator_link))
            }
        }
    }
}

/** The other form of a macro, shown beside its field: "28 %" in grams mode, "140 g" in percent mode. */
private fun derivedText(form: GoalsForm, field: Field, format: Formatters, percentSymbol: String): String? {
    val value = form.derived(field) ?: return null
    return if (form.unit == MacroUnit.GRAMS) format.withUnit(format.numbers.whole(value), percentSymbol)
    else format.macroWithUnit(value)
}

@Composable
private fun MacroRow(
    state: AmountFieldState,
    label: StringResource,
    unitSymbol: String,
    derived: String?,
    errorText: String?,
    enabled: Boolean,
    last: Boolean,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AmountField(
            state = state,
            unitSymbol = unitSymbol,
            label = stringResource(label),
            errorText = errorText,
            enabled = enabled,
            imeAction = if (last) ImeAction.Done else ImeAction.Next,
            modifier = Modifier.weight(1f),
        )
        Text(
            derived ?: "",
            style = MaterialTheme.typography.bodyMedium.tabular,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
            modifier = Modifier.widthIn(min = 64.dp),
        )
    }
}

@Composable
private fun Hint(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun Info(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium.tabular)

@FoundationPreviews
@Composable
private fun GoalsScreenPreview() = PreviewSurface {
    GoalsContent(
        data = GoalsData(DailyGoals.grams(2000.0, 140.0, 70.0, 200.0), lite = false),
        onBack = {},
        onSave = {},
    )
}

@FoundationPreviews
@Composable
private fun GoalsScreenPercentPreview() = PreviewSurface {
    GoalsContent(data = GoalsData(DailyGoals.percent(2000.0, 30.0, 30.0, 40.0), lite = false), onBack = {}, onSave = {})
}
