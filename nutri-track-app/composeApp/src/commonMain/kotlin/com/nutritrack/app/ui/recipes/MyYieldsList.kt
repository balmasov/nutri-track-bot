package com.nutritrack.app.ui.recipes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nutritrack.app.core.AppCore
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.core.rememberDataVersion
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_cancel
import com.nutritrack.app.resources.action_delete
import com.nutritrack.app.resources.action_edit
import com.nutritrack.app.resources.action_save
import com.nutritrack.app.resources.ic_more_vert
import com.nutritrack.app.resources.my_yield_edit_hint
import com.nutritrack.app.resources.my_yield_edit_measured_first
import com.nutritrack.app.resources.my_yield_edit_title
import com.nutritrack.app.resources.my_yield_factor_label
import com.nutritrack.app.resources.my_yield_measured
import com.nutritrack.app.resources.my_yield_typed
import com.nutritrack.app.resources.my_yield_typed_unused
import com.nutritrack.app.resources.my_yields_empty
import com.nutritrack.app.resources.recipe_yield_factor
import com.nutritrack.app.resources.saved_meal_actions
import com.nutritrack.app.resources.snackbar_deleted
import com.nutritrack.app.resources.snackbar_yield_saved
import com.nutritrack.app.ui.components.AmountField
import com.nutritrack.app.ui.components.AmountFieldState
import com.nutritrack.app.ui.components.NutriListRow
import com.nutritrack.app.ui.components.RowActionButton
import com.nutritrack.app.ui.components.UndoSnackbar
import com.nutritrack.app.ui.components.rememberUndoSnackbar
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.shared.food.rawcooked.MyYieldsService.MyYield
import com.nutritrack.shared.food.rawcooked.YieldFactor
import com.nutritrack.shared.food.rawcooked.YieldFactors
import com.nutritrack.shared.food.rawcooked.YieldMath
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** A row of My yields: the factor and the day of its latest change, in the diary's time zone. */
internal data class MyYieldRow(val yield: MyYield, val day: LocalDate?)

/**
 * The My yields tab of Recipes (UX foundation 8.3): every food with a cooking factor of the user's, the factor in
 * use and where it comes from (measured when a one-ingredient recipe was cooked, or typed). Edit types a factor;
 * Delete forgets the food's factors. Both can be undone.
 */
@Composable
internal fun MyYieldsList(contentPadding: PaddingValues) {
    val app = LocalAppCore.current
    val format = LocalFormatters.current
    val version by rememberDataVersion()
    val rows by produceState<List<MyYieldRow>?>(null, version) {
        value = app.io {
            val zone = profiles.get().zone
            myYields.list().map { MyYieldRow(it, it.factor.at?.toLocalDateTime(zone)?.date) }
        }
    }
    val undo = rememberUndoSnackbar()
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    val list = rows ?: return

    if (list.isEmpty()) {
        RecipesEmptyStateText(stringResource(Res.string.my_yields_empty))
    } else {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
            items(list, key = { it.yield.foodId }) { row ->
                MyYieldListRow(row, onEdit = { editing = row.yield.foodId }, onDelete = { app.forgetYield(undo, row.yield) })
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }

    editing?.let { id ->
        val row = list.firstOrNull { it.yield.foodId == id }
        if (row == null) {
            editing = null
        } else {
            YieldFactorDialog(
                name = row.yield.name,
                initial = row.yield.typed ?: row.yield.factor.factor,
                measuredFirst = row.yield.measuredCount > 0,
                onSave = { factor -> editing = null; app.typeYield(undo, row.yield, factor, format.numbers.decimal(factor, 2)) },
                onDismiss = { editing = null },
            )
        }
    }
}

private fun AppCore.forgetYield(undo: UndoSnackbar, y: MyYield) {
    scope.launch {
        val snapshot = io { myYields.delete(y.foodId) } ?: return@launch
        changed()
        if (undo.show(getString(Res.string.snackbar_deleted, y.name))) {
            io { myYields.restore(snapshot) }
            changed()
        }
    }
}

/** [number] is the factor as shown, "2.8". */
private fun AppCore.typeYield(undo: UndoSnackbar, y: MyYield, factor: Double, number: String) {
    scope.launch {
        val snapshot = io { myYields.setTyped(y.foodId, factor) } ?: return@launch
        changed()
        val shown = getString(Res.string.recipe_yield_factor, number)
        if (undo.show(getString(Res.string.snackbar_yield_saved, y.name, shown))) {
            io { myYields.restore(snapshot) }
            changed()
        }
    }
}

/** "×2.5": a factor to two decimals, as in recipe results. */
@Composable
private fun factorText(value: Double): String =
    stringResource(Res.string.recipe_yield_factor, LocalFormatters.current.numbers.decimal(value, 2))

@Composable
private fun MyYieldListRow(row: MyYieldRow, onEdit: () -> Unit, onDelete: () -> Unit) {
    val format = LocalFormatters.current
    val y = row.yield
    var menu by remember { mutableStateOf(false) }
    val editLabel = stringResource(Res.string.action_edit)
    val deleteLabel = stringResource(Res.string.action_delete)
    val day = row.day?.let { format.dates.shortDate(it) } ?: "–"
    val source = when (y.factor.source) {
        YieldFactor.Source.MEASURED -> stringResource(Res.string.my_yield_measured, day, y.measuredCount)
        else -> stringResource(Res.string.my_yield_typed, day)
    }
    val unused = y.typed?.takeIf { !y.typedInUse }?.let { stringResource(Res.string.my_yield_typed_unused, factorText(it)) }
    NutriListRow(
        headline = y.name,
        supporting = listOfNotNull(source, unused).joinToString("\n"),
        value = factorText(y.factor.factor),
        onClick = onEdit,
        modifier = Modifier.semantics {
            customActions = listOf(
                CustomAccessibilityAction(editLabel) { onEdit(); true },
                CustomAccessibilityAction(deleteLabel) { onDelete(); true },
            )
        },
        trailingAction = {
            Box {
                RowActionButton(
                    painterResource(Res.drawable.ic_more_vert),
                    stringResource(Res.string.saved_meal_actions, y.name),
                    onClick = { menu = true },
                )
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(editLabel) }, onClick = { menu = false; onEdit() })
                    DropdownMenuItem(text = { Text(deleteLabel) }, onClick = { menu = false; onDelete() })
                }
            }
        },
    )
}

/**
 * Types a factor for one food: prefilled with [initial] (the one in use; null: empty), saved only within the
 * plausible range, which is shown. [measuredFirst]: the food has measured cooks, which still come first.
 */
@Composable
internal fun YieldFactorDialog(name: String, initial: Double?, measuredFirst: Boolean, onSave: (Double) -> Unit, onDismiss: () -> Unit) {
    val format = LocalFormatters.current
    val state = remember(name) {
        AmountFieldState(initial?.let { format.numbers.decimal(it, 2, grouping = false) }.orEmpty())
    }
    val factor = state.amount?.takeIf { YieldFactors.plausible(it) }
    val hint = stringResource(
        Res.string.my_yield_edit_hint,
        format.numbers.decimal(YieldMath.MIN_YIELD, 2),
        format.numbers.decimal(YieldMath.MAX_YIELD, 2),
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.my_yield_edit_title, name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AmountField(
                    state = state,
                    unitSymbol = "",
                    label = stringResource(Res.string.my_yield_factor_label),
                    errorText = if (state.amount != null && factor == null) hint else null,
                    onDone = { factor?.let(onSave) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (measuredFirst) {
                    Text(
                        stringResource(Res.string.my_yield_edit_measured_first),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { factor?.let(onSave) }, enabled = factor != null) { Text(stringResource(Res.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) } },
    )
}
