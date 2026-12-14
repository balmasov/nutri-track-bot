package com.nutritrack.app.ui.diary

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nutritrack.app.core.AppCore
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.core.rememberDataVersion
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_cancel
import com.nutritrack.app.resources.action_delete
import com.nutritrack.app.resources.action_edit
import com.nutritrack.app.resources.action_ok
import com.nutritrack.app.resources.action_repeat
import com.nutritrack.app.resources.diary_at_least
import com.nutritrack.app.resources.diary_incomplete_note
import com.nutritrack.app.resources.diary_set_goal
import com.nutritrack.app.resources.diary_total_kcal
import com.nutritrack.app.resources.ic_add
import com.nutritrack.app.resources.ic_info
import com.nutritrack.app.resources.macro_carbs
import com.nutritrack.app.resources.macro_fat
import com.nutritrack.app.resources.macro_protein
import com.nutritrack.app.resources.nutrient_calories
import com.nutritrack.app.resources.progress_description
import com.nutritrack.app.resources.progress_left
import com.nutritrack.app.resources.progress_of_goal
import com.nutritrack.app.resources.progress_over
import com.nutritrack.app.resources.snackbar_deleted
import com.nutritrack.app.resources.snackbar_logged
import com.nutritrack.app.ui.components.ScanBarcodeAction
import com.nutritrack.app.ui.components.AddFoodFab
import com.nutritrack.app.ui.components.DateNavigationTitle
import com.nutritrack.app.ui.components.GoalProgressBarDefaults
import com.nutritrack.app.ui.components.GoalProgressRow
import com.nutritrack.app.ui.components.NutriListRow
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.components.UndoSnackbar
import com.nutritrack.app.ui.components.WeekStrip
import com.nutritrack.app.ui.components.rememberUndoSnackbar
import com.nutritrack.app.ui.format.Formatters
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.format.SpokenUnit
import com.nutritrack.app.ui.format.spokenQuantity
import com.nutritrack.app.ui.theme.NutriTheme
import com.nutritrack.app.ui.theme.tabular
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.diary.model.DiaryEntry
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.goals.DaySummary
import com.nutritrack.shared.goals.GoalProgress
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs

/** Everything the day view shows, loaded in one go off the main thread. */
internal data class DayData(
    val date: LocalDate,
    val summary: DaySummary,
    val entries: List<DiaryEntry>,
    val daysWithEntries: Set<LocalDate>,
    val unit: DisplayUnit,
    val defaultMeal: Meal,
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
 * the "Add food" button. A horizontal swipe on the content changes the day; rows have no swipe action.
 *
 * @param date the day shown; [onDateChange] moves to another
 * @param today the user's today, kept current by the caller (it changes at midnight)
 * @param onAddFood opens Add food for a meal (the FAB passes the meal for the time of day)
 * @param onSetGoal opens the Goals screen; null hides the "Set a goal" line
 * @param onScan opens the scanner for a meal (UX foundation 2.2: a barcode goes straight to the scanner); null: none
 * @param header first-run cards above the summary (onboarding), given the meal for the time of day
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayScreen(
    date: LocalDate,
    today: LocalDate,
    onDateChange: (LocalDate) -> Unit,
    onAddFood: (Meal) -> Unit,
    onSetGoal: (() -> Unit)? = null,
    onScan: ((Meal) -> Unit)? = null,
    header: @Composable (mealNow: Meal) -> Unit = {},
) {
    val app = LocalAppCore.current
    val version by rememberDataVersion()
    val data by produceState<DayData?>(null, date, version) { value = app.io { loadDay(date) } }
    var openEntry by remember { mutableStateOf<DiaryEntry?>(null) }
    var showCalendar by rememberSaveable { mutableStateOf(false) }
    val undo = rememberUndoSnackbar()
    val actions = remember(app, undo) { EntryActions(app, undo) }
    val format = LocalFormatters.current
    val swipeThreshold = with(LocalDensity.current) { SWIPE_THRESHOLD.toPx() }

    Scaffold(
        topBar = {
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
                },
            )
        },
        snackbarHost = { NutriSnackbarHost() },
        floatingActionButton = { AddFoodFab(onClick = { onAddFood(data?.defaultMeal ?: Meal.BREAKFAST) }) },
    ) { innerPadding ->
        val day = data
        LazyColumn(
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
                item(key = "header") { header(day.defaultMeal) }
                item(key = "summary") { SummaryCard(day.summary, format, onSetGoal) }
                Meal.entries.forEach { meal ->
                    item(key = "meal-${meal.name}") {
                        MealSection(
                            meal = meal,
                            entries = day.meal(meal),
                            unit = day.unit,
                            onAdd = { onAddFood(meal) },
                            onOpen = { openEntry = it },
                            onRepeat = { actions.repeat(it, day.date) },
                            onDelete = { actions.delete(it) },
                        )
                    }
                }
            }
        }
    }

    openEntry?.let { entry ->
        EntrySheet(
            entry = entry,
            unit = data?.unit ?: DisplayUnit.G,
            actions = actions,
            onDismiss = { openEntry = null },
        )
    }

    if (showCalendar) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = date.epochDay() * MILLIS_PER_DAY)
        DatePickerDialog(
            onDismissRequest = { showCalendar = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { onDateChange(epochDayToDate(it / MILLIS_PER_DAY)) }
                    showCalendar = false
                }) { Text(stringResource(Res.string.action_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showCalendar = false }) { Text(stringResource(Res.string.action_cancel)) }
            },
        ) { DatePicker(pickerState) }
    }
}

private val SWIPE_THRESHOLD = 96.dp
private val FAB_CLEARANCE = 88.dp

/**
 * Logging actions with their Undo snackbar. They run in the app scope, so leaving the screen does not lose the
 * change or the Undo.
 */
internal class EntryActions(private val app: AppCore, private val undo: UndoSnackbar) {
    fun repeat(entry: DiaryEntry, date: LocalDate) {
        app.scope.launch {
            val logged = app.io { diary.repeat(entry.id, entry.meal, date) } ?: return@launch
            app.changed()
            if (undo.show(getString(Res.string.snackbar_logged, entry.description))) {
                app.io { diary.undo(logged.batchId) }
                app.changed()
            }
        }
    }

    fun delete(entry: DiaryEntry) {
        app.scope.launch {
            app.io { diary.delete(entry.id) } ?: return@launch
            app.changed()
            if (undo.show(getString(Res.string.snackbar_deleted, entry.description))) {
                app.io { diary.revert(entry) }
                app.changed()
            }
        }
    }

    /** Saves a new amount and meal; Undo puts back [entry] as it was. */
    fun update(entry: DiaryEntry, grams: Double?, meal: Meal, message: String) {
        app.scope.launch {
            app.io {
                if (grams != null && grams != entry.grams) diary.changeGrams(entry.id, grams)
                if (meal != entry.meal) diary.changeMeal(entry.id, meal)
            }
            app.changed()
            if (undo.show(message)) {
                app.io { diary.revert(entry) }
                app.changed()
            }
        }
    }

    /** Undoes the logging action that created [entry] (only within 5 minutes; the domain checks). */
    fun undoLog(entry: DiaryEntry) {
        app.write({ diary.undo(entry.batchId) })
    }
}

@Composable
private fun SummaryCard(summary: DaySummary, format: Formatters, onSetGoal: (() -> Unit)?) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val kcal = summary.kcal
            val kcalGoal = kcal.goal
            val consumed = atLeast(kcal, format.kcal(kcal.consumed))
            if (kcalGoal != null) {
                GoalProgressRow(
                    label = stringResource(Res.string.nutrient_calories),
                    value = kcal.consumed,
                    goal = kcalGoal,
                    valueText = stringResource(Res.string.progress_of_goal, consumed, format.kcalWithUnit(kcalGoal)),
                    statusText = status(kcal, format.kcal(kcal.remaining), format.kcal(kcal.over)),
                    contentDescription = stringResource(
                        Res.string.progress_description,
                        stringResource(Res.string.nutrient_calories),
                        consumed,
                        spokenQuantity(kcalGoal, SpokenUnit.KCAL),
                    ),
                )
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

@Composable
private fun status(progress: GoalProgress, remaining: String, over: String): String? = when {
    !progress.hasGoal -> null
    progress.isOver -> stringResource(Res.string.progress_over, over)
    else -> stringResource(Res.string.progress_left, remaining)
}

@Composable
private fun MealSection(
    meal: Meal,
    entries: List<DiaryEntry>,
    unit: DisplayUnit,
    onAdd: () -> Unit,
    onOpen: (DiaryEntry) -> Unit,
    onRepeat: (DiaryEntry) -> Unit,
    onDelete: (DiaryEntry) -> Unit,
) {
    val format = LocalFormatters.current
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(DiaryTexts.mealName(meal)),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            if (entries.isNotEmpty()) {
                val kcal = entries.mapNotNull { it.kcal }.takeIf { it.isNotEmpty() }?.sum()
                Text(format.kcalWithUnit(kcal), style = MaterialTheme.typography.bodyMedium.tabular)
            }
        }
        val editLabel = stringResource(Res.string.action_edit)
        val repeatLabel = stringResource(Res.string.action_repeat)
        val deleteLabel = stringResource(Res.string.action_delete)
        entries.forEach { entry ->
            NutriListRow(
                headline = entryName(entry),
                value = format.kcalWithUnit(entry.kcal),
                valueSupporting = entry.grams?.let { format.amountWithUnit(it, unit) },
                onClick = { onOpen(entry) },
                modifier = Modifier.semantics {
                    customActions = listOf(
                        CustomAccessibilityAction(editLabel) { onOpen(entry); true },
                        CustomAccessibilityAction(repeatLabel) { onRepeat(entry); true },
                        CustomAccessibilityAction(deleteLabel) { onDelete(entry); true },
                    )
                },
            )
        }
        if (entries.isNotEmpty()) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
        TextButton(onClick = onAdd, modifier = Modifier.padding(horizontal = 8.dp)) {
            Icon(painterResource(Res.drawable.ic_add), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(DiaryTexts.addToMeal(meal)))
        }
        Spacer(Modifier.height(4.dp))
    }
}
