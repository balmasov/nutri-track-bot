package com.nutritrack.app.ui.diary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_cancel
import com.nutritrack.app.resources.action_edit
import com.nutritrack.app.resources.action_undo
import com.nutritrack.app.resources.plan_field_grams
import com.nutritrack.app.resources.plan_withdrawn_by_coach
import com.nutritrack.app.resources.planned_ate
import com.nutritrack.app.resources.planned_eaten
import com.nutritrack.app.resources.planned_edit_title
import com.nutritrack.app.resources.planned_label
import com.nutritrack.app.resources.planned_log
import com.nutritrack.app.resources.planned_skip
import com.nutritrack.app.resources.planned_skipped
import com.nutritrack.app.resources.planned_targets_hint
import com.nutritrack.app.ui.format.AmountParser
import com.nutritrack.app.ui.format.Formatters
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.plans.macrosText
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.shared.p2.P2Plans
import com.nutritrack.shared.p2.PlanEdits
import com.nutritrack.shared.p2.envelope.Macros
import com.nutritrack.shared.p2.envelope.PlanBody
import com.nutritrack.shared.p2.envelope.PlanDish

/** "Oatmeal, dry 60 g · Banana 120 g" */
internal fun dishesText(dishes: List<PlanDish>, format: Formatters): String =
    dishes.joinToString(" · ") { "${it.name} ${format.withUnit(format.macro(it.grams), format.units.gram)}" }

/**
 * A planned meal inside a diary meal (UX 3.1): set apart from the logged entries, with "Ate as planned" (one
 * action, one Undo), Edit (other amounts first) and Skip. A meal the plan gives as targets only says them.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlannedBlock(
    planned: P2Plans.PlannedMeal,
    enabled: Boolean,
    onAte: () -> Unit,
    onEdit: () -> Unit,
    onSkip: () -> Unit,
    onUndo: () -> Unit,
) {
    val format = LocalFormatters.current
    val dishes = planned.kind == PlanBody.DISHES
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            val what = if (dishes) dishesText(planned.dishes, format) else macrosText(planned.targets ?: Macros(), format)
            Text(stringResource(Res.string.planned_label, what), style = MaterialTheme.typography.bodyMedium)
            when (planned.state) {
                P2Plans.MealState.PLANNED -> if (dishes) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onAte, enabled = enabled) { Text(stringResource(Res.string.planned_ate)) }
                        TextButton(onClick = onEdit, enabled = enabled) { Text(stringResource(Res.string.action_edit)) }
                        TextButton(onClick = onSkip, enabled = enabled) { Text(stringResource(Res.string.planned_skip)) }
                    }
                } else {
                    Text(stringResource(Res.string.planned_targets_hint), style = MaterialTheme.typography.bodySmall)
                }
                P2Plans.MealState.EATEN, P2Plans.MealState.SKIPPED -> Row(verticalAlignment = Alignment.CenterVertically) {
                    val done = if (planned.state == P2Plans.MealState.EATEN) Res.string.planned_eaten else Res.string.planned_skipped
                    Text(stringResource(done), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = onUndo, enabled = enabled) { Text(stringResource(Res.string.action_undo)) }
                }
            }
            planned.withdrawnOn?.let {
                Text(
                    stringResource(Res.string.plan_withdrawn_by_coach, format.dates.shortDate(it)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }
}

/** Edit before logging: each planned dish with its amount; a dish can be left out. */
@Composable
internal fun PlannedEditDialog(
    mealName: String,
    dishes: List<PlanDish>,
    onLog: (List<PlanDish>) -> Unit,
    onDismiss: () -> Unit,
) {
    val format = LocalFormatters.current
    val checked = remember { mutableStateListOf(*Array(dishes.size) { true }) }
    val grams = remember { mutableStateListOf(*Array(dishes.size) { format.numbers.decimal(dishes[it].grams, 1, grouping = false) }) }
    val chosen = dishes.indices.mapNotNull { i ->
        if (!checked[i]) null else AmountParser.parse(grams[i])?.takeIf { it > 0 && it <= PlanEdits.MAX_GRAMS }?.let { dishes[i].copy(grams = it) }
    }
    val valid = dishes.indices.all { i -> !checked[i] || AmountParser.parse(grams[i])?.let { it > 0 && it <= PlanEdits.MAX_GRAMS } == true }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.planned_edit_title, mealName)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                dishes.forEachIndexed { i, dish ->
                    Row(
                        Modifier.fillMaxWidth().toggleable(value = checked[i], role = Role.Checkbox) { checked[i] = it },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = checked[i], onCheckedChange = null)
                        Text(dish.name, Modifier.padding(start = 8.dp))
                    }
                    if (checked[i]) {
                        OutlinedTextField(
                            value = grams[i],
                            onValueChange = { grams[i] = AmountParser.sanitize(it) },
                            label = { Text(stringResource(Res.string.plan_field_grams)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onLog(chosen) }, enabled = valid && chosen.isNotEmpty()) { Text(stringResource(Res.string.planned_log)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) } },
    )
}
