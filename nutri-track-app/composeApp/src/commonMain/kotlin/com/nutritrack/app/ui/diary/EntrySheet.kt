package com.nutritrack.app.ui.diary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_delete
import com.nutritrack.app.resources.action_repeat
import com.nutritrack.app.resources.action_save
import com.nutritrack.app.resources.entry_meal
import com.nutritrack.app.resources.entry_undo_hint
import com.nutritrack.app.resources.entry_undo_log
import com.nutritrack.app.resources.snackbar_updated
import com.nutritrack.app.resources.unit_ml
import com.nutritrack.app.ui.addfood.WeighDialog
import com.nutritrack.app.ui.addfood.WeighDialogs
import com.nutritrack.app.ui.addfood.WeighInfo
import com.nutritrack.app.ui.addfood.WeighSection
import com.nutritrack.app.ui.addfood.weighInfo
import com.nutritrack.app.ui.components.AmountField
import com.nutritrack.app.ui.components.rememberAmountFieldState
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.theme.tabular
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.diary.model.DiaryEntry
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.rawcooked.WeighedAs
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Duration.Companion.minutes

/**
 * The entry sheet (UX foundation 3.1): change the amount or the meal, repeat, delete, and, within 5 minutes of
 * logging, undo the log itself. Every change shows an Undo snackbar.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun EntrySheet(
    entry: DiaryEntry,
    unit: DisplayUnit,
    actions: EntryActions,
    onDismiss: () -> Unit,
) {
    val app = LocalAppCore.current
    val format = LocalFormatters.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // A product measured by volume is edited in ml (its weight is unknown), anything else in the user's g or oz.
    val fieldUnit = if (entry.volume) DisplayUnit.G else unit
    val amount = rememberAmountFieldState(entry.grams, fieldUnit)
    var meal by rememberSaveable(entry.id) { mutableStateOf(entry.meal) }
    val canUndoLog = remember(entry.id) {
        app.core.clock.now() - entry.createdAt < DiaryService.UNDO_MINUTES.minutes
    }
    val name = entryName(entry)
    val updatedMessage = stringResource(Res.string.snackbar_updated, name)
    // Logged by dry/raw or cooked weight: the state can be changed too, converted with today's factor.
    var weighVersion by remember { mutableIntStateOf(0) }
    val weigh by produceState<WeighInfo?>(null, entry.id, weighVersion) {
        val foodId = entry.foodId
        val w = entry.weighed
        value = if (foodId == null || w == null) null else app.io { weighInfo(foodId, w.weighedAs) }
    }
    var weighedAsName by rememberSaveable(entry.id) { mutableStateOf(entry.weighed?.weighedAs?.name) }
    var weighDialog by rememberSaveable(entry.id) { mutableStateOf(WeighDialog.NONE) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 16.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(name, style = MaterialTheme.typography.titleLarge)
            // The preview follows the typed amount: the snapshot scales with the grams, as the domain does.
            val grams = amount.grams(fieldUnit)
            val old = entry.grams
            val info = weigh
            val weighedAs = weighedAsName?.let(WeighedAs::valueOf)
            val conversion = if (info != null && weighedAs != null) info.convert(grams ?: old, weighedAs) else null
            val preview = if (conversion != null) {
                conversion.total
            } else if (grams != null && old != null && old > 0) {
                val f = grams / old
                Nutrients(entry.kcal?.times(f), entry.protein?.times(f), entry.fat?.times(f), entry.carbs?.times(f))
            } else {
                Nutrients(entry.kcal, entry.protein, entry.fat, entry.carbs)
            }
            Text(nutrientsLine(format, preview), style = MaterialTheme.typography.bodyMedium.tabular)

            if (entry.grams != null) {
                AmountField(
                    state = amount,
                    unitSymbol = if (entry.volume) stringResource(Res.string.unit_ml) else format.units.of(unit),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (info != null && weighedAs != null) {
                WeighSection(
                    info = info,
                    name = name,
                    weighedAs = weighedAs,
                    grams = grams ?: old,
                    unit = unit,
                    onSwitch = { weighedAsName = it.name },
                    onEnterBoth = { weighDialog = WeighDialog.BOTH },
                    onTypeFactor = { weighDialog = WeighDialog.FACTOR },
                    onChange = null,
                )
            }

            Text(stringResource(Res.string.entry_meal), style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Meal.entries.forEach { m ->
                    FilterChip(
                        selected = m == meal,
                        onClick = { meal = m },
                        label = { Text(stringResource(DiaryTexts.mealName(m))) },
                    )
                }
            }

            val stateChanged = weighedAs != null && weighedAs != entry.weighed?.weighedAs
            // A switch to a state that cannot be converted (no factor any more) is not saved.
            val convertible = !stateChanged || conversion != null
            val changed = (meal != entry.meal || (grams != null && grams != entry.grams) || stateChanged) && convertible
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { actions.delete(entry); onDismiss() }) {
                    Text(stringResource(Res.string.action_delete))
                }
                OutlinedButton(onClick = { actions.repeat(entry.copy(meal = meal), entry.localDate); onDismiss() }) {
                    Text(stringResource(Res.string.action_repeat))
                }
                Button(
                    onClick = { actions.update(entry, grams, meal, updatedMessage, weighedAs); onDismiss() },
                    enabled = changed && !amount.isError,
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(Res.string.action_save)) }
            }
            if (canUndoLog) {
                Column {
                    TextButton(onClick = { actions.undoLog(entry); onDismiss() }) {
                        Text(stringResource(Res.string.entry_undo_log))
                    }
                    Text(
                        stringResource(Res.string.entry_undo_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
            }
        }
    }
    weigh?.let { info ->
        WeighDialogs(info, name, unit, weighDialog, onClose = { weighDialog = WeighDialog.NONE }, onSaved = { weighVersion++ })
    }
}
