package com.nutritrack.app.ui.diary

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.text.TextAutoSize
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nutritrack.app.core.AppCore
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.core.rememberDataVersion
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_cancel
import com.nutritrack.app.resources.action_delete
import com.nutritrack.app.resources.action_deselect
import com.nutritrack.app.resources.action_edit
import com.nutritrack.app.resources.action_ok
import com.nutritrack.app.resources.action_repeat
import com.nutritrack.app.resources.action_select
import com.nutritrack.app.resources.clear_meal
import com.nutritrack.app.resources.copy_confirm
import com.nutritrack.app.resources.copy_day_from
import com.nutritrack.app.resources.copy_day_title
import com.nutritrack.app.resources.copy_from_yesterday
import com.nutritrack.app.resources.copy_title
import com.nutritrack.app.resources.copy_to
import com.nutritrack.app.resources.diary_at_least
import com.nutritrack.app.resources.diary_day_menu
import com.nutritrack.app.resources.diary_incomplete_note
import com.nutritrack.app.resources.diary_meal_menu
import com.nutritrack.app.resources.diary_plan_goal
import com.nutritrack.app.resources.diary_set_goal
import com.nutritrack.app.resources.diary_total_kcal
import com.nutritrack.app.resources.go_to_date
import com.nutritrack.app.resources.ic_add
import com.nutritrack.app.resources.ic_close
import com.nutritrack.app.resources.ic_delete
import com.nutritrack.app.resources.ic_info
import com.nutritrack.app.resources.ic_more_vert
import com.nutritrack.app.resources.macro_carbs
import com.nutritrack.app.resources.macro_fat
import com.nutritrack.app.resources.macro_protein
import com.nutritrack.app.resources.move_confirm
import com.nutritrack.app.resources.move_title
import com.nutritrack.app.resources.nutrient_calories
import com.nutritrack.app.resources.planned_logged
import com.nutritrack.app.resources.progress_description
import com.nutritrack.app.resources.progress_left
import com.nutritrack.app.resources.progress_left_at_most
import com.nutritrack.app.resources.progress_of_goal
import com.nutritrack.app.resources.progress_over
import com.nutritrack.app.resources.save_as_meal
import com.nutritrack.app.resources.save_meal_title
import com.nutritrack.app.resources.selection_close
import com.nutritrack.app.resources.selection_count
import com.nutritrack.app.resources.selection_not_selected
import com.nutritrack.app.resources.selection_selected
import com.nutritrack.app.resources.entry_edited_marker
import com.nutritrack.app.resources.snackbar_deleted
import com.nutritrack.app.resources.snackbar_meal_cleared
import com.nutritrack.app.resources.template_save_day
import com.nutritrack.app.resources.snackbar_logged
import com.nutritrack.app.ui.addfood.FoodChooserScreen
import com.nutritrack.app.ui.addfood.amountText
import com.nutritrack.app.ui.addfood.loggedAmount
import com.nutritrack.app.ui.addfood.weighedAmount
import com.nutritrack.app.ui.components.AddFoodFab
import com.nutritrack.app.ui.components.DateNavigationTitle
import com.nutritrack.app.ui.components.GoalProgressBarDefaults
import com.nutritrack.app.ui.components.GoalProgressRow
import com.nutritrack.app.ui.components.NutriListRow
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.components.ScanBarcodeAction
import com.nutritrack.app.ui.components.TopBarAction
import com.nutritrack.app.ui.components.UndoSnackbar
import com.nutritrack.app.ui.components.WeekStrip
import com.nutritrack.app.ui.components.rememberUndoSnackbar
import com.nutritrack.app.ui.format.Formatters
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.format.SpokenUnit
import com.nutritrack.app.ui.format.spokenQuantity
import com.nutritrack.app.ui.text.getString
import com.nutritrack.app.ui.templates.TemplateActions
import com.nutritrack.app.ui.templates.TemplateNameDialog
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.app.ui.theme.NutriTheme
import com.nutritrack.app.ui.theme.tabular
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.app.KcalDisplay
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.diary.model.DiaryEntry
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.goals.DaySummary
import com.nutritrack.shared.goals.GoalProgress
import com.nutritrack.shared.p2.P2Plans
import kotlin.math.abs
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import org.jetbrains.compose.resources.painterResource
import com.nutritrack.shared.p2.P2Edits
import androidx.compose.foundation.lazy.items
import com.nutritrack.app.resources.to_students
import com.nutritrack.app.resources.to_students_week
import com.nutritrack.app.resources.selection_more
import com.nutritrack.app.resources.entries_count
import com.nutritrack.app.resources.entry_delete_named
import com.nutritrack.app.resources.move_to
import com.nutritrack.app.resources.selection_delete
import com.nutritrack.app.resources.selection_none
import com.nutritrack.app.resources.template_save_selection
import com.nutritrack.app.ui.components.RowActionButton
import com.nutritrack.app.ui.text.pluralStringResource

/** Everything the day view shows, loaded in one go off the main thread. */
internal data class DayData(
    val date: LocalDate,
    val summary: DaySummary,
    val entries: List<DiaryEntry>,
    val daysWithEntries: Set<LocalDate>,
    val unit: DisplayUnit,
    val defaultMeal: Meal,
    val kcalDisplay: KcalDisplay = KcalDisplay.EATEN,
    /** The coach's plan for this date (a student's phone), if any. */
    val plan: P2Plans.StudentDay? = null,
    /** The coaches whose changes entries may carry, by device id (S5-03 part 4). */
    val authors: Map<String, String> = emptyMap(),
    /** What a coach changed on this day and the user has neither taken back nor closed. */
    val coachChanges: List<P2Edits.Banner> = emptyList(),
) {
    fun meal(meal: Meal): List<DiaryEntry> = entries.filter { it.meal == meal }
}

internal fun NutriCore.loadDay(date: LocalDate): DayData {
    val profile = profiles.get()
    return DayData(
        date = date,
        summary = goals.daySummary(date),
        entries = diary.day(date),
        // Enough for the week strip in any week layout.
        daysWithEntries = appState.datesWithEntries(date.minus(WEEK_SPAN, DateTimeUnit.DAY), date.plus(WEEK_SPAN, DateTimeUnit.DAY)).toSet(),
        unit = profile.displayUnit,
        defaultMeal = diary.defaultMeal(),
        kcalDisplay = appState.get().kcalDisplay,
        plan = p2.plans.studentDay(date),
        authors = p2.edits.authors(),
        coachChanges = p2.edits.banners(date),
    )
}

private const val WEEK_SPAN = 7

/** Days since 1970-01-01, for saving a date in saved state and for the date picker. */
internal fun LocalDate.epochDay(): Int = EPOCH.daysUntil(this)

internal fun epochDayToDate(day: Long): LocalDate = EPOCH.plus(day, DateTimeUnit.DAY)

private val EPOCH = LocalDate(1970, 1, 1)
private const val MILLIS_PER_DAY = 86_400_000L

/**
 * The Diary's day view (UX foundation 3.1): date navigation, the summary against the goal, four meal sections and
 * the "Add food" button. A horizontal swipe on the content changes the day, on an entry's row as anywhere else: a
 * row has no swipe of its own. An entry is deleted with the bin button of its row, or several at once after they
 * were selected (a long press on a row, or "Select" in the day's menu); both at once, with one Undo.
 *
 * @param date the day shown; [onDateChange] moves to another
 * @param today the user's today, kept current by the caller (it changes at midnight)
 * @param onAddFood opens Add food for a meal (the FAB passes the meal for the time of day)
 * @param onSetGoal opens the Goals screen; null hides the "Set a goal" line
 * @param onScan opens the scanner for a meal (UX foundation 2.2: a barcode goes straight to the scanner); null: none
 * @param header first-run cards above the summary (onboarding), given the meal for the time of day and whether a
 *   coach's plan sets the goal of this day (then nothing asks for one)
 * @param onToStudents a coach with students: copies the selected entries, a meal, the day or its week to students
 *   (S5-03 part 4); null: nothing of that is offered
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun DayScreen(
    date: LocalDate,
    today: LocalDate,
    onDateChange: (LocalDate) -> Unit,
    onAddFood: (Meal) -> Unit,
    onSetGoal: (() -> Unit)? = null,
    onScan: ((Meal) -> Unit)? = null,
    header: @Composable (mealNow: Meal, goalFromPlan: Boolean) -> Unit = { _, _ -> },
    onToStudents: ((P2Edits.Own) -> Unit)? = null,
) {
    val app = LocalAppCore.current
    val version by rememberDataVersion()
    val data by produceState<DayData?>(null, date, version) { value = app.io { loadDay(date) } }
    // The entry that is being edited, with what was changed so far; it outlives the sheet while another food is chosen.
    var draft by remember { mutableStateOf<EntryDraft?>(null) }
    var choosingFood by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    var showCalendar by rememberSaveable { mutableStateOf(false) }
    val undo = rememberUndoSnackbar()
    val actions = remember(app, undo) { EntryActions(app, undo) }
    val format = LocalFormatters.current
    val currentToday by rememberUpdatedState(today)
    val copy = remember(app, undo, format) { CopyActions(app, undo, format) { currentToday } }
    val templates = remember(app, undo, format) { TemplateActions(app, undo, format) }
    val coachEdits = remember(app, undo, format) { CoachChangeActions(app, undo, format) }
    // Multi-select (UX foundation 3.1): a long press on a row, its "Select" action, or "Select" in the day's menu.
    // It lasts until Back, ✕ or one of its actions, also while nothing is selected. Another day starts afresh.
    var selection by remember(date) { mutableStateOf(DaySelection.OFF) }
    var dialog by remember(date) { mutableStateOf<DayDialog?>(null) }
    var dayMenu by remember { mutableStateOf(false) }
    val selecting = selection.on
    // An entry that left the day meanwhile (another phone of the user's, a coach) is not selected any more.
    val selected = data?.let { selection.of(it.entries) } ?: selection.ids
    fun toggle(entry: DiaryEntry) {
        selection = selection.toggled(entry.id)
    }
    val leaveSelection = { selection = DaySelection.OFF }
    BackHandler(enabled = selecting) { leaveSelection() }
    val swipeThreshold = with(LocalDensity.current) { SWIPE_THRESHOLD.toPx() }

    // "Change food" of the edit sheet: the search in place of the day. What is chosen goes into the draft, and the
    // sheet comes back with it; Back comes back without.
    val editing = draft
    if (choosingFood && editing != null) {
        BackHandler { choosingFood = false }
        FoodChooserScreen(
            onChosen = { target, weighed ->
                editing.choose(target, weighed)
                choosingFood = false
            },
            onBack = { choosingFood = false },
        )
        return
    }

    Scaffold(
        topBar = {
            if (selecting) {
                SelectionTopBar(
                    count = selected.size,
                    onClose = leaveSelection,
                    onCopy = { dialog = DayDialog.CopySelection },
                    onMove = { dialog = DayDialog.MoveSelection },
                    onSaveAsMeal = { dialog = DayDialog.SaveSelection },
                    onSaveAsTemplate = { dialog = DayDialog.SaveSelectionTemplate },
                    onDelete = { copy.delete(selected); leaveSelection() },
                    onToStudents = onToStudents?.let { open -> { open(P2Edits.Own.Entries(date, selected)); leaveSelection() } },
                )
            } else {
                TopAppBar(
                    title = {
                        DateNavigationTitle(
                            date = date,
                            today = today,
                            onDateChange = onDateChange,
                            onOpenCalendar = { showCalendar = true },
                        )
                    },
                    actions = {
                        if (onScan != null) ScanBarcodeAction { onScan(data?.defaultMeal ?: Meal.BREAKFAST) }
                        Box {
                            TopBarAction(Res.drawable.ic_more_vert, stringResource(Res.string.diary_day_menu)) { dayMenu = true }
                            DropdownMenu(expanded = dayMenu, onDismissRequest = { dayMenu = false }) {
                                // The tap way into multi-select; a long press on an entry is the other.
                                DropdownMenuItem(
                                    text = { Text(stringResource(Res.string.action_select)) },
                                    onClick = { dayMenu = false; selection = DaySelection.STARTED },
                                    enabled = data?.entries?.isNotEmpty() == true,
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(Res.string.copy_day_from)) },
                                    onClick = { dayMenu = false; dialog = DayDialog.CopyDayFrom },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(Res.string.template_save_day)) },
                                    onClick = { dayMenu = false; dialog = DayDialog.SaveTemplate },
                                    // A day without entries has nothing to keep.
                                    enabled = data?.entries?.isNotEmpty() == true,
                                )
                                if (onToStudents != null) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(Res.string.to_students)) },
                                        onClick = { dayMenu = false; onToStudents(P2Edits.Own.Day(date)) },
                                        enabled = data?.entries?.isNotEmpty() == true,
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(Res.string.to_students_week)) },
                                        onClick = { dayMenu = false; onToStudents(P2Edits.Own.Week(format.dates.weekContaining(date).first())) },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(stringResource(Res.string.go_to_date)) },
                                    onClick = { dayMenu = false; showCalendar = true },
                                )
                            }
                        }
                    },
                )
            }
        },
        snackbarHost = { NutriSnackbarHost() },
        floatingActionButton = {
            if (!selecting) AddFoodFab(onClick = { onAddFood(data?.defaultMeal ?: Meal.BREAKFAST) })
        },
    ) { innerPadding ->
        val day = data
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(date) {
                    var total = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { total = 0f },
                        onDragEnd = {
                            if (abs(total) > swipeThreshold) {
                                onDateChange(if (total > 0) date.minus(1, DateTimeUnit.DAY) else date.plus(1, DateTimeUnit.DAY))
                            }
                        },
                    ) { _, dragAmount -> total += dragAmount }
                },
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding(),
                bottom = innerPadding.calculateBottomPadding() + FAB_CLEARANCE,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "week") {
                WeekStrip(
                    selected = date,
                    today = today,
                    daysWithEntries = day?.daysWithEntries.orEmpty(),
                    onSelect = onDateChange,
                )
            }
            if (day != null) {
                item(key = "header") { header(day.defaultMeal, day.summary.goalFromPlan) }
                items(day.coachChanges, key = { "coach-${it.coachId}" }) { banner ->
                    CoachChangesBanner(
                        banner = banner,
                        isToday = day.date == today,
                        onUndo = { coachEdits.undo(banner, day.date) },
                        onClose = { app.write({ p2.edits.dismissBanner(banner.coachId, day.date) }) },
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
                item(key = "summary") { SummaryCard(day.summary, format, onSetGoal, day.kcalDisplay) }
                Meal.entries.forEach { meal ->
                    item(key = "meal-${meal.name}") {
                        MealSection(
                            meal = meal,
                            entries = day.meal(meal),
                            unit = day.unit,
                            onAdd = { onAddFood(meal) },
                            onOpen = { draft = EntryDraft(it, day.unit, format::amountText, format::valueForInput) },
                            onRepeat = { actions.repeat(it, day.date) },
                            onDelete = { actions.delete(it) },
                            onClear = { actions.clearMeal(day.date, meal) },
                            selecting = selecting,
                            selected = selected,
                            onToggle = ::toggle,
                            onCopyFromYesterday = { copy.copyFromDayBefore(meal, day.date) },
                            onCopyTo = { dialog = DayDialog.CopyMealTo(meal) },
                            onSaveAsMeal = { dialog = DayDialog.SaveMeal(meal) },
                            planned = day.plan?.meal(meal),
                            onAtePlanned = {
                                app.scope.launch {
                                    val logged = app.io { p2.plans.ateAsPlanned(day.date, meal) }
                                    app.changed()
                                    if (logged != null && undo.show(getString(Res.string.planned_logged))) {
                                        app.io { p2.plans.undo(day.date, meal) }
                                        app.changed()
                                    }
                                }
                            },
                            onEditPlanned = { dialog = DayDialog.EditPlanned(meal) },
                            onSkipPlanned = { app.write({ p2.plans.skip(day.date, meal) }) },
                            onUndoPlanned = { app.write({ p2.plans.undo(day.date, meal) }) },
                            authors = day.authors,
                            onToStudents = onToStudents?.let { open -> { open(P2Edits.Own.MealOf(day.date, meal)) } },
                        )
                    }
                }
            }
        }
    }

    draft?.let { open ->
        EntrySheet(
            draft = open,
            unit = data?.unit ?: DisplayUnit.G,
            actions = actions,
            onChangeFood = { choosingFood = true },
            onDismiss = { draft = null },
        )
    }

    if (showCalendar) {
        DayPickerDialog(date, onPick = { onDateChange(it); showCalendar = false }, onDismiss = { showCalendar = false })
    }

    val close = { dialog = null }
    // Copy and move go to today by default; from today itself, to tomorrow (planning ahead).
    val elsewhere = if (date == today) today.plus(1, DateTimeUnit.DAY) else today
    when (val d = dialog) {
        null -> Unit
        DayDialog.CopyDayFrom -> DayPickerDialog(
            initial = date.minus(1, DateTimeUnit.DAY),
            onPick = { close(); copy.copyDay(it, date) },
            onDismiss = close,
            title = stringResource(Res.string.copy_day_title),
        )
        is DayDialog.CopyMealTo -> CopyTargetDialog(
            title = stringResource(Res.string.copy_title),
            confirm = stringResource(Res.string.copy_confirm),
            initialDate = elsewhere,
            initialMeal = d.meal,
            keepMeals = false,
            today = today,
            onConfirm = { to, toMeal -> close(); copy.copyMeal(date, d.meal, to, toMeal) },
            onDismiss = close,
        )
        is DayDialog.SaveMeal -> MealNameDialog(
            title = stringResource(Res.string.save_meal_title),
            initialName = stringResource(DiaryTexts.mealName(d.meal)),
            onSave = { name -> close(); copy.saveAsMeal(data?.meal(d.meal).orEmpty().map { it.id }, name) },
            onDismiss = close,
        )
        DayDialog.CopySelection, DayDialog.MoveSelection -> {
            val moving = d == DayDialog.MoveSelection
            CopyTargetDialog(
                title = stringResource(if (moving) Res.string.move_title else Res.string.copy_title),
                confirm = stringResource(if (moving) Res.string.move_confirm else Res.string.copy_confirm),
                initialDate = if (moving) date else elsewhere,
                initialMeal = null,
                keepMeals = true,
                today = today,
                onConfirm = { to, toMeal ->
                    close()
                    if (moving) copy.move(selected, to, toMeal) else copy.copyEntries(selected, to, toMeal)
                    leaveSelection()
                },
                onDismiss = close,
            )
        }
        is DayDialog.EditPlanned -> {
            val planned = data?.plan?.meal(d.meal)
            if (planned == null) close() else PlannedEditDialog(
                mealName = stringResource(DiaryTexts.mealName(d.meal)),
                dishes = planned.dishes,
                onLog = { dishes ->
                    close()
                    app.scope.launch {
                        val logged = app.io { p2.plans.ateAsPlanned(date, d.meal, dishes) }
                        app.changed()
                        if (logged != null && undo.show(getString(Res.string.planned_logged))) {
                            app.io { p2.plans.undo(date, d.meal) }
                            app.changed()
                        }
                    }
                },
                onDismiss = close,
            )
        }
        DayDialog.SaveTemplate -> TemplateNameDialog(
            title = stringResource(Res.string.template_save_day),
            // A name to type over: the day it was.
            initialName = format.dates.dayTitle(date),
            initialDescription = "",
            onSave = { name, description -> close(); templates.saveDay(date, name, description) },
            onDismiss = close,
        )
        DayDialog.SaveSelection -> MealNameDialog(
            title = stringResource(Res.string.save_meal_title),
            initialName = data?.entries?.firstOrNull { it.id in selected }?.let { stringResource(DiaryTexts.mealName(it.meal)) }.orEmpty(),
            onSave = { name -> close(); copy.saveAsMeal(selected, name); leaveSelection() },
            onDismiss = close,
        )
        DayDialog.SaveSelectionTemplate -> TemplateNameDialog(
            title = stringResource(Res.string.template_save_selection),
            initialName = format.dates.dayTitle(date),
            initialDescription = "",
            onSave = { name, description -> close(); templates.saveEntries(date, selected, name, description); leaveSelection() },
            onDismiss = close,
        )
    }
}

/** The dialogs the day opens from its menus and from multi-select. */
private sealed interface DayDialog {
    data object CopyDayFrom : DayDialog
    data class CopyMealTo(val meal: Meal) : DayDialog
    data class SaveMeal(val meal: Meal) : DayDialog
    data object CopySelection : DayDialog
    data object MoveSelection : DayDialog
    data object SaveSelection : DayDialog
    data object SaveSelectionTemplate : DayDialog
    data object SaveTemplate : DayDialog
    data class EditPlanned(val meal: Meal) : DayDialog
}

/**
 * The top bar while entries are selected: how many, "Delete" at hand, and the rest by name behind "more" ("Copy to…",
 * "Move to…", "Save as meal", "Save as template"), so that the count keeps its place in Russian and at the largest
 * font. With nothing selected yet the bar asks for it, and there is nothing to do.
 *
 * @param onToStudents a coach with students: the selection goes to students; null: not offered
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SelectionTopBar(
    count: Int,
    onClose: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onSaveAsMeal: () -> Unit,
    onSaveAsTemplate: () -> Unit,
    onDelete: () -> Unit,
    onToStudents: (() -> Unit)? = null,
) {
    var more by remember { mutableStateOf(false) }
    val any = count > 0
    val number = LocalFormatters.current.numbers.whole(count.toDouble())
    TopAppBar(
        navigationIcon = { TopBarAction(Res.drawable.ic_close, stringResource(Res.string.selection_close), onClose) },
        title = {
            Text(
                if (any) stringResource(Res.string.selection_count, count) else stringResource(Res.string.selection_none),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                maxLines = 1,
                // The count stays whole beside ✕ and the two actions: where it does not fit (Russian at the largest
                // font) the letters get smaller, never "…". At 200 % the smallest is still above the usual size.
                autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = MaterialTheme.typography.titleLarge.fontSize),
            )
        },
        actions = {
            // What it is called says how many go; one Undo brings them all back.
            val delete = if (any) {
                stringResource(Res.string.selection_delete, pluralStringResource(Res.plurals.entries_count, count, number))
            } else {
                stringResource(Res.string.action_delete)
            }
            TopBarAction(Res.drawable.ic_delete, delete, enabled = any, onClick = onDelete)
            Box {
                TopBarAction(Res.drawable.ic_more_vert, stringResource(Res.string.selection_more), enabled = any) { more = true }
                DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                    DropdownMenuItem(text = { Text(stringResource(Res.string.copy_to)) }, onClick = { more = false; onCopy() })
                    DropdownMenuItem(text = { Text(stringResource(Res.string.move_to)) }, onClick = { more = false; onMove() })
                    DropdownMenuItem(text = { Text(stringResource(Res.string.save_as_meal)) }, onClick = { more = false; onSaveAsMeal() })
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.template_save_selection)) },
                        onClick = { more = false; onSaveAsTemplate() },
                    )
                    if (onToStudents != null) {
                        DropdownMenuItem(text = { Text(stringResource(Res.string.to_students)) }, onClick = { more = false; onToStudents() })
                    }
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    )
}

private val SWIPE_THRESHOLD = 96.dp
private val FAB_CLEARANCE = 88.dp

/**
 * What the edit sheet ([EntrySheet]) does with what it edits: an entry of the user's day ([EntryActions]), or an item
 * of a day template, which is edited in the same sheet.
 */
internal interface EntrySheetActions {
    /** Saves everything the sheet changed in one step, with one Undo. */
    fun edit(entry: DiaryEntry, edit: DiaryService.EntryEdit, message: String)

    fun delete(entry: DiaryEntry)

    /** It is an entry logged in the user's diary: it can be logged again, and its logging undone for a few minutes. */
    val logged: Boolean get() = true

    /** It is not saved yet: the sheet adds it (no Delete, and Save says "Add"). */
    fun isNew(entry: DiaryEntry): Boolean = false

    fun repeat(entry: DiaryEntry, date: LocalDate) {}

    fun undoLog(entry: DiaryEntry) {}
}

/**
 * Logging actions with their Undo snackbar. They run in the app scope, so leaving the screen does not lose the
 * change or the Undo.
 */
internal class EntryActions(private val app: AppCore, private val undo: UndoSnackbar) : EntrySheetActions {
    override fun repeat(entry: DiaryEntry, date: LocalDate) {
        app.scope.launch {
            val logged = app.io { diary.repeat(entry.id, entry.meal, date) } ?: return@launch
            app.changed()
            if (undo.show(getString(Res.string.snackbar_logged, entry.description))) {
                app.io { diary.undo(logged.batchId) }
                app.changed()
            }
        }
    }

    override fun delete(entry: DiaryEntry) {
        app.scope.launch {
            app.io { diary.delete(entry.id) } ?: return@launch
            app.changed()
            if (undo.show(getString(Res.string.snackbar_deleted, entry.description))) {
                app.io { diary.revert(entry) }
                app.changed()
            }
        }
    }

    /**
     * Saves everything the edit sheet changed (the amount, the food, the values, the meal) in one step; one Undo puts
     * the entry back as it was.
     */
    override fun edit(entry: DiaryEntry, edit: DiaryService.EntryEdit, message: String) {
        app.scope.launch {
            val before = app.io { diary.edit(entry.id, edit) } ?: return@launch
            app.changed()
            if (undo.show(message)) {
                app.io { diary.revert(before) }
                app.changed()
            }
        }
    }

    /** "Clear this meal": every entry of the meal goes, and one Undo brings them all back. */
    fun clearMeal(date: LocalDate, meal: Meal) {
        app.scope.launch {
            val cleared = app.io { diary.clearMeal(date, meal) }
            if (cleared.isEmpty()) return@launch
            app.changed()
            if (undo.show(getString(Res.string.snackbar_meal_cleared, getString(DiaryTexts.mealName(meal))))) {
                app.io { diary.revert(cleared) }
                app.changed()
            }
        }
    }

    /** Undoes the logging action that created [entry] (only within 5 minutes; the domain checks). */
    override fun undoLog(entry: DiaryEntry) {
        app.write({ diary.undo(entry.batchId) })
    }
}

/** The day against its goal: the user's own, or the coach's plan's for this day (said, and not editable here). */
@Composable
internal fun SummaryCard(
    summary: DaySummary,
    format: Formatters,
    onSetGoal: (() -> Unit)?,
    kcalDisplay: KcalDisplay = KcalDisplay.EATEN,
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val kcal = summary.kcal
            val kcalGoal = kcal.goal
            val consumed = atLeast(kcal, format.kcal(kcal.consumed))
            if (kcalGoal != null) {
                val eaten = stringResource(Res.string.progress_of_goal, consumed, format.kcalWithUnit(kcalGoal))
                val description = stringResource(
                    Res.string.progress_description,
                    stringResource(Res.string.nutrient_calories),
                    consumed,
                    spokenQuantity(kcalGoal, SpokenUnit.KCAL),
                )
                if (kcalDisplay == KcalDisplay.LEFT && kcal.consumed != null) {
                    // Settings → "Left": what is left leads, what was eaten follows (UX foundation 3.12).
                    val left = leftHeadline(kcal, format.kcalWithUnit(kcal.remaining), format.kcalWithUnit(kcal.over))
                    GoalProgressRow(
                        label = stringResource(Res.string.nutrient_calories),
                        value = kcal.consumed,
                        goal = kcalGoal,
                        valueText = left,
                        statusText = eaten,
                        contentDescription = "$left. $description",
                    )
                } else {
                    GoalProgressRow(
                        label = stringResource(Res.string.nutrient_calories),
                        value = kcal.consumed,
                        goal = kcalGoal,
                        valueText = eaten,
                        statusText = status(kcal, format.kcal(kcal.remaining), format.kcal(kcal.over)),
                        contentDescription = description,
                    )
                }
            } else {
                Text(
                    stringResource(Res.string.diary_total_kcal, format.withUnit(consumed, format.units.kcal)),
                    style = MaterialTheme.typography.titleMedium.tabular,
                )
            }
            val colors = NutriTheme.macroColors
            listOfNotNull(
                summary.protein.let { Triple(Res.string.macro_protein, it, colors.protein) },
                summary.fat?.let { Triple(Res.string.macro_fat, it, colors.fat) },
                summary.carbs?.let { Triple(Res.string.macro_carbs, it, colors.carbs) },
            ).forEach { (label, progress, color) ->
                val name = stringResource(label)
                val value = atLeast(progress, format.macro(progress.consumed))
                val goal = progress.goal
                if (goal != null) {
                    GoalProgressRow(
                        label = name,
                        value = progress.consumed,
                        goal = goal,
                        valueText = stringResource(Res.string.progress_of_goal, value, format.macroWithUnit(goal)),
                        statusText = status(progress, format.macroWithUnit(progress.remaining), format.macroWithUnit(progress.over)),
                        color = color,
                        thickness = GoalProgressBarDefaults.MacroThickness,
                        contentDescription = stringResource(
                            Res.string.progress_description,
                            name,
                            value,
                            spokenQuantity(goal, SpokenUnit.GRAMS),
                        ),
                    )
                } else {
                    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(name, style = MaterialTheme.typography.labelLarge)
                        Text(format.withUnit(value, format.units.gram), style = MaterialTheme.typography.bodyMedium.tabular)
                    }
                }
            }
            if (summary.incomplete) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(painterResource(Res.drawable.ic_info), contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(
                        stringResource(Res.string.diary_incomplete_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (summary.goalFromPlan) {
                Text(
                    stringResource(Res.string.diary_plan_goal),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (summary.goals == null && onSetGoal != null) {
                TextButton(onClick = onSetGoal, contentPadding = PaddingValues(0.dp)) {
                    Text(stringResource(Res.string.diary_set_goal))
                }
            }
        }
    }
}

/** "at least 1,450" when some entries lack the value, otherwise the number (or the dash when no entry has it). */
@Composable
private fun atLeast(progress: GoalProgress, number: String): String =
    if (progress.atLeast && progress.consumed != null) stringResource(Res.string.diary_at_least, number) else number

/** "550 kcal left", "140 kcal over"; "up to 550 kcal left" when some entries have no value (the real total is higher). */
@Composable
private fun leftHeadline(progress: GoalProgress, remaining: String, over: String): String = when {
    progress.isOver -> stringResource(Res.string.progress_over, over)
    progress.atLeast -> stringResource(Res.string.progress_left_at_most, remaining)
    else -> stringResource(Res.string.progress_left, remaining)
}

@Composable
private fun status(progress: GoalProgress, remaining: String, over: String): String? = when {
    !progress.hasGoal -> null
    progress.isOver -> stringResource(Res.string.progress_over, over)
    else -> stringResource(Res.string.progress_left, remaining)
}

/**
 * One meal of the day: its entries, each with its bin button (48 dp, "Delete <name>"), and "Add". While entries are
 * being selected ([selecting]) a row shows a check box and a tap selects; the bin, the meal's menu and "Add" are
 * out of the way then.
 */
@Composable
private fun MealSection(
    meal: Meal,
    entries: List<DiaryEntry>,
    unit: DisplayUnit,
    onAdd: () -> Unit,
    onOpen: (DiaryEntry) -> Unit,
    onRepeat: (DiaryEntry) -> Unit,
    onDelete: (DiaryEntry) -> Unit,
    onClear: () -> Unit,
    selecting: Boolean,
    selected: Set<Long>,
    onToggle: (DiaryEntry) -> Unit,
    onCopyFromYesterday: () -> Unit,
    onCopyTo: () -> Unit,
    onSaveAsMeal: () -> Unit,
    planned: P2Plans.PlannedMeal? = null,
    onAtePlanned: () -> Unit = {},
    onEditPlanned: () -> Unit = {},
    onSkipPlanned: () -> Unit = {},
    onUndoPlanned: () -> Unit = {},
    authors: Map<String, String> = emptyMap(),
    onToStudents: (() -> Unit)? = null,
) {
    val format = LocalFormatters.current
    var menu by remember { mutableStateOf(false) }
    val mealLabel = stringResource(DiaryTexts.mealName(meal))
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            // The menu button brings its own 48 dp target and inner space; without it the text keeps 16 dp.
            Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, end = if (selecting) 16.dp else 4.dp, top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                mealLabel,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            if (entries.isNotEmpty()) {
                val kcal = entries.mapNotNull { it.kcal }.takeIf { it.isNotEmpty() }?.sum()
                Text(format.kcalWithUnit(kcal), style = MaterialTheme.typography.bodyMedium.tabular)
            }
            // While entries are selected, the selection bar has the actions; a meal menu would compete with it.
            if (!selecting) Box {
                TopBarAction(Res.drawable.ic_more_vert, stringResource(Res.string.diary_meal_menu, mealLabel)) { menu = true }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.copy_from_yesterday)) },
                        onClick = { menu = false; onCopyFromYesterday() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.copy_to)) },
                        onClick = { menu = false; onCopyTo() },
                        enabled = entries.isNotEmpty(),
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.save_as_meal)) },
                        onClick = { menu = false; onSaveAsMeal() },
                        enabled = entries.any { it.repeatable },
                    )
                    if (onToStudents != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(Res.string.to_students)) },
                            onClick = { menu = false; onToStudents() },
                            enabled = entries.isNotEmpty(),
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.clear_meal)) },
                        onClick = { menu = false; onClear() },
                        enabled = entries.isNotEmpty(),
                    )
                }
            }
        }
        if (planned != null) {
            PlannedBlock(planned, enabled = !selecting, onAte = onAtePlanned, onEdit = onEditPlanned, onSkip = onSkipPlanned, onUndo = onUndoPlanned)
        }
        val editLabel = stringResource(Res.string.action_edit)
        val repeatLabel = stringResource(Res.string.action_repeat)
        val deleteLabel = stringResource(Res.string.action_delete)
        val selectLabel = stringResource(Res.string.action_select)
        val deselectLabel = stringResource(Res.string.action_deselect)
        val selectedState = stringResource(Res.string.selection_selected)
        val notSelectedState = stringResource(Res.string.selection_not_selected)
        val editedMarker = stringResource(Res.string.entry_edited_marker)
        entries.forEach { entry ->
            val isSelected = entry.id in selected
            val name = entryName(entry)
            NutriListRow(
                headline = name,
                // Calories and macros typed by hand over the food's values (S5-03); and the coach who added or last
                // changed the entry (part 4).
                supporting = listOfNotNull(editedMarker.takeIf { entry.edited }, coachMark(entry, authors)).joinToString(" · ").takeIf { it.isNotEmpty() },
                value = format.kcalWithUnit(entry.kcal),
                valueSupporting = entry.grams?.let { grams ->
                    entry.weighed?.let { weighedAmount(grams, it.state, unit) } ?: loggedAmount(grams, entry.servings, entry.amountUnit, unit)
                },
                // While selecting, a tap selects; the check box is drawn for the eye, the row says its state.
                leading = if (selecting) {
                    { Checkbox(checked = isSelected, onCheckedChange = null) }
                } else {
                    null
                },
                // The bin: one tap deletes, the snackbar has the Undo. Not while selecting: the bar deletes then.
                trailingAction = if (selecting) {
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
                onClick = { if (selecting) onToggle(entry) else onOpen(entry) },
                onLongClick = { onToggle(entry) },
                onLongClickLabel = if (isSelected) deselectLabel else selectLabel,
                modifier = Modifier
                    .then(if (isSelected) Modifier.background(MaterialTheme.colorScheme.secondaryContainer) else Modifier)
                    .semantics {
                        if (selecting) {
                            stateDescription = if (isSelected) selectedState else notSelectedState
                            customActions = listOf(
                                CustomAccessibilityAction(if (isSelected) deselectLabel else selectLabel) { onToggle(entry); true },
                            )
                        } else {
                            customActions = listOf(
                                CustomAccessibilityAction(editLabel) { onOpen(entry); true },
                                CustomAccessibilityAction(repeatLabel) { onRepeat(entry); true },
                                CustomAccessibilityAction(deleteLabel) { onDelete(entry); true },
                                CustomAccessibilityAction(selectLabel) { onToggle(entry); true },
                            )
                        }
                    },
            )
        }
        if (entries.isNotEmpty()) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
        TextButton(onClick = onAdd, enabled = !selecting, modifier = Modifier.padding(horizontal = 8.dp)) {
            Icon(painterResource(Res.drawable.ic_add), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(DiaryTexts.addToMeal(meal)))
        }
        Spacer(Modifier.height(4.dp))
    }
}
