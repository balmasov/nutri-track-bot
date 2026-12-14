package com.nutritrack.app.ui.addfood

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.amount_log
import com.nutritrack.app.resources.entry_meal
import com.nutritrack.app.resources.macro_carbs
import com.nutritrack.app.resources.macro_fat
import com.nutritrack.app.resources.macro_protein
import com.nutritrack.app.resources.nutrient_calories
import com.nutritrack.app.resources.quick_add_kcal_required
import com.nutritrack.app.resources.quick_add_macros_optional
import com.nutritrack.app.resources.quick_add_title
import com.nutritrack.app.ui.components.AmountField
import com.nutritrack.app.ui.components.AmountFieldState
import com.nutritrack.app.ui.diary.DiaryTexts
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.shared.diary.input.ParsedInput
import com.nutritrack.shared.diary.model.Meal
import org.jetbrains.compose.resources.stringResource

/** Quick add (U7): calories, and protein, fat and carbs if the user knows them. Only kcal is required. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuickAddSheet(
    initialMeal: Meal,
    onLog: (ParsedInput.QuickAdd, Meal) -> Unit,
    onDismiss: () -> Unit,
    initial: ParsedInput.QuickAdd? = null,
) {
    val format = LocalFormatters.current
    val kcal = rememberSaveable(saver = AmountFieldState.Saver) { AmountFieldState(inputText(initial?.kcal)) }
    val protein = rememberSaveable(saver = AmountFieldState.Saver) { AmountFieldState(inputText(initial?.protein)) }
    val fat = rememberSaveable(saver = AmountFieldState.Saver) { AmountFieldState(inputText(initial?.fat)) }
    val carbs = rememberSaveable(saver = AmountFieldState.Saver) { AmountFieldState(inputText(initial?.carbs)) }
    var meal by rememberSaveable { mutableStateOf(initialMeal) }
    val focus = remember { FocusRequester() }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    val kcalValue = kcal.amount
    val valid = kcalValue != null && kcalValue > 0 && !protein.isError && !fat.isError && !carbs.isError
    val log = {
        if (valid && kcalValue != null) onLog(ParsedInput.QuickAdd(kcalValue, protein.amount, fat.amount, carbs.amount), meal)
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 16.dp).navigationBarsPadding().imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(Res.string.quick_add_title), style = MaterialTheme.typography.titleLarge)
            AmountField(
                state = kcal,
                unitSymbol = format.units.kcal,
                label = stringResource(Res.string.nutrient_calories),
                errorText = if (kcal.text.isNotEmpty() && kcalValue == 0.0) stringResource(Res.string.quick_add_kcal_required) else null,
                imeAction = ImeAction.Next,
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            Text(
                stringResource(Res.string.quick_add_macros_optional),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AmountField(protein, format.units.gram, Modifier.weight(1f), label = stringResource(Res.string.macro_protein), imeAction = ImeAction.Next)
                AmountField(fat, format.units.gram, Modifier.weight(1f), label = stringResource(Res.string.macro_fat), imeAction = ImeAction.Next)
                AmountField(carbs, format.units.gram, Modifier.weight(1f), label = stringResource(Res.string.macro_carbs), onDone = log)
            }
            Text(stringResource(Res.string.entry_meal), style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Meal.entries.forEach { m ->
                    FilterChip(selected = m == meal, onClick = { meal = m }, label = { Text(stringResource(DiaryTexts.mealName(m))) })
                }
            }
            Button(onClick = log, enabled = valid, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.amount_log))
            }
        }
    }
}

/** A typed value ("+350 p20") back in a field: 20.0 is "20", 12.5 is "12.5" (the field takes "." or ","). */
internal fun inputText(value: Double?): String = when {
    value == null -> ""
    value % 1.0 == 0.0 -> value.toLong().toString()
    else -> value.toString()
}
