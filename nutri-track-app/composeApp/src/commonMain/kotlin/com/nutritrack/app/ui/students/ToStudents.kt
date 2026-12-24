package com.nutritrack.app.ui.students

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.nutritrack.app.core.AppCore
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.core.rememberDataVersion
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.copy_confirm
import com.nutritrack.app.resources.copy_meal_of_day
import com.nutritrack.app.resources.copy_nothing
import com.nutritrack.app.resources.diary_quick_add_name
import com.nutritrack.app.resources.ic_close
import com.nutritrack.app.resources.plan_dates
import com.nutritrack.app.resources.preview_entries
import com.nutritrack.app.resources.sent_close
import com.nutritrack.app.resources.sent_copied
import com.nutritrack.app.resources.sent_refused
import com.nutritrack.app.resources.sent_waiting_many
import com.nutritrack.app.resources.sent_waiting_one
import com.nutritrack.app.resources.students_count
import com.nutritrack.app.resources.students_pick_count
import com.nutritrack.app.resources.students_pick_empty
import com.nutritrack.app.resources.students_pick_next
import com.nutritrack.app.resources.students_pick_none
import com.nutritrack.app.resources.students_pick_not_allowed
import com.nutritrack.app.resources.students_pick_search
import com.nutritrack.app.resources.students_pick_title
import com.nutritrack.app.resources.to_students_failed
import com.nutritrack.app.resources.to_students_staged
import com.nutritrack.app.resources.to_students_title
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.components.TopBarAction
import com.nutritrack.app.ui.components.UndoSnackbar
import com.nutritrack.app.ui.components.rememberUndoSnackbar
import com.nutritrack.app.ui.diary.DiaryTexts
import com.nutritrack.app.ui.format.Formatters
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.templates.ApplyDaysScreen
import com.nutritrack.app.ui.templates.DaysChoice
import com.nutritrack.app.ui.templates.DaysPreview
import com.nutritrack.app.ui.text.getPluralString
import com.nutritrack.app.ui.text.getString
import com.nutritrack.app.ui.text.pluralStringResource
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.app.ui.theme.tabular
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.p2.ContactState
import com.nutritrack.shared.p2.P2Copy
import com.nutritrack.shared.p2.P2Edits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable
import androidx.compose.runtime.collectAsState

/**
 * The coach's own entries, a meal, a day or a week, copied to students (S5-03 part 4), from the Diary tab.
 * [kind]: `entries`, `meal`, `day` or `week`; [date]: the day (for a week its first day); [ids]: the entries'
 * ids here, joined by commas.
 */
@Serializable
data class DiaryToStudents(val kind: String, val date: String, val meal: String? = null, val ids: String = "")

/** A day template applied to the days of students, from the templates. */
@Serializable
data class TemplateToStudents(val templateId: Long)

/** A day template applied to the days of one student, from that student's day. */
@Serializable
data class StudentTemplate(val deviceId: String, val templateId: Long)

/** What goes to students: something of the coach's own diary, or one of the coach's day templates. */
internal sealed interface ToStudentsSource {
    data class Own(val what: P2Edits.Own) : ToStudentsSource

    data class Template(val templateId: Long) : ToStudentsSource

    companion object {
        const val ENTRIES = "entries"
        const val MEAL = "meal"
        const val DAY = "day"
        const val WEEK = "week"

        fun route(what: P2Edits.Own): DiaryToStudents = when (what) {
            is P2Edits.Own.Entries -> DiaryToStudents(ENTRIES, what.date.toString(), ids = what.ids.joinToString(","))
            is P2Edits.Own.MealOf -> DiaryToStudents(MEAL, what.date.toString(), what.meal.dbValue)
            is P2Edits.Own.Day -> DiaryToStudents(DAY, what.date.toString())
            is P2Edits.Own.Week -> DiaryToStudents(WEEK, what.first.toString())
        }

        /** Null: not something this app can copy (a route written by hand). */
        fun of(route: DiaryToStudents): ToStudentsSource? {
            val day = runCatching { LocalDate.parse(route.date) }.getOrNull() ?: return null
            val what = when (route.kind) {
                ENTRIES -> P2Edits.Own.Entries(day, route.ids.split(',').mapNotNull { it.toLongOrNull() }.toSet())
                MEAL -> Meal.entries.firstOrNull { it.dbValue == route.meal }?.let { P2Edits.Own.MealOf(day, it) }
                DAY -> P2Edits.Own.Day(day)
                WEEK -> P2Edits.Own.Week(day)
                else -> null
            }
            return what?.let(::Own)
        }
    }
}

/** A copy for students, staged with its Undo and sent when the Undo is gone. Runs in the app scope. */
internal class ToStudentsActions(private val app: AppCore, private val undo: UndoSnackbar, private val format: Formatters) {
    /** [who]: the student's name for one, "3 students" for several. */
    fun write(studentIds: List<String>, who: String, source: P2Copy.Source, targets: List<LocalDate>, replace: Boolean) = app.scope.launch {
        val staged = app.io { p2.edits.write(studentIds, p2.edits.plan(source, targets), replace) }
        if (staged == null) {
            undo.inform(getString(Res.string.to_students_failed))
            return@launch
        }
        app.changed()
        // Somebody who turned editing off between the list and the button is said, not passed over in silence.
        val refused = staged.refused.map { getString(Res.string.students_pick_not_allowed, it) }
        val message = (listOf(getString(Res.string.to_students_staged, who)) + refused).joinToString(" · ")
        if (undo.show(message)) {
            app.io { p2.edits.cancel(staged) }
        } else {
            withContext(Dispatchers.Default) { app.core.p2.edits.send(staged) }
        }
        app.changed()
    }

    fun nothing() = app.scope.launch { undo.inform(getString(Res.string.copy_nothing)) }
}

private class ToStudentsLoaded(val copy: P2Copy.Source?, val template: String?, val today: LocalDate)

/**
 * Something of the coach's own for students: first which students (several, with search; one who has not allowed
 * editing is shown and cannot be chosen), then the days, with the picker of the day templates and "add" or
 * "replace". One batch goes to each student.
 *
 * @param onlyStudent the student it is for when it was opened from that student's day: nobody is chosen then
 * @param onDone leaves: after the copy, on Back, and when there is nothing to copy (any more)
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun ToStudentsRoute(source: ToStudentsSource?, onlyStudent: String?, onDone: () -> Unit) {
    val app = LocalAppCore.current
    val format = LocalFormatters.current
    val undo = rememberUndoSnackbar()
    val version by rememberDataVersion()
    val status by app.p2.collectAsState()
    val actions = remember(app, undo, format) { ToStudentsActions(app, undo, format) }
    val loaded by produceState<ToStudentsLoaded?>(null, source, version) {
        value = app.io {
            when (source) {
                is ToStudentsSource.Own -> ToStudentsLoaded(p2.edits.own(source.what), null, diary.today())
                is ToStudentsSource.Template -> {
                    val template = templates.get(source.templateId)
                    ToStudentsLoaded(template?.let { t -> p2.edits.source(t.items.map { it.asNew() }) }, template?.name, diary.today())
                }
                null -> ToStudentsLoaded(null, null, diary.today())
            }
        }
    }
    LaunchedEffect(loaded) {
        if (loaded != null && loaded?.copy == null) {
            actions.nothing()
            onDone()
        }
    }
    val copy = loaded?.copy ?: return
    val today = loaded?.today ?: return
    source ?: return

    val students = status.students.filter { it.state == ContactState.ACTIVE }
    var chosenText by rememberSaveable { mutableStateOf(onlyStudent.orEmpty()) }
    var picking by rememberSaveable { mutableStateOf(onlyStudent == null) }
    // Who was chosen and still allows it, in the order of the list.
    val chosen = chosenText.split('\n').toSet()
    val ids = students.filter { it.deviceId in chosen && it.mayEdit }.map { it.deviceId }
    val header: @Composable () -> Unit = { ToStudentsHeader(source, copy, loaded?.template) }

    if (picking) {
        StudentsPickScreen(
            rows = students.map { PickRow(it.deviceId, it.name, it.mayEdit) },
            chosen = ids.toSet(),
            onToggle = { id -> chosenText = (if (id in chosen) chosen - id else chosen + id).filter { it.isNotEmpty() }.joinToString("\n") },
            onNext = { picking = false },
            onBack = onDone,
            header = header,
        )
        return
    }

    val choice = remember(source) { DaysChoice(today, weeksOnly = copy.isWeek) }
    val targets = choice.targets
    val preview by produceState<DaysPreview?>(null, targets, copy, ids, version) {
        value = targets?.let { days ->
            val p = app.io { p2.edits.preview(ids, p2.edits.plan(copy, days)) }
            DaysPreview(p.days, copy.kcal.takeIf { !copy.isWeek }, p.busyDays, p.tooMany, entries = p.entries.takeIf { copy.isWeek })
        }
    }
    val who = ids.singleOrNull()?.let { id -> students.firstOrNull { it.deviceId == id }?.name }
        ?: pluralStringResource(Res.plurals.students_count, ids.size, format.numbers.whole(ids.size.toDouble()))
    val back = { if (onlyStudent == null) picking = true else onDone() }
    BackHandler(enabled = onlyStudent == null) { picking = true }
    ApplyDaysScreen(
        title = stringResource(Res.string.to_students_title, who),
        confirm = stringResource(Res.string.copy_confirm),
        choice = choice,
        today = today,
        // Nobody left to write to (the last one turned editing off): nothing to confirm.
        preview = preview.takeIf { targets != null && ids.isNotEmpty() },
        onConfirm = {
            if (targets != null && ids.isNotEmpty()) {
                actions.write(ids, who, copy, targets, choice.replace)
                // The result and its Undo are said where the coach came from.
                onDone()
            }
        },
        onBack = back,
        header = header,
    )
}

/** What goes to the students: its name, and how much it is. */
@Composable
private fun ToStudentsHeader(source: ToStudentsSource, copy: P2Copy.Source, template: String?, modifier: Modifier = Modifier) {
    val format = LocalFormatters.current
    val dates = format.dates
    val title = when (source) {
        is ToStudentsSource.Template -> template.orEmpty()
        is ToStudentsSource.Own -> when (val what = source.what) {
            is P2Edits.Own.Entries -> copy.onlyName
                ?.let { if (it == DiaryService.QUICK_ADD_DESCRIPTION) stringResource(Res.string.diary_quick_add_name) else it }
                ?: dates.dayTitle(what.date)
            is P2Edits.Own.MealOf -> stringResource(Res.string.copy_meal_of_day, stringResource(DiaryTexts.mealName(what.meal)), dates.shortDate(what.date))
            is P2Edits.Own.Day -> dates.dayTitle(what.date)
            is P2Edits.Own.Week ->
                stringResource(Res.string.plan_dates, dates.shortDate(what.first), dates.shortDate(what.first.plus(P2Copy.DAYS_IN_WEEK - 1, DateTimeUnit.DAY)))
        }
    }
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        Text(
            listOf(stringResource(Res.string.preview_entries, copy.entries), format.kcalWithUnit(copy.kcal)).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium.tabular,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A student in "Which students?". [allowed] false: shown, and cannot be chosen. */
internal data class PickRow(val deviceId: String, val name: String, val allowed: Boolean)

/**
 * "Which students?": every student, with a search by name, a tick for each one who has allowed editing and
 * "Anna hasn't allowed editing" for each one who has not. "Next" goes on with those that are ticked.
 */
@Composable
internal fun StudentsPickScreen(
    rows: List<PickRow>,
    chosen: Set<String>,
    onToggle: (String) -> Unit,
    onNext: () -> Unit,
    onBack: () -> Unit,
    header: (@Composable () -> Unit)? = null,
) {
    val format = LocalFormatters.current
    var query by rememberSaveable { mutableStateOf("") }
    val shown = remember(rows, query) { rows.filter { query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) } }
    Scaffold(
        topBar = { NutriTopAppBar(stringResource(Res.string.students_pick_title), onBack = onBack) },
        snackbarHost = { NutriSnackbarHost() },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Column(
                    Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        stringResource(
                            Res.string.students_pick_count,
                            pluralStringResource(Res.plurals.students_count, chosen.size, format.numbers.whole(chosen.size.toDouble())),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    Button(onClick = onNext, enabled = chosen.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(Res.string.students_pick_next))
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            if (header != null) item(key = "header") { Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { header() } }
            item(key = "search") {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(Res.string.students_pick_search)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            if (shown.isEmpty()) {
                item(key = "none") {
                    Text(
                        stringResource(if (rows.isEmpty()) Res.string.students_pick_empty else Res.string.students_pick_none),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            items(shown, key = { it.deviceId }) { row ->
                val checked = row.deviceId in chosen
                Row(
                    Modifier.fillMaxWidth()
                        .toggleable(value = checked, enabled = row.allowed, role = Role.Checkbox) { onToggle(row.deviceId) }
                        .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = checked, onCheckedChange = null, enabled = row.allowed)
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(
                            row.name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (row.allowed) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!row.allowed) {
                            Text(
                                stringResource(Res.string.students_pick_not_allowed, row.name),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** "Copied to 3 students · waiting for the phone of Anna": what became of a copy to students, until it is closed. */
@Composable
internal fun sentText(sent: P2Edits.Sent): String {
    val format = LocalFormatters.current
    val all = sent.done + sent.waiting.size + sent.refused.size
    return listOfNotNull(
        stringResource(Res.string.sent_copied, pluralStringResource(Res.plurals.students_count, all, format.numbers.whole(all.toDouble()))),
        when (sent.waiting.size) {
            0 -> null
            1 -> stringResource(Res.string.sent_waiting_one, sent.waiting.single())
            else -> stringResource(Res.string.sent_waiting_many, format.numbers.whole(sent.waiting.size.toDouble()))
        },
        sent.refused.takeIf { it.isNotEmpty() }?.let { stringResource(Res.string.sent_refused, it.joinToString(", ")) },
    ).joinToString(" · ")
}

/** The copies to students that were sent and not closed yet, newest first, above the list of students. */
@Composable
internal fun SentCards(sent: List<P2Edits.Sent>, onClose: (P2Edits.Sent) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        sent.forEach { one ->
            val text = sentText(one)
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f).padding(vertical = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    TopBarAction(Res.drawable.ic_close, "${stringResource(Res.string.sent_close)}: $text") { onClose(one) }
                }
            }
        }
    }
}
