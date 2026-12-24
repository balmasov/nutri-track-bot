package com.nutritrack.app.ui.templates

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_delete
import com.nutritrack.app.resources.action_edit
import com.nutritrack.app.resources.add_food_title
import com.nutritrack.app.resources.clear_meal
import com.nutritrack.app.resources.diary_incomplete_note
import com.nutritrack.app.resources.diary_meal_menu
import com.nutritrack.app.resources.diary_quick_add_name
import com.nutritrack.app.resources.entry_change_food
import com.nutritrack.app.resources.entry_edited_marker
import com.nutritrack.app.resources.ic_add
import com.nutritrack.app.resources.entry_delete_named
import com.nutritrack.app.resources.ic_delete
import com.nutritrack.app.resources.ic_more_vert
import com.nutritrack.app.resources.report_week_range
import com.nutritrack.app.resources.template_applied_line
import com.nutritrack.app.resources.template_apply_to_days
import com.nutritrack.app.resources.template_history_empty
import com.nutritrack.app.resources.template_history_left
import com.nutritrack.app.resources.template_history_removed
import com.nutritrack.app.resources.template_history_replaced
import com.nutritrack.app.resources.template_history_title
import com.nutritrack.app.resources.template_menu
import com.nutritrack.app.resources.template_name_and_description
import com.nutritrack.app.resources.template_no_items
import com.nutritrack.app.resources.template_remove_entries
import com.nutritrack.app.ui.addfood.FoodChooserScreen
import com.nutritrack.app.ui.addfood.amountText
import com.nutritrack.app.ui.addfood.loggedAmount
import com.nutritrack.app.ui.addfood.weighedAmount
import com.nutritrack.app.ui.components.NutriListRow
import com.nutritrack.app.ui.components.RowActionButton
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.components.TopBarAction
import com.nutritrack.app.ui.components.rememberUndoSnackbar
import com.nutritrack.app.ui.diary.DiaryTexts
import com.nutritrack.app.ui.diary.EntryDraft
import com.nutritrack.app.ui.diary.EntrySheet
import com.nutritrack.app.ui.diary.entryName
import com.nutritrack.app.ui.diary.nutrientsLine
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.app.ui.theme.tabular
import com.nutritrack.shared.diary.model.DiaryEntry
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.templates.DayTemplate
import com.nutritrack.shared.templates.TemplateApplication
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.painterResource
import com.nutritrack.app.resources.template_to_students
import androidx.compose.material3.OutlinedButton

/** What the editor shows: the template, its history, and how amounts and dates are written for this user. */
internal data class TemplateEditorState(
    val template: DayTemplate,
    val history: List<TemplateApplication>,
    val unit: DisplayUnit,
    val today: LocalDate,
    val zone: TimeZone,
)

/**
 * "Edit template" (S5-03 part 2): a template looks and is edited like a day. Its meals with their foods; the bin
 * button of a row deletes a food, at once and with Undo; a tap opens the same sheet a diary entry has (amount,
 * another food, calories and macros by hand, the meal); every meal can be cleared and added to. Below: where it was
 * applied, with "Remove these entries" for each time.
 *
 * @param onApply goes to the days the template is applied to
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun TemplateEditorScreen(
    state: TemplateEditorState,
    onBack: () -> Unit,
    onApply: () -> Unit,
    onToStudents: (() -> Unit)? = null,
) {
    val app = LocalAppCore.current
    val format = LocalFormatters.current
    val undo = rememberUndoSnackbar()
    val template = state.template
    val itemActions = remember(app, undo, template.id) { TemplateItemActions(app, undo, template.id) }
    val actions = remember(app, undo, format) { TemplateActions(app, undo, format) }
    // The item that is being edited or added, with what was changed so far; it outlives the sheet while a food is chosen.
    var draft by remember { mutableStateOf<EntryDraft?>(null) }
    // The search is open: for the item in the sheet ("Change food"), or for a new one in this meal.
    var choosing by remember { mutableStateOf<Choosing?>(null) }
    var naming by remember { mutableStateOf(false) }

    fun newDraft(meal: Meal) = EntryDraft(TemplateItemActions.newItem(meal), state.unit, format::amountText, format::valueForInput)

    choosing?.let { what ->
        BackHandler { choosing = null }
        FoodChooserScreen(
            onChosen = { target, weighed ->
                val open = when (what) {
                    Choosing.ForDraft -> draft
                    is Choosing.NewIn -> newDraft(what.meal)
                }
                open?.choose(target, weighed)
                draft = open
                choosing = null
            },
            onBack = { choosing = null },
            title = if (what is Choosing.NewIn) Res.string.add_food_title else Res.string.entry_change_food,
        )
        return
    }

    TemplateEditorContent(
        state = state,
        onBack = onBack,
        onApply = onApply,
        onToStudents = onToStudents,
        onName = { naming = true },
        onDeleteTemplate = { actions.delete(template) },
        onOpen = { draft = EntryDraft(it, state.unit, format::amountText, format::valueForInput) },
        onDelete = itemActions::delete,
        onClear = itemActions::clearMeal,
        onAddFood = { choosing = Choosing.NewIn(it) },
        onQuickAdd = { draft = newDraft(it) },
        onRemoveApplied = { actions.removeApplied(it) },
    )

    draft?.let { open ->
        EntrySheet(
            draft = open,
            unit = state.unit,
            actions = itemActions,
            onChangeFood = { choosing = Choosing.ForDraft },
            onDismiss = { draft = null },
        )
    }
    if (naming) {
        TemplateNameDialog(
            title = stringResource(Res.string.template_name_and_description),
            initialName = template.name,
            initialDescription = template.description.orEmpty(),
            onSave = { name, description ->
                naming = false
                if (name != template.name || description != template.description) actions.update(template, name, description)
            },
            onDismiss = { naming = false },
        )
    }
}

/**
 * The editor as it is drawn: the template's name and menu, its description and totals, "Apply to days…", the four
 * meals and the history. What a tap does is the caller's.
 */
@Composable
internal fun TemplateEditorContent(
    state: TemplateEditorState,
    onBack: () -> Unit,
    onApply: () -> Unit,
    onName: () -> Unit,
    onDeleteTemplate: () -> Unit,
    onOpen: (DiaryEntry) -> Unit,
    onDelete: (DiaryEntry) -> Unit,
    onClear: (Meal) -> Unit,
    onAddFood: (Meal) -> Unit,
    onQuickAdd: (Meal) -> Unit,
    onRemoveApplied: (TemplateApplication) -> Unit,
    onToStudents: (() -> Unit)? = null,
) {
    val format = LocalFormatters.current
    val template = state.template
    var menu by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            NutriTopAppBar(
                title = template.name,
                onBack = onBack,
                actions = {
                    Box {
                        TopBarAction(Res.drawable.ic_more_vert, stringResource(Res.string.template_menu)) { menu = true }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.template_name_and_description)) },
                                onClick = { menu = false; onName() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.action_delete)) },
                                // The screen closes by itself when its template is gone; Undo brings it back in the list.
                                onClick = { menu = false; onDeleteTemplate() },
                            )
                        }
                    }
                },
            )
        },
        snackbarHost = { NutriSnackbarHost() },
    ) { innerPadding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "summary") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    template.description?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    if (template.items.isEmpty()) {
                        Text(stringResource(Res.string.template_no_items), style = MaterialTheme.typography.bodyLarge)
                    } else {
                        val totals = template.totals
                        Text(
                            nutrientsLine(format, Nutrients(totals.kcal, totals.protein, totals.fat, totals.carbs)),
                            style = MaterialTheme.typography.bodyLarge.tabular,
                        )
                        if (totals.incomplete) {
                            // As the day says it: an item without a value makes the real total higher.
                            Text(
                                stringResource(Res.string.diary_incomplete_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Button(onClick = onApply, enabled = template.items.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(Res.string.template_apply_to_days))
                    }
                    // A coach with students (S5-03 part 4): the same template onto their days.
                    if (onToStudents != null) {
                        OutlinedButton(onClick = onToStudents, enabled = template.items.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(Res.string.template_to_students))
                        }
                    }
                }
            }
            Meal.entries.forEach { meal ->
                item(key = "meal-${meal.name}") {
                    TemplateMealCard(
                        meal = meal,
                        items = template.items.filter { it.meal == meal },
                        unit = state.unit,
                        onOpen = onOpen,
                        onDelete = onDelete,
                        onClear = { onClear(meal) },
                        onAddFood = { onAddFood(meal) },
                        onQuickAdd = { onQuickAdd(meal) },
                    )
                }
            }
            item(key = "history-title") {
                Text(
                    stringResource(Res.string.template_history_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp).semantics { heading() },
                )
            }
            if (state.history.isEmpty()) {
                item(key = "history-empty") {
                    Text(
                        stringResource(Res.string.template_history_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
            items(state.history, key = { "applied-${it.id}" }) { line ->
                HistoryLine(line, state.zone, state.today) { onRemoveApplied(line) }
            }
        }
    }
}

private sealed interface Choosing {
    data object ForDraft : Choosing
    data class NewIn(val meal: Meal) : Choosing
}

/** One meal of a template: as a meal of a day, without what only a day has (plans, copying, selecting). */
@Composable
private fun TemplateMealCard(
    meal: Meal,
    items: List<DiaryEntry>,
    unit: DisplayUnit,
    onOpen: (DiaryEntry) -> Unit,
    onDelete: (DiaryEntry) -> Unit,
    onClear: () -> Unit,
    onAddFood: () -> Unit,
    onQuickAdd: () -> Unit,
) {
    val format = LocalFormatters.current
    var menu by remember { mutableStateOf(false) }
    val mealLabel = stringResource(DiaryTexts.mealName(meal))
    val editLabel = stringResource(Res.string.action_edit)
    val deleteLabel = stringResource(Res.string.action_delete)
    val editedMarker = stringResource(Res.string.entry_edited_marker)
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
            if (items.isNotEmpty()) {
                val kcal = items.mapNotNull { it.kcal }.takeIf { it.isNotEmpty() }?.sum()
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
                        text = { Text(stringResource(Res.string.clear_meal)) },
                        onClick = { menu = false; onClear() },
                        enabled = items.isNotEmpty(),
                    )
                }
            }
        }
        items.forEach { item ->
            val name = entryName(item)
            NutriListRow(
                headline = name,
                supporting = editedMarker.takeIf { item.edited },
                value = format.kcalWithUnit(item.kcal),
                valueSupporting = item.grams?.let { grams ->
                    item.weighed?.let { weighedAmount(grams, it.state, unit) } ?: loggedAmount(grams, item.servings, item.amountUnit, unit)
                },
                // The bin, as on a day: one tap deletes, the snackbar has the Undo.
                trailingAction = {
                    RowActionButton(
                        painterResource(Res.drawable.ic_delete),
                        stringResource(Res.string.entry_delete_named, name),
                        onClick = { onDelete(item) },
                    )
                },
                onClick = { onOpen(item) },
                modifier = Modifier.semantics {
                    customActions = listOf(
                        CustomAccessibilityAction(editLabel) { onOpen(item); true },
                        CustomAccessibilityAction(deleteLabel) { onDelete(item); true },
                    )
                },
            )
        }
        if (items.isNotEmpty()) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
        TextButton(onClick = onAddFood, modifier = Modifier.padding(horizontal = 8.dp)) {
            Icon(painterResource(Res.drawable.ic_add), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(DiaryTexts.addToMeal(meal)))
        }
        Spacer(Modifier.height(4.dp))
    }
}

/**
 * "Applied to 26 days on Dec 23", from when to when and how much of it is still in the diary, what became of it, and
 * "Remove these entries". A date of another year than this one says its year.
 */
@Composable
private fun HistoryLine(line: TemplateApplication, zone: TimeZone, today: LocalDate, onRemove: () -> Unit) {
    val dates = LocalFormatters.current.dates
    fun text(date: LocalDate) = if (date.year == today.year) dates.shortDate(date) else dates.longDateWithYear(date)
    val removedOn = line.removedAt?.toLocalDateTime(zone)?.date
    val range = if (line.firstDate == line.lastDate) {
        text(line.firstDate)
    } else if (line.firstDate.year == today.year && line.lastDate.year == today.year) {
        stringResource(Res.string.report_week_range, dates.shortDate(line.firstDate), dates.shortDate(line.lastDate))
    } else {
        // Into another year: both ends say theirs, in the same words.
        stringResource(Res.string.report_week_range, dates.longDateWithYear(line.firstDate), dates.longDateWithYear(line.lastDate))
    }
    // After "Remove these entries" nothing is left, which the line about the removal says already.
    val left = stringResource(Res.string.template_history_left, line.liveEntries).takeIf { removedOn == null || line.liveEntries > 0 }
    val small = MaterialTheme.typography.bodyMedium
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            stringResource(Res.string.template_applied_line, daysText(line.days), text(line.appliedAt.toLocalDateTime(zone).date)),
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(listOfNotNull(range, left).joinToString(" · "), style = small, color = quiet)
        if (line.replaced) Text(stringResource(Res.string.template_history_replaced), style = small, color = quiet)
        if (removedOn != null) Text(stringResource(Res.string.template_history_removed, text(removedOn)), style = small, color = quiet)
        if (line.liveEntries > 0) {
            TextButton(onClick = onRemove, contentPadding = PaddingValues(0.dp)) { Text(stringResource(Res.string.template_remove_entries)) }
        }
        HorizontalDivider(Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
    }
}
