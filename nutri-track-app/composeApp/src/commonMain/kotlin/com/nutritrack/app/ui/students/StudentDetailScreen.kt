package com.nutritrack.app.ui.students

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.RadioButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import com.nutritrack.app.resources.accept_full
import com.nutritrack.app.resources.accept_totals
import com.nutritrack.app.resources.change_done
import com.nutritrack.app.resources.change_save
import com.nutritrack.app.resources.coach_change
import com.nutritrack.app.resources.level_full
import com.nutritrack.app.resources.level_totals
import com.nutritrack.app.resources.share_mine_heading
import com.nutritrack.app.resources.share_mine_hint
import com.nutritrack.app.resources.share_mine_note
import com.nutritrack.app.resources.share_mine_off
import com.nutritrack.app.resources.share_mine_row
import com.nutritrack.app.ui.coach.CopyDayButtons
import com.nutritrack.app.ui.coach.SharedDayView
import com.nutritrack.shared.p2.P2Copy
import com.nutritrack.app.ui.more.UpdateRequiredBanner
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.coach_cancel
import com.nutritrack.app.resources.detail_choice
import com.nutritrack.app.resources.detail_connected
import com.nutritrack.app.resources.detail_last_update
import com.nutritrack.app.resources.detail_no_diary
import com.nutritrack.app.resources.detail_no_update
import com.nutritrack.app.resources.detail_nothing_day
import com.nutritrack.app.resources.detail_plans_only
import com.nutritrack.app.resources.detail_shares
import com.nutritrack.app.resources.detail_since
import com.nutritrack.app.resources.detail_status
import com.nutritrack.app.resources.detail_tab_access
import com.nutritrack.app.resources.detail_tab_day
import com.nutritrack.app.resources.detail_tab_plan
import com.nutritrack.app.resources.detail_totals_only
import com.nutritrack.app.resources.plan_day_target
import com.nutritrack.app.resources.plan_for_day
import com.nutritrack.app.resources.plan_hide
import com.nutritrack.app.resources.plan_meal_targets
import com.nutritrack.app.resources.plan_planned
import com.nutritrack.app.resources.plan_save_template
import com.nutritrack.app.resources.plan_show
import com.nutritrack.app.resources.plan_template_deleted
import com.nutritrack.app.resources.plan_template_saved
import com.nutritrack.app.resources.student_invite_again
import com.nutritrack.app.resources.student_invite_again_hint
import com.nutritrack.app.resources.student_remove
import com.nutritrack.app.resources.student_remove_text
import com.nutritrack.app.resources.student_remove_title
import com.nutritrack.app.resources.student_removed
import com.nutritrack.app.ui.coach.OfflineBanner
import com.nutritrack.app.ui.coach.dateOf
import com.nutritrack.app.ui.components.DateNavigationTitle
import com.nutritrack.app.ui.components.LocalSnackbarHostState
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.components.rememberUndoSnackbar
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.diary.DayPickerDialog
import com.nutritrack.app.ui.diary.DiaryTexts
import com.nutritrack.app.ui.diary.MealNameDialog
import com.nutritrack.app.ui.format.Formatters
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.plans.NewPlanDialog
import com.nutritrack.app.ui.plans.PlanPart
import com.nutritrack.app.ui.plans.PlanSummary
import com.nutritrack.app.ui.plans.macrosText
import com.nutritrack.app.ui.plans.sendPlan
import com.nutritrack.app.ui.plans.withdrawPlan
import com.nutritrack.app.ui.text.getString
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.p2.ContactState
import com.nutritrack.shared.p2.P2Plans
import com.nutritrack.shared.p2.PlanEdits.dayOn
import com.nutritrack.shared.p2.PlanEdits.lastDate
import com.nutritrack.shared.p2.PlanEdits.meal
import com.nutritrack.shared.p2.PlanEdits.planned
import com.nutritrack.shared.p2.PlanEdits.start
import com.nutritrack.shared.p2.envelope.AccessLevel
import com.nutritrack.shared.p2.envelope.Macros
import com.nutritrack.shared.p2.envelope.PlanBody
import com.nutritrack.shared.p2.envelope.PlanDay
import com.nutritrack.shared.p2.envelope.SyncedDay
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import com.nutritrack.app.resources.detail_can_edit
import com.nutritrack.app.resources.detail_edit_yes
import com.nutritrack.app.resources.detail_edit_no
import com.nutritrack.app.resources.student_copy_own_title
import com.nutritrack.app.resources.add_food_title
import com.nutritrack.app.resources.entry_change_food
import com.nutritrack.shared.p2.P2Edits
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.diary.model.DiaryEntry
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.templates.DayTemplate
import com.nutritrack.app.ui.diary.EntryDraft
import com.nutritrack.app.ui.diary.EntrySheet
import com.nutritrack.app.ui.addfood.FoodChooserScreen
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.runtime.remember
import com.nutritrack.app.ui.addfood.amountText

/** One student (UX 3.9). */
@Serializable
data class StudentDetail(val deviceId: String)

/** "Dec 4, 21:10": when the last update arrived. */
internal fun Formatters.dateTimeOf(ms: Long): String {
    val at = Instant.fromEpochMilliseconds(ms).toLocalDateTime(TimeZone.currentSystemDefault())
    return "${dates.shortDate(at.date)}, ${dates.time(at.time)}"
}

/** What the Day tab shows for one date. */
sealed interface DayTab {
    /**
     * Read-only. [notApplied]: what the student's phone did not apply of this coach's changes, on any day: the coach
     * may not edit (any more), and the lines say why nothing happened.
     */
    data class Shown(val day: SyncedDay?, val totalsOnly: Boolean, val notApplied: List<P2Edits.NotApplied> = emptyList()) : DayTab

    /** The student lets this coach edit the diary (S5-03 part 4): the day with the coach's changes on top; null: nothing on it. */
    data class Editable(val day: P2Edits.EditedDay?) : DayTab
    data object PlansOnly : DayTab
    data object NoDiary : DayTab
}

data class StudentDetailState(
    val name: String,
    val status: StudentStatus,
    val level: AccessLevel,
    val since: String,
    val lastUpdate: String?,
    val date: LocalDate,
    val today: LocalDate,
    val day: DayTab,
    val offlineOnly: Boolean,
    val plan: PlanSummary? = null,
    /** The plan's day on [date], if the current plan covers it. */
    val planDay: PlanDay? = null,
    val canSend: Boolean = false,
    /** What this coach shares of its own diary with the student (S5-03); [AccessLevel.PLANS_ONLY]: nothing. */
    val sharesMine: AccessLevel = AccessLevel.PLANS_ONLY,
) {
    /** The student has allowed editing: the Day tab edits, and goes on to the days ahead. */
    val canEdit: Boolean get() = day is DayTab.Editable

    /** The last day the Day tab goes to: today, or as far ahead as a day can be written when the coach may edit. */
    val lastDate: LocalDate get() = if (canEdit) today.plus(DatePeriod(days = DiaryService.MAX_DAYS)) else today
}

/** What the Day tab does when the student lets the coach edit; the route gives the actions and opens the sheet. */
class DayEditActions(
    val unit: DisplayUnit = DisplayUnit.G,
    val onOpen: (DiaryEntry) -> Unit = {},
    val onDelete: (DiaryEntry) -> Unit = {},
    val onClear: (Meal, List<DiaryEntry>) -> Unit = { _, _ -> },
    val onAddFood: (Meal) -> Unit = {},
    val onQuickAdd: (Meal) -> Unit = {},
    val onDismiss: (P2Edits.NotApplied) -> Unit = {},
    val onDismissAll: (List<P2Edits.NotApplied>) -> Unit = {},
    val onCopyOwnDay: () -> Unit = {},
    val onApplyTemplate: () -> Unit = {},
)

private sealed interface DayChoosing {
    data object ForDraft : DayChoosing
    data class NewIn(val meal: Meal) : DayChoosing
}

/** What the Plan tab can do; the route opens the dialogs. */
class PlanActions(
    val onNew: () -> Unit = {},
    val onEdit: () -> Unit = {},
    val onSend: () -> Unit = {},
    val onSaveTemplate: () -> Unit = {},
    val onWithdraw: () -> Unit = {},
)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun StudentDetailRoute(
    deviceId: String,
    onBack: () -> Unit,
    onInviteAgain: (String) -> Unit,
    onFoodDatabases: () -> Unit,
    onOpenPlan: (planId: String) -> Unit = {},
    onCopy: (P2Copy.What) -> Unit = {},
    onApplyTemplate: (templateId: Long) -> Unit = {},
) {
    val app = LocalAppCore.current
    val host = LocalSnackbarHostState.current
    val undo = rememberUndoSnackbar()
    val format = LocalFormatters.current
    val status by app.p2.collectAsState()
    val changes by app.changes.collectAsState()
    val contact = status.students.firstOrNull { it.deviceId == deviceId }
    // Removed (here or on another screen): nothing to show.
    LaunchedEffect(contact == null) { if (contact == null) onBack() }
    contact ?: return
    val today = status.today ?: return
    var dateText by rememberSaveable { mutableStateOf(today.toString()) }
    // The student lets this coach edit: the day can be changed, and the days ahead are there to plan.
    val mayEdit = contact.mayEdit
    // A day ahead that was open when the student turned editing off: back to today.
    val date = LocalDate.parse(dateText).let { if (mayEdit) it else minOf(it, today) }
    val day by produceState<SyncedDay?>(null, deviceId, date, changes) {
        value = withContext(Dispatchers.Default) { app.core.p2.days.day(deviceId, date) }
    }
    val edited by produceState<P2Edits.EditedDay?>(null, deviceId, date, changes, mayEdit) {
        value = if (mayEdit) withContext(Dispatchers.Default) { app.core.p2.edits.day(deviceId, date) } else null
    }
    // Without the permission: what was not applied, of every day, because the days ahead cannot be opened then.
    val notApplied by produceState(emptyList<P2Edits.NotApplied>(), deviceId, changes, mayEdit) {
        value = if (mayEdit) emptyList() else withContext(Dispatchers.Default) { app.core.p2.edits.notApplied(deviceId) }
    }
    val unit by produceState(DisplayUnit.G, changes) { value = app.io { profiles.get().displayUnit } }
    val editActions = remember(app, undo, format, deviceId, contact.name) { StudentEditActions(app, undo, format, deviceId, contact.name) }
    // The entry that is being changed or added, with what was typed so far; it outlives the sheet while a food is chosen.
    var draft by remember { mutableStateOf<EntryDraft?>(null) }
    var choosing by remember { mutableStateOf<DayChoosing?>(null) }
    var pickOwnDay by rememberSaveable { mutableStateOf(false) }
    var pickTemplate by rememberSaveable { mutableStateOf(false) }
    val dayTemplates by produceState(emptyList<DayTemplate>(), changes, pickTemplate) {
        if (pickTemplate) value = app.io { templates.list() }
    }
    fun newDraft(meal: Meal) = EntryDraft(app.core.p2.edits.newEntry(date, meal), unit, format::amountText, format::valueForInput)
    val plan by produceState<P2Plans.CoachPlan?>(null, deviceId, changes) {
        value = withContext(Dispatchers.Default) { app.core.p2.plans.currentPlan(deviceId) }
    }
    val templates by produceState(emptyList<P2Plans.Template>(), changes) {
        value = withContext(Dispatchers.Default) { app.core.p2.plans.templates() }
    }
    var newPlan by rememberSaveable { mutableStateOf(false) }
    var saveTemplate by rememberSaveable { mutableStateOf(false) }
    val lastUpdate = status.days[deviceId]?.lastUpdate
    val row = StudentRow(deviceId, contact.name, when (contact.state) {
        ContactState.ACTIVE -> StudentStatus.Active(contact.level)
        ContactState.STOPPED -> StudentStatus.Stopped(format.dateOf(contact.stateAt))
        ContactState.LEFT -> StudentStatus.Left(format.dateOf(contact.stateAt))
        ContactState.GONE -> StudentStatus.Gone
        ContactState.BROKEN -> StudentStatus.Broken
    })
    // The search in place of the screen: for the entry in the sheet ("Change food"), or for a new one in a meal.
    choosing?.let { what ->
        BackHandler { choosing = null }
        FoodChooserScreen(
            onChosen = { target, weighed ->
                val open = when (what) {
                    DayChoosing.ForDraft -> draft
                    is DayChoosing.NewIn -> newDraft(what.meal)
                }
                open?.choose(target, weighed)
                draft = open
                choosing = null
            },
            onBack = { choosing = null },
            title = if (what is DayChoosing.NewIn) Res.string.add_food_title else Res.string.entry_change_food,
        )
        return
    }
    StudentDetailScreen(
        state = StudentDetailState(
            name = contact.name,
            status = row.status,
            level = contact.level,
            since = format.dateOf(contact.since),
            lastUpdate = lastUpdate?.let { format.dateTimeOf(it) },
            date = date,
            today = today,
            day = when {
                contact.state != ContactState.ACTIVE -> DayTab.NoDiary
                contact.level == AccessLevel.PLANS_ONLY -> DayTab.PlansOnly
                mayEdit -> DayTab.Editable(edited)
                else -> DayTab.Shown(day, totalsOnly = contact.level == AccessLevel.TOTALS, notApplied = notApplied)
            },
            offlineOnly = status.offlineOnly,
            plan = plan?.let { PlanSummary(it.planId, it.body.name, it.body.start(), it.body.lastDate(), it.status) },
            // A withdrawn plan is not the student's plan from the day it was withdrawn on.
            planDay = plan?.takeUnless { p -> (p.status as? P2Plans.Status.Withdrawn)?.let { date >= it.on } == true }?.body?.dayOn(date),
            canSend = contact.reachable,
            sharesMine = contact.coachLevel,
        ),
        planActions = PlanActions(
            onNew = { newPlan = true },
            onEdit = { plan?.let { onOpenPlan(it.planId) } },
            onSend = { plan?.let { p -> app.scope.launch { app.sendPlan(p.planId, host) } } },
            onSaveTemplate = { saveTemplate = true },
            onWithdraw = { plan?.let { p -> app.scope.launch { app.withdrawPlan(p.planId, host) } } },
        ),
        banner = {
            UpdateRequiredBanner()
            com.nutritrack.app.ui.coach.MovedCardRoute(Modifier.padding(16.dp))
        },
        onBack = onBack,
        onDateChange = { dateText = it.toString() },
        onRemove = {
            app.scope.launch {
                withContext(Dispatchers.Default) { app.core.p2.sharing.removeStudent(deviceId) }
                app.changed()
                host.showSnackbar(getString(Res.string.student_removed))
            }
        },
        onInviteAgain = { onInviteAgain(deviceId) },
        onFoodDatabases = onFoodDatabases,
        // The dialog shows the snackbar itself while it is open; the same one goes on here when it closes.
        showSnackbars = !newPlan,
        onShareMine = { level ->
            app.scope.launch {
                val done = withContext(Dispatchers.Default) { app.core.p2.sharing.shareWithStudent(deviceId, level) }
                app.changed()
                if (done) host.showSnackbar(getString(Res.string.change_done))
            }
        },
        onCopy = onCopy,
        edit = DayEditActions(
            unit = unit,
            onOpen = { draft = EntryDraft(it, unit, format::amountText, format::valueForInput) },
            onDelete = editActions::delete,
            onClear = editActions::clearMeal,
            onAddFood = { choosing = DayChoosing.NewIn(it) },
            onQuickAdd = { draft = newDraft(it) },
            onDismiss = { editActions.dismiss(it) },
            onDismissAll = { editActions.dismiss(it) },
            onCopyOwnDay = { pickOwnDay = true },
            onApplyTemplate = { pickTemplate = true },
        ),
    )
    draft?.let { open ->
        EntrySheet(
            draft = open,
            unit = unit,
            actions = editActions,
            onChangeFood = { choosing = DayChoosing.ForDraft },
            onDismiss = { draft = null },
        )
    }
    if (pickOwnDay) {
        // The coach's own day of the same date first: "what I eat on that day".
        DayPickerDialog(
            initial = date,
            onPick = { pickOwnDay = false; editActions.copyOwnDay(it, date) },
            onDismiss = { pickOwnDay = false },
            title = stringResource(Res.string.student_copy_own_title),
        )
    }
    if (pickTemplate) {
        TemplatePickDialog(dayTemplates, onPick = { pickTemplate = false; onApplyTemplate(it.id) }, onDismiss = { pickTemplate = false })
    }
    if (newPlan) {
        // A new plan starts the day after the current one ends, or today.
        val start = plan?.body?.lastDate()?.plus(DatePeriod(days = 1))?.takeIf { it > today } ?: today
        NewPlanDialog(
            defaultStart = start,
            templates = templates,
            onCreate = { name, from, days, template ->
                newPlan = false
                app.scope.launch {
                    val created = withContext(Dispatchers.Default) { app.core.p2.plans.newPlan(deviceId, name, from, days, template) }
                    app.changed()
                    onOpenPlan(created.planId)
                }
            },
            onDeleteTemplate = { t ->
                // At once, with Undo, like every other delete (UX 3.10). The snackbar shows inside the dialog.
                app.scope.launch {
                    val deleted = withContext(Dispatchers.Default) { app.core.p2.plans.deleteTemplate(t.id) }
                    app.changed()
                    if (deleted != null && undo.show(getString(Res.string.plan_template_deleted))) {
                        withContext(Dispatchers.Default) { app.core.p2.plans.restoreTemplate(deleted) }
                        app.changed()
                    }
                }
            },
            onDismiss = { newPlan = false },
        )
    }
    val current = plan
    if (saveTemplate && current != null) {
        MealNameDialog(
            title = stringResource(Res.string.plan_save_template),
            initialName = current.body.name,
            onSave = { name ->
                saveTemplate = false
                app.scope.launch {
                    withContext(Dispatchers.Default) { app.core.p2.plans.saveTemplate(name, current.body) }
                    app.changed()
                    host.showSnackbar(getString(Res.string.plan_template_saved))
                }
            },
            onDismiss = { saveTemplate = false },
        )
    }
}

/**
 * A student (UX 3.9): Day, read-only with the diary's date navigation, and Access. A day the level does not allow
 * explains why instead of hiding; the last update is always labelled, so old data is not taken for today's.
 */
@Composable
fun StudentDetailScreen(
    state: StudentDetailState,
    onBack: () -> Unit,
    onDateChange: (LocalDate) -> Unit,
    onRemove: () -> Unit,
    onInviteAgain: () -> Unit,
    onFoodDatabases: () -> Unit,
    modifier: Modifier = Modifier,
    planActions: PlanActions = PlanActions(),
    banner: @Composable () -> Unit = {},
    showSnackbars: Boolean = true,
    onShareMine: (AccessLevel) -> Unit = {},
    onCopy: (P2Copy.What) -> Unit = {},
    edit: DayEditActions = DayEditActions(),
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var calendar by rememberSaveable { mutableStateOf(false) }
    var confirmRemove by rememberSaveable { mutableStateOf(false) }
    var sharing by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        modifier = modifier,
        topBar = { NutriTopAppBar(state.name, onBack = onBack) },
        snackbarHost = { if (showSnackbars) NutriSnackbarHost() },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            PrimaryScrollableTabRow(selectedTabIndex = tab, edgePadding = 16.dp) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(Res.string.detail_tab_day)) })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(Res.string.detail_tab_plan)) })
                Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text(stringResource(Res.string.detail_tab_access)) })
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                banner()
                if (state.offlineOnly) OfflineBanner(onFoodDatabases, Modifier.padding(16.dp))
                when (tab) {
                    0 -> DayPart(state, onDateChange, onOpenCalendar = { calendar = true }, onCopy = onCopy, edit = edit)
                    1 -> PlanPart(
                        plan = state.plan,
                        studentName = state.name,
                        canSend = state.canSend,
                        onNew = planActions.onNew,
                        onEdit = planActions.onEdit,
                        onSend = planActions.onSend,
                        onSaveTemplate = planActions.onSaveTemplate,
                        onWithdraw = planActions.onWithdraw,
                    )
                    else -> AccessPart(state, onRemove = { confirmRemove = true }, onInviteAgain = onInviteAgain, onShareMine = { sharing = true })
                }
            }
        }
    }
    if (calendar) {
        DayPickerDialog(state.date, onPick = { onDateChange(minOf(it, state.lastDate)); calendar = false }, onDismiss = { calendar = false })
    }
    if (sharing) {
        ShareMineDialog(state.name, state.sharesMine, onDismiss = { sharing = false }) {
            sharing = false
            onShareMine(it)
        }
    }
    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text(stringResource(Res.string.student_remove_title, state.name)) },
            text = { Text(stringResource(Res.string.student_remove_text), Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    onRemove()
                }) { Text(stringResource(Res.string.student_remove)) }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text(stringResource(Res.string.coach_cancel)) } },
        )
    }
}

@Composable
private fun DayPart(
    state: StudentDetailState,
    onDateChange: (LocalDate) -> Unit,
    onOpenCalendar: () -> Unit,
    onCopy: (P2Copy.What) -> Unit,
    edit: DayEditActions,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val dates = LocalFormatters.current.dates
    when (val day = state.day) {
        is DayTab.Editable -> {
            DateNavigationTitle(
                date = state.date,
                today = state.today,
                onDateChange = { onDateChange(minOf(it, state.lastDate)) },
                onOpenCalendar = onOpenCalendar,
                modifier = Modifier.padding(horizontal = 8.dp),
                lastDate = state.lastDate,
            )
            Text(
                state.lastUpdate?.let { stringResource(Res.string.detail_last_update, it) } ?: stringResource(Res.string.detail_no_update),
                style = MaterialTheme.typography.bodySmall,
                color = muted,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            )
            EditableStudentDay(
                day = day.day,
                date = state.date,
                studentName = state.name,
                unit = edit.unit,
                onOpen = edit.onOpen,
                onDelete = edit.onDelete,
                onClear = edit.onClear,
                onAddFood = edit.onAddFood,
                onQuickAdd = edit.onQuickAdd,
                onCopy = onCopy,
                onDismiss = edit.onDismiss,
                onDismissAll = edit.onDismissAll,
            )
            CopyInButtons(edit.onCopyOwnDay, edit.onApplyTemplate, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp))
            CopyDayButtons(
                // What the student's phone has sent can be copied; what is still on its way is not there yet.
                onCopyDay = if (day.day?.lines.orEmpty().none { it.index != null }) null else ({ onCopy(P2Copy.What.Day(state.date)) }),
                onCopyWeek = { onCopy(P2Copy.What.Week(dates.weekContaining(state.date).first())) },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            state.planDay?.let { PlanOfDay(it) }
        }
        DayTab.PlansOnly -> {
            Body(stringResource(Res.string.detail_plans_only, state.name))
            state.planDay?.let { PlanOfDay(it) }
        }
        DayTab.NoDiary -> {
            Body(statusText(state.status))
            Body(stringResource(Res.string.detail_no_diary, state.name))
        }
        is DayTab.Shown -> {
            DateNavigationTitle(
                date = state.date,
                today = state.today,
                onDateChange = { onDateChange(minOf(it, state.today)) },
                onOpenCalendar = onOpenCalendar,
                modifier = Modifier.padding(horizontal = 8.dp),
                lastDate = state.today,
            )
            Text(
                state.lastUpdate?.let { stringResource(Res.string.detail_last_update, it) } ?: stringResource(Res.string.detail_no_update),
                style = MaterialTheme.typography.bodySmall,
                color = muted,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            if (day.notApplied.isNotEmpty()) {
                NotAppliedCard(
                    day.notApplied, state.name, edit.onDismiss, edit.onDismissAll,
                    Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp), otherDays = true,
                )
            }
            val shown = day.day
            if (shown == null) {
                Body(stringResource(Res.string.detail_nothing_day))
            } else {
                // With the full diary: by meal, and every entry and meal can be copied into the coach's own diary.
                SharedDayView(shown, state.date, Modifier.padding(16.dp), onCopy = onCopy.takeIf { !day.totalsOnly })
            }
            if (day.totalsOnly) {
                Body(stringResource(Res.string.detail_totals_only, state.name))
            } else {
                CopyDayButtons(
                    onCopyDay = if (shown?.items.isNullOrEmpty()) null else ({ onCopy(P2Copy.What.Day(state.date)) }),
                    onCopyWeek = { onCopy(P2Copy.What.Week(dates.weekContaining(state.date).first())) },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            state.planDay?.let { PlanOfDay(it) }
        }
    }
}

@Composable
private fun AccessPart(state: StudentDetailState, onRemove: () -> Unit, onInviteAgain: () -> Unit, onShareMine: () -> Unit) {
    val active = state.status is StudentStatus.Active
    ListItem(
        headlineContent = { Text(stringResource(Res.string.detail_status)) },
        supportingContent = { Text(if (active) stringResource(Res.string.detail_connected) else statusText(state.status)) },
    )
    if (active) {
        ListItem(
            headlineContent = { Text(stringResource(Res.string.detail_shares)) },
            supportingContent = { Text(levelName(state.level)) },
        )
        // Whether the student lets this coach edit the diary (S5-03 part 4): the student's choice, said here.
        if (state.level == AccessLevel.FULL) {
            ListItem(
                headlineContent = { Text(stringResource(Res.string.detail_can_edit)) },
                supportingContent = {
                    Text(if (state.canEdit) stringResource(Res.string.detail_edit_yes) else stringResource(Res.string.detail_edit_no, state.name))
                },
            )
        }
    }
    ListItem(
        headlineContent = { Text(stringResource(Res.string.detail_since)) },
        supportingContent = { Text(state.since) },
    )
    Body(stringResource(Res.string.detail_choice))
    // The other direction (S5-03): what the student sees of this coach's own diary. The coach's choice, off at first.
    if (state.canSend) {
        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            stringResource(Res.string.share_mine_heading),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { heading() },
        )
        // The button is under the row, not at its end: with a long name or a large font the question keeps its width.
        ListItem(
            headlineContent = { Text(stringResource(Res.string.share_mine_row, state.name)) },
            supportingContent = { Text(shareMineName(state.sharesMine)) },
        )
        TextButton(onClick = onShareMine, modifier = Modifier.padding(horizontal = 4.dp)) { Text(stringResource(Res.string.coach_change)) }
        Body(stringResource(Res.string.share_mine_hint, state.name))
        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
    }
    // Also for a connection that looks fine here: the student may have a new phone (UX 6.5, "With backup, no phrase").
    if (state.status != StudentStatus.Broken) Body(stringResource(Res.string.student_invite_again_hint, state.name))
    OutlinedButton(onClick = onInviteAgain, modifier = Modifier.padding(horizontal = 16.dp)) {
        Text(stringResource(Res.string.student_invite_again))
    }
    OutlinedButton(onClick = onRemove, modifier = Modifier.padding(16.dp)) { Text(stringResource(Res.string.student_remove)) }
}

@Composable
private fun shareMineName(level: AccessLevel): String = when (level) {
    AccessLevel.PLANS_ONLY -> stringResource(Res.string.share_mine_off)
    AccessLevel.TOTALS -> stringResource(Res.string.level_totals)
    AccessLevel.FULL -> stringResource(Res.string.level_full)
}

/** What the student sees of the coach's own diary: the same three levels a student chooses from, one confirmation. */
@Composable
private fun ShareMineDialog(student: String, current: AccessLevel, onDismiss: () -> Unit, onSave: (AccessLevel) -> Unit) {
    var level by rememberSaveable { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.share_mine_row, student)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Column(Modifier.selectableGroup()) {
                    for ((value, label) in listOf(
                        AccessLevel.PLANS_ONLY to Res.string.share_mine_off,
                        AccessLevel.TOTALS to Res.string.accept_totals,
                        AccessLevel.FULL to Res.string.accept_full,
                    )) {
                        Row(
                            Modifier.fillMaxWidth().selectable(level == value, role = Role.RadioButton) { level = value }
                                .heightIn(min = 48.dp).padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = level == value, onClick = null)
                            Text(stringResource(label), Modifier.padding(start = 12.dp))
                        }
                    }
                }
                Text(
                    stringResource(Res.string.share_mine_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(level) }) { Text(stringResource(Res.string.change_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.coach_cancel)) } },
    )
}

@Composable
private fun Body(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
}

/** The plan beside the student's day (UX 3.9 "the plan for that day as a toggle"): totals, the meals on demand. */
@Composable
private fun PlanOfDay(day: PlanDay) {
    var shown by rememberSaveable { mutableStateOf(false) }
    val format = LocalFormatters.current
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(stringResource(Res.string.plan_for_day), style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
        val style = MaterialTheme.typography.bodyMedium
        day.targets?.let { Text(stringResource(Res.string.plan_day_target, macrosText(it)), style = style) }
        val planned = day.planned()
        if (planned.kcal != null || planned.protein != null) Text(stringResource(Res.string.plan_planned, macrosText(planned)), style = style)
        if (day.meals.isNotEmpty()) {
            TextButton(onClick = { shown = !shown }) { Text(stringResource(if (shown) Res.string.plan_hide else Res.string.plan_show)) }
        }
        if (shown) {
            Meal.entries.forEach { meal ->
                val m = day.meal(meal) ?: return@forEach
                val what = if (m.kind == PlanBody.TARGETS) {
                    stringResource(Res.string.plan_meal_targets, macrosText(m.targets ?: Macros()))
                } else {
                    m.dishes.joinToString(" · ") { "${it.name} ${format.withUnit(format.macro(it.grams), format.units.gram)}" }
                }
                Text("${stringResource(DiaryTexts.mealName(meal))}: $what", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
