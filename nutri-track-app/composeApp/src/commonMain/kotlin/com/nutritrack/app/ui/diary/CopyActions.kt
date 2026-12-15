package com.nutritrack.app.ui.diary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.nutritrack.app.core.AppCore
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_cancel
import com.nutritrack.app.resources.action_ok
import com.nutritrack.app.resources.action_save
import com.nutritrack.app.resources.amount_date
import com.nutritrack.app.resources.copy_nothing_day
import com.nutritrack.app.resources.copy_nothing_meal
import com.nutritrack.app.resources.copy_same_meals
import com.nutritrack.app.resources.date_today
import com.nutritrack.app.resources.date_tomorrow
import com.nutritrack.app.resources.date_yesterday
import com.nutritrack.app.resources.entry_meal
import com.nutritrack.app.resources.label_name
import com.nutritrack.app.resources.save_meal_nothing
import com.nutritrack.app.resources.saved_meal_nothing_left
import com.nutritrack.app.resources.snackbar_copied
import com.nutritrack.app.resources.snackbar_deleted
import com.nutritrack.app.resources.snackbar_deleted_many
import com.nutritrack.app.resources.snackbar_logged
import com.nutritrack.app.resources.snackbar_meal_saved
import com.nutritrack.app.resources.snackbar_moved
import com.nutritrack.app.resources.snackbar_renamed
import com.nutritrack.app.ui.components.RelativeDay
import com.nutritrack.app.ui.components.UndoSnackbar
import com.nutritrack.app.ui.components.dateTitle
import com.nutritrack.app.ui.components.relativeDay
import com.nutritrack.app.ui.format.Formatters
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.diary.model.SavedMeal
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

/**
 * Copy, move, delete and "save as meal" for a meal, a day or chosen entries, and the saved meals (UX foundation
 * 8.3 "Copy and repeat", U8, U9). Each action shows a snackbar with Undo; when there was nothing to do it says so
 * and changes nothing. They run in the app scope, so leaving the screen keeps the change and its Undo.
 *
 * Copies keep the nutrient snapshots of the entries they copy (DiaryService.copy); a saved meal is logged with
 * the current values of its foods, as a repeat is.
 */
internal class CopyActions(
    private val app: AppCore,
    private val undo: UndoSnackbar,
    private val format: Formatters,
    private val today: () -> LocalDate,
) {
    /** "Copy from yesterday" (the day before [date]) into the same meal of [date]. */
    fun copyFromDayBefore(meal: Meal, date: LocalDate) = copyMeal(date.minus(1, DateTimeUnit.DAY), meal, date, meal)

    /** A meal of [from] to [to], into [toMeal] (null: the same meal). */
    fun copyMeal(from: LocalDate, meal: Meal, to: LocalDate, toMeal: Meal?) = app.scope.launch {
        val logged = app.io { diary.copy(from, meal, to, toMeal) }
        if (logged == null) {
            undo.inform(getString(Res.string.copy_nothing_meal, getString(DiaryTexts.mealName(meal)), dayLabel(from)))
        } else {
            copied(logged.entries.size, to, logged.batchId)
        }
    }

    /** "Copy day from…": the whole of [from], into the same meals of [to]. */
    fun copyDay(from: LocalDate, to: LocalDate) = app.scope.launch {
        val logged = app.io { diary.copy(from, null, to) }
        if (logged == null) undo.inform(getString(Res.string.copy_nothing_day, dayLabel(from)))
        else copied(logged.entries.size, to, logged.batchId)
    }

    fun copyEntries(ids: Collection<Long>, to: LocalDate, toMeal: Meal?) = app.scope.launch {
        val logged = app.io { diary.copyEntries(ids, to, toMeal) } ?: return@launch
        copied(logged.entries.size, to, logged.batchId)
    }

    private suspend fun copied(count: Int, to: LocalDate, batchId: Long) {
        app.changed()
        if (undo.show(getString(Res.string.snackbar_copied, count, dayLabel(to)))) {
            app.io { diary.undo(batchId) }
            app.changed()
        }
    }

    fun move(ids: Collection<Long>, to: LocalDate, toMeal: Meal?) = app.scope.launch {
        val before = app.io { diary.move(ids, to, toMeal) }
        if (before.isEmpty()) return@launch
        app.changed()
        if (undo.show(getString(Res.string.snackbar_moved, before.size, dayLabel(to)))) {
            app.io { diary.revert(before) }
            app.changed()
        }
    }

    fun delete(ids: Collection<Long>) = app.scope.launch {
        val before = app.io { diary.delete(ids) }
        if (before.isEmpty()) return@launch
        app.changed()
        if (undo.show(getString(Res.string.snackbar_deleted_many, before.size))) {
            app.io { diary.revert(before) }
            app.changed()
        }
    }

    /** Saves entries as a meal; Undo deletes the saved meal again. */
    fun saveAsMeal(ids: Collection<Long>, name: String) = app.scope.launch {
        val saved = app.io { diary.saveAsMeal(ids, name) }
        if (saved == null) {
            undo.inform(getString(Res.string.save_meal_nothing))
            return@launch
        }
        app.changed()
        if (undo.show(getString(Res.string.snackbar_meal_saved, saved.name))) {
            app.io { diary.deleteSavedMeal(saved.id) }
            app.changed()
        }
    }

    /** One tap: the saved meal into [meal] of [date]. */
    fun logSavedMeal(
        saved: SavedMeal,
        meal: Meal,
        date: LocalDate,
        onLogged: () -> Unit = {},
        onUndone: () -> Unit = {},
    ) = app.scope.launch {
        val logged = app.io { diary.logSavedMeal(saved.id, meal, date) }
        if (logged == null) {
            undo.inform(getString(Res.string.saved_meal_nothing_left))
            return@launch
        }
        app.changed()
        onLogged()
        if (undo.show(getString(Res.string.snackbar_logged, saved.name))) {
            app.io { diary.undo(logged.batchId) }
            app.changed()
            onUndone()
        }
    }

    fun rename(saved: SavedMeal, name: String) = app.scope.launch {
        if (!app.io { diary.renameSavedMeal(saved.id, name) }) return@launch
        app.changed()
        if (undo.show(getString(Res.string.snackbar_renamed, name.trim()))) {
            app.io { diary.renameSavedMeal(saved.id, saved.name) }
            app.changed()
        }
    }

    /** Deletes a saved meal; the entries logged from it keep their snapshots. Undo brings it back as it was. */
    fun deleteSavedMeal(saved: SavedMeal) = app.scope.launch {
        val deleted = app.io { diary.deleteSavedMeal(saved.id) } ?: return@launch
        app.changed()
        if (undo.show(getString(Res.string.snackbar_deleted, saved.name))) {
            app.io { diary.restoreSavedMeal(deleted) }
            app.changed()
        }
    }

    /** "Today", "Yesterday", "Tomorrow", otherwise "Sat, Dec 5". */
    private suspend fun dayLabel(date: LocalDate): String = when (relativeDay(date, today())) {
        RelativeDay.TODAY -> getString(Res.string.date_today)
        RelativeDay.YESTERDAY -> getString(Res.string.date_yesterday)
        RelativeDay.TOMORROW -> getString(Res.string.date_tomorrow)
        null -> format.dates.dayTitle(date)
    }
}

/** The saved meals with what logging each now would add up to (null when none of its foods is left). */
internal data class SavedMealRow(val meal: SavedMeal, val kcal: Double?, val loggable: Boolean)

internal fun NutriCore.savedMealRows(): List<SavedMealRow> = diary.savedMeals().map { saved ->
    val totals = diary.savedMealTotals(saved.id)
    SavedMealRow(saved, totals?.kcal, totals != null)
}

/**
 * Where copied or moved entries go: a day and a meal. [keepMeals] offers "Same meals" (each entry keeps its own
 * meal), the default when several meals may be involved.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CopyTargetDialog(
    title: String,
    confirm: String,
    initialDate: LocalDate,
    initialMeal: Meal?,
    keepMeals: Boolean,
    today: LocalDate,
    onConfirm: (LocalDate, Meal?) -> Unit,
    onDismiss: () -> Unit,
) {
    var epochDay by rememberSaveable { mutableStateOf(initialDate.epochDay()) }
    var mealName by rememberSaveable { mutableStateOf(initialMeal?.name) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val date = epochDayToDate(epochDay.toLong())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(Res.string.amount_date), style = MaterialTheme.typography.labelLarge)
                OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(dateTitle(date, today))
                }
                Text(stringResource(Res.string.entry_meal), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (keepMeals) {
                        FilterChip(
                            selected = mealName == null,
                            onClick = { mealName = null },
                            label = { Text(stringResource(Res.string.copy_same_meals)) },
                        )
                    }
                    Meal.entries.forEach { m ->
                        FilterChip(
                            selected = mealName == m.name,
                            onClick = { mealName = m.name },
                            label = { Text(stringResource(DiaryTexts.mealName(m))) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(date, mealName?.let(Meal::valueOf)) }) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) } },
    )
    if (picking) {
        DayPickerDialog(date, onPick = { epochDay = it.epochDay(); picking = false }, onDismiss = { picking = false })
    }
}

/** The calendar as a dialog: one day. [title] says what the day is for ("Copy day from"); null: "Select date". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DayPickerDialog(initial: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit, title: String? = null) {
    val pickerState = rememberDatePickerState(initialSelectedDateMillis = initial.epochDay() * MILLIS_IN_DAY)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                pickerState.selectedDateMillis?.let { onPick(epochDayToDate(it / MILLIS_IN_DAY)) } ?: onDismiss()
            }) { Text(stringResource(Res.string.action_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) } },
    ) {
        if (title == null) {
            DatePicker(pickerState)
        } else {
            DatePicker(
                pickerState,
                title = { Text(title, Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)) },
            )
        }
    }
}

/**
 * A name for a saved meal (save as meal, rename). The field has the focus with its text selected, so typing
 * replaces the suggestion. Save is off while the name is blank.
 */
@Composable
internal fun MealNameDialog(title: String, initialName: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var field by remember { mutableStateOf(TextFieldValue(initialName, TextRange(0, initialName.length))) }
    val name = field.text
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = field,
                onValueChange = { field = it },
                label = { Text(stringResource(Res.string.label_name)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (name.isNotBlank()) onSave(name.trim()) }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(name.trim()) }, enabled = name.isNotBlank()) {
                Text(stringResource(Res.string.action_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) } },
    )
}

private const val MILLIS_IN_DAY = 86_400_000L
