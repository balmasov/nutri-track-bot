package com.nutritrack.app.ui.students

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nutritrack.app.core.AppCore
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_cancel
import com.nutritrack.app.resources.action_delete
import com.nutritrack.app.resources.action_edit
import com.nutritrack.app.resources.clear_meal
import com.nutritrack.app.resources.copy_failed
import com.nutritrack.app.resources.copy_named
import com.nutritrack.app.resources.diary_incomplete_note
import com.nutritrack.app.resources.diary_meal_menu
import com.nutritrack.app.resources.diary_quick_add_name
import com.nutritrack.app.resources.entries_count
import com.nutritrack.app.resources.ic_add
import com.nutritrack.app.resources.ic_close
import com.nutritrack.app.resources.entry_delete_named
import com.nutritrack.app.resources.ic_delete
import com.nutritrack.app.resources.ic_more_vert
import com.nutritrack.app.resources.not_applied_add
import com.nutritrack.app.resources.not_applied_change
import com.nutritrack.app.resources.not_applied_close
import com.nutritrack.app.resources.not_applied_date
import com.nutritrack.app.resources.not_applied_delete
import com.nutritrack.app.resources.not_applied_entry
import com.nutritrack.app.resources.not_applied_gone
import com.nutritrack.app.resources.not_applied_invalid
import com.nutritrack.app.resources.not_applied_permission
import com.nutritrack.app.resources.preview_entries
import com.nutritrack.app.resources.snackbar_deleted
import com.nutritrack.app.resources.snackbar_meal_cleared
import com.nutritrack.app.resources.student_apply_template
import com.nutritrack.app.resources.student_copied_own
import com.nutritrack.app.resources.student_copy_own_day
import com.nutritrack.app.resources.student_edit_hint
import com.nutritrack.app.resources.student_edit_refused
import com.nutritrack.app.resources.student_edit_sending
import com.nutritrack.app.resources.student_not_applied_title
import com.nutritrack.app.resources.student_own_day_empty
import com.nutritrack.app.resources.student_template_pick
import com.nutritrack.app.resources.student_templates_none
import com.nutritrack.app.ui.addfood.loggedAmount
import com.nutritrack.app.ui.components.NutriListRow
import com.nutritrack.app.ui.components.RowActionButton
import com.nutritrack.app.ui.components.TopBarAction
import com.nutritrack.app.ui.components.UndoSnackbar
import com.nutritrack.app.ui.diary.DiaryTexts
import com.nutritrack.app.ui.diary.EntrySheetActions
import com.nutritrack.app.ui.diary.entryName
import com.nutritrack.app.ui.diary.nutrientsLine
import com.nutritrack.app.ui.format.Formatters
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.text.getPluralString
import com.nutritrack.app.ui.text.getString
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.app.ui.theme.tabular
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.diary.model.DiaryEntry
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.p2.ContactRole
import com.nutritrack.shared.p2.P2Copy
import com.nutritrack.shared.p2.P2Edits
import com.nutritrack.shared.p2.envelope.EditOp
import com.nutritrack.shared.p2.envelope.EditOutcome
import com.nutritrack.shared.templates.DayTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.painterResource
import com.nutritrack.app.resources.not_applied_more
import com.nutritrack.app.resources.not_applied_close_all

/**
 * What the coach does on a student's day (S5-03 part 4), each with its Undo. A change shows on the day at once and
 * is sent when its Undo is gone: until then nothing has left the phone, so Undo here sends nothing. They run in
 * the app scope: leaving the screen loses neither the change nor the Undo.
 */
internal class StudentEditActions(
    private val app: AppCore,
    private val undo: UndoSnackbar,
    private val format: Formatters,
    private val studentId: String,
    private val studentName: String,
) : EntrySheetActions {
    /** An entry of somebody else's diary: nothing to log again here. */
    override val logged: Boolean get() = false

    override fun isNew(entry: DiaryEntry): Boolean = entry.id == P2Edits.NEW_ENTRY

    private fun stage(message: suspend (P2Edits.Staged) -> String, change: NutriCore.() -> P2Edits.Staged?): Job = app.scope.launch {
        val (staged, allowed) = app.io { change() to (p2.sync.contact(studentId, ContactRole.STUDENT)?.mayEdit == true) }
        if (staged == null) {
            // Nothing to change is nothing to say; a student who turned editing off meanwhile is.
            if (!allowed) undo.inform(getString(Res.string.student_edit_refused, studentName))
            return@launch
        }
        app.changed()
        if (undo.show(message(staged))) {
            app.io { p2.edits.cancel(staged) }
        } else {
            withContext(Dispatchers.Default) { app.core.p2.edits.send(staged) }
        }
        app.changed()
    }

    override fun edit(entry: DiaryEntry, edit: DiaryService.EntryEdit, message: String) {
        stage({ message }) { p2.edits.save(studentId, entry, edit) }
    }

    override fun delete(entry: DiaryEntry) {
        stage({ getString(Res.string.snackbar_deleted, entry.description) }) { p2.edits.delete(studentId, listOf(entry)) }
    }

    fun clearMeal(meal: Meal, entries: List<DiaryEntry>) {
        stage({ getString(Res.string.snackbar_meal_cleared, getString(DiaryTexts.mealName(meal))) }) { p2.edits.delete(studentId, entries) }
    }

    /** "Copy a day from my diary": the coach's own day [from] is added to the student's day [to]. */
    fun copyOwnDay(from: LocalDate, to: LocalDate) {
        app.scope.launch {
            val source = app.io { p2.edits.own(P2Edits.Own.Day(from)) }
            if (source == null) {
                undo.inform(getString(Res.string.student_own_day_empty))
                return@launch
            }
            stage({
                val entries = getPluralString(Res.plurals.entries_count, source.entries, format.numbers.whole(source.entries.toDouble()))
                getString(Res.string.student_copied_own, studentName, entries)
            }) { p2.edits.write(listOf(studentId), p2.edits.plan(source, listOf(to)), replace = false) }
        }
    }

    fun dismiss(line: P2Edits.NotApplied) = app.write({ p2.edits.dismiss(line) })

    fun dismiss(lines: List<P2Edits.NotApplied>) = app.write({ p2.edits.dismiss(lines) })
}

/**
 * A student's day for a coach who may edit it: the day's totals, what the student's phone did not apply, and the
 * four meals as a day template shows them. A tap opens the edit sheet, the bin button of a row deletes (at once,
 * with Undo), every meal can be added to and cleared. An entry that is still on its way says "Sending…". "Copy to
 * my diary" stays: in each meal's menu, and on a long press of an entry.
 *
 * @param day null: the day has nothing yet
 */
@Composable
internal fun EditableStudentDay(
    day: P2Edits.EditedDay?,
    date: LocalDate,
    studentName: String,
    unit: DisplayUnit,
    onOpen: (DiaryEntry) -> Unit,
    onDelete: (DiaryEntry) -> Unit,
    onClear: (Meal, List<DiaryEntry>) -> Unit,
    onAddFood: (Meal) -> Unit,
    onQuickAdd: (Meal) -> Unit,
    onCopy: (P2Copy.What) -> Unit,
    onDismiss: (P2Edits.NotApplied) -> Unit,
    modifier: Modifier = Modifier,
    onDismissAll: (List<P2Edits.NotApplied>) -> Unit = {},
) {
    val format = LocalFormatters.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val lines = day?.lines.orEmpty()
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            if (day != null && lines.isNotEmpty()) {
                val d = day.day
                Text(nutrientsLine(format, Nutrients(d.kcal, d.protein, d.fat, d.carbs)), style = MaterialTheme.typography.bodyLarge.tabular)
                Text(stringResource(Res.string.preview_entries, d.entries), style = MaterialTheme.typography.bodySmall, color = muted)
                if (d.incomplete) Text(stringResource(Res.string.diary_incomplete_note), style = MaterialTheme.typography.bodySmall, color = muted)
            }
            Text(stringResource(Res.string.student_edit_hint, studentName), style = MaterialTheme.typography.bodySmall, color = muted)
        }
        if (day != null && day.notApplied.isNotEmpty()) NotAppliedCard(day.notApplied, studentName, onDismiss, onDismissAll, Modifier.padding(horizontal = 16.dp))
        Meal.entries.forEach { meal ->
            StudentMealCard(
                meal = meal,
                lines = lines.filter { it.entry.meal == meal },
                date = date,
                unit = unit,
                onOpen = onOpen,
                onDelete = onDelete,
                onClear = onClear,
                onAddFood = { onAddFood(meal) },
                onQuickAdd = { onQuickAdd(meal) },
                onCopy = onCopy,
            )
        }
    }
}

/** How many "not applied" lines a day shows one by one; the rest is a number, and "Close all" closes them all. */
internal const val NOT_APPLIED_SHOWN = 5

/**
 * What the student's phone did not apply, each line with its reason, until the coach closes it. With [otherDays] a
 * line says its day: that is the read-only day of a coach who may not edit (any more), which lists every day's lines
 * because the days ahead cannot be opened there.
 */
@Composable
internal fun NotAppliedCard(
    lines: List<P2Edits.NotApplied>,
    studentName: String,
    onDismiss: (P2Edits.NotApplied) -> Unit,
    onDismissAll: (List<P2Edits.NotApplied>) -> Unit,
    modifier: Modifier = Modifier,
    otherDays: Boolean = false,
) {
    Card(modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        val color = MaterialTheme.colorScheme.onErrorContainer
        val dates = LocalFormatters.current.dates
        Text(
            stringResource(Res.string.student_not_applied_title, studentName),
            style = MaterialTheme.typography.titleSmall,
            color = color,
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp).semantics { heading() },
        )
        lines.take(NOT_APPLIED_SHOWN).forEach { line ->
            key(line.id) {
                val what = notAppliedText(line)
                val text = line.date?.takeIf { otherDays }?.let { "${dates.shortDate(it)} · $what" } ?: what
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(text, style = MaterialTheme.typography.bodyMedium, color = color, modifier = Modifier.weight(1f).padding(vertical = 4.dp))
                    TopBarAction(Res.drawable.ic_close, "${stringResource(Res.string.not_applied_close)}: $text") { onDismiss(line) }
                }
            }
        }
        if (lines.size > NOT_APPLIED_SHOWN) {
            Text(
                stringResource(Res.string.not_applied_more, LocalFormatters.current.numbers.whole((lines.size - NOT_APPLIED_SHOWN).toDouble())),
                style = MaterialTheme.typography.bodyMedium,
                color = color,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        if (lines.size > 1) {
            TextButton(onClick = { onDismissAll(lines) }, modifier = Modifier.padding(horizontal = 4.dp)) {
                Text(stringResource(Res.string.not_applied_close_all), color = color)
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

/** "Not deleted: Porridge (the entry is no longer there)". */
@Composable
internal fun notAppliedText(line: P2Edits.NotApplied): String {
    val name = when (val n = line.name) {
        null -> stringResource(Res.string.not_applied_entry)
        DiaryService.QUICK_ADD_DESCRIPTION -> stringResource(Res.string.diary_quick_add_name)
        else -> n
    }
    val reason = stringResource(
        when (line.reason) {
            EditOutcome.ENTRY_GONE -> Res.string.not_applied_gone
            EditOutcome.PERMISSION_OFF -> Res.string.not_applied_permission
            EditOutcome.DATE_TOO_FAR -> Res.string.not_applied_date
            // A reason a newer app may send: said as what it is here.
            else -> Res.string.not_applied_invalid
        },
    )
    return stringResource(
        when (line.kind) {
            EditOp.ADD -> Res.string.not_applied_add
            EditOp.DELETE -> Res.string.not_applied_delete
            else -> Res.string.not_applied_change
        },
        name,
        reason,
    )
}

/** One meal of a student's day, for a coach who may edit it. */
@Composable
private fun StudentMealCard(
    meal: Meal,
    lines: List<P2Edits.Line>,
    date: LocalDate,
    unit: DisplayUnit,
    onOpen: (DiaryEntry) -> Unit,
    onDelete: (DiaryEntry) -> Unit,
    onClear: (Meal, List<DiaryEntry>) -> Unit,
    onAddFood: () -> Unit,
    onQuickAdd: () -> Unit,
    onCopy: (P2Copy.What) -> Unit,
) {
    val format = LocalFormatters.current
    var menu by remember { mutableStateOf(false) }
    val mealLabel = stringResource(DiaryTexts.mealName(meal))
    val editLabel = stringResource(Res.string.action_edit)
    val deleteLabel = stringResource(Res.string.action_delete)
    val sending = stringResource(Res.string.student_edit_sending)
    val copyMeal = stringResource(Res.string.copy_named, mealLabel)
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, end = 4.dp, top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(mealLabel, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).semantics { heading() })
            if (lines.isNotEmpty()) {
                val kcal = lines.mapNotNull { it.entry.kcal }.takeIf { it.isNotEmpty() }?.sum()
                Text(format.kcalWithUnit(kcal), style = MaterialTheme.typography.bodyMedium.tabular)
            }
            Box {
                TopBarAction(Res.drawable.ic_more_vert, stringResource(Res.string.diary_meal_menu, mealLabel)) { menu = true }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.diary_quick_add_name)) },
                        onClick = { menu = false; onQuickAdd() },
                    )
                    DropdownMenuItem(
                        text = { Text(copyMeal) },
                        onClick = { menu = false; onCopy(P2Copy.What.MealOf(date, meal)) },
                        // Only what the student's phone has sent can be copied; what is on its way is not there yet.
                        enabled = lines.any { it.index != null },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.clear_meal)) },
                        onClick = { menu = false; onClear(meal, lines.map { it.entry }) },
                        enabled = lines.any { it.entry.uid.isNotEmpty() },
                    )
                }
            }
        }
        lines.forEach { line ->
            val entry = line.entry
            // An entry that came without its name cannot be changed until the day arrives again.
            val editable = entry.uid.isNotEmpty()
            val index = line.index
            val name = entryName(entry)
            val copyLabel = stringResource(Res.string.copy_named, name)
            NutriListRow(
                headline = name,
                supporting = sending.takeIf { line.sending },
                value = format.kcalWithUnit(entry.kcal),
                valueSupporting = entry.grams?.let { loggedAmount(it, entry.servings, entry.amountUnit, unit) },
                // The bin: one tap deletes, the snackbar has the Undo; nothing is sent until the Undo is gone.
                trailingAction = if (!editable) {
                    null
                } else {
                    {
                        RowActionButton(
                            painterResource(Res.drawable.ic_delete),
                            stringResource(Res.string.entry_delete_named, name),
                            onClick = { onDelete(entry) },
                        )
                    }
                },
                onClick = if (editable) ({ onOpen(entry) }) else null,
                onLongClick = if (editable && index != null) ({ onCopy(P2Copy.What.Entry(date, index)) }) else null,
                onLongClickLabel = copyLabel,
                modifier = Modifier.semantics {
                    customActions = listOfNotNull(
                        CustomAccessibilityAction(editLabel) { onOpen(entry); true }.takeIf { editable },
                        CustomAccessibilityAction(deleteLabel) { onDelete(entry); true }.takeIf { editable },
                        index?.let { i -> CustomAccessibilityAction(copyLabel) { onCopy(P2Copy.What.Entry(date, i)); true } },
                    )
                },
            )
        }
        if (lines.isNotEmpty()) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
        TextButton(onClick = onAddFood, modifier = Modifier.padding(horizontal = 8.dp)) {
            Icon(painterResource(Res.drawable.ic_add), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(DiaryTexts.addToMeal(meal)))
        }
        Spacer(Modifier.height(4.dp))
    }
}

/** Under an editable day: what of the coach's own goes into it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CopyInButtons(onCopyOwnDay: () -> Unit, onApplyTemplate: () -> Unit, modifier: Modifier = Modifier) {
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedButton(onClick = onCopyOwnDay) { Text(stringResource(Res.string.student_copy_own_day)) }
        OutlinedButton(onClick = onApplyTemplate) { Text(stringResource(Res.string.student_apply_template)) }
    }
}

/** "Which template?": the coach's day templates, to apply one to the student's days. */
@Composable
internal fun TemplatePickDialog(templates: List<DayTemplate>, onPick: (DayTemplate) -> Unit, onDismiss: () -> Unit) {
    val format = LocalFormatters.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.student_template_pick)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (templates.isEmpty()) Text(stringResource(Res.string.student_templates_none))
                templates.forEach { template ->
                    NutriListRow(
                        headline = template.name,
                        supporting = template.description,
                        value = format.kcalWithUnit(template.totals.kcal),
                        // A template without items has nothing to apply.
                        onClick = if (template.items.isEmpty()) null else ({ onPick(template) }),
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) } },
    )
}
