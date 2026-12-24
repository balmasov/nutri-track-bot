package com.nutritrack.app.ui.students

import com.nutritrack.app.ui.coach.CopyArgs
import com.nutritrack.app.ui.coach.CopyFromStudent
import com.nutritrack.app.ui.coach.CopyToDiaryRoute
import com.nutritrack.shared.p2.ContactRole
import com.nutritrack.app.ui.more.UpdateRequiredBanner
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import androidx.navigation.toRoute
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.core.StudentDays
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.ic_close
import com.nutritrack.app.resources.ic_flag
import com.nutritrack.app.resources.ic_search
import com.nutritrack.app.resources.invite_action
import com.nutritrack.app.resources.invite_first
import com.nutritrack.app.resources.invite_row
import com.nutritrack.app.resources.invite_row_pending
import com.nutritrack.app.resources.level_full
import com.nutritrack.app.resources.level_totals
import com.nutritrack.app.resources.nav_students
import com.nutritrack.app.resources.student_broken
import com.nutritrack.app.resources.student_flag
import com.nutritrack.app.resources.student_gone
import com.nutritrack.app.resources.student_left
import com.nutritrack.app.resources.student_no_entries
import com.nutritrack.app.resources.student_nothing_today
import com.nutritrack.app.resources.student_plans_only
import com.nutritrack.app.resources.student_stopped
import com.nutritrack.app.resources.student_today
import com.nutritrack.app.resources.students_empty
import com.nutritrack.app.resources.students_flagged
import com.nutritrack.app.resources.students_no_match
import com.nutritrack.app.resources.students_others
import com.nutritrack.app.resources.students_search
import com.nutritrack.app.resources.students_search_close
import com.nutritrack.app.resources.students_title_count
import com.nutritrack.app.resources.unit_days
import com.nutritrack.app.ui.coach.ConfirmPhraseRoute
import com.nutritrack.app.ui.coach.Invite
import com.nutritrack.app.ui.coach.InviteRoute
import com.nutritrack.app.ui.coach.OfflineBanner
import com.nutritrack.app.ui.coach.RecheckCard
import com.nutritrack.app.ui.coach.RecoveryPhraseRoute
import com.nutritrack.app.ui.coach.dateOf
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.format.Formatters
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.navigation.StudentsGraph
import com.nutritrack.app.ui.navigation.leave
import com.nutritrack.app.ui.text.pluralStringResource
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.shared.p2.Contact
import com.nutritrack.shared.p2.ContactState
import com.nutritrack.shared.p2.envelope.AccessLevel
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import com.nutritrack.app.ui.plans.PlanAddFood
import com.nutritrack.app.ui.plans.PlanAddFoodRoute
import com.nutritrack.app.ui.plans.PlanEditor
import com.nutritrack.app.ui.plans.PlanEditorRoute
import org.jetbrains.compose.resources.painterResource
import kotlin.time.Instant
import com.nutritrack.shared.p2.P2Edits
import com.nutritrack.app.core.rememberDataVersion
import androidx.compose.runtime.produceState

/** The first screen of the Students tab (coach mode only). */
@Serializable
data object StudentsHome

/** The occasional phrase re-check, started from the Students tab. */
@Serializable
data object StudentsRecheck

/** "See the words again" from the re-check. */
@Serializable
data object StudentsPhrase

/** Every screen of the Students tab (coach mode only). Add this tab's routes and `composable` entries here. */
fun NavGraphBuilder.studentsGraph(navController: NavHostController, onFoodDatabases: () -> Unit = {}) {
    navigation<StudentsGraph>(startDestination = StudentsHome) {
        composable<StudentsHome> {
            val app = LocalAppCore.current
            val format = LocalFormatters.current
            val status by app.p2.collectAsState()
            StudentsHomeScreen(
                state = StudentsHomeState(
                    students = status.students.map { it.toRow(format, status.days[it.deviceId], status.today) },
                    invites = status.invites.map { InviteRow(it.inviteId, format.dateOf(it.createdAt)) },
                    recheckDue = status.recheckDue,
                    offlineOnly = status.offlineOnly,
                ),
                onInvite = { navController.navigate(Invite()) },
                onOpenInvite = { navController.navigate(Invite(inviteId = it)) },
                onOpenStudent = { navController.navigate(StudentDetail(it)) },
                onRecheck = { navController.navigate(StudentsRecheck) },
                onRecheckLater = { app.write({ p2.identity.snoozeRecheck() }) },
                onFoodDatabases = onFoodDatabases,
                banner = {
                    UpdateRequiredBanner()
                    com.nutritrack.app.ui.coach.MovedCardRoute(Modifier.padding(16.dp))
                    // What became of the copies to students (S5-03 part 4), until each is closed.
                    val version by rememberDataVersion()
                    val sent by produceState(emptyList<P2Edits.Sent>(), version) { value = app.io { p2.edits.sent() } }
                    if (sent.isNotEmpty()) {
                        SentCards(sent, onClose = { one -> app.write({ p2.edits.dismiss(one) }) }, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                    }
                },
            )
        }
        composable<StudentDetail> { entry ->
            StudentDetailRoute(
                deviceId = entry.toRoute<StudentDetail>().deviceId,
                onBack = { navController.leave(entry) },
                onInviteAgain = { navController.navigate(Invite(replaces = it)) },
                onFoodDatabases = onFoodDatabases,
                onOpenPlan = { navController.navigate(PlanEditor(it)) },
                onCopy = { what -> navController.navigate(CopyArgs.fromStudent(entry.toRoute<StudentDetail>().deviceId, what)) },
                onApplyTemplate = { navController.navigate(StudentTemplate(entry.toRoute<StudentDetail>().deviceId, it)) },
            )
        }
        composable<StudentTemplate> { entry ->
            val route = entry.toRoute<StudentTemplate>()
            ToStudentsRoute(ToStudentsSource.Template(route.templateId), onlyStudent = route.deviceId, onDone = { navController.leave(entry) })
        }
        composable<CopyFromStudent> { entry ->
            val route = entry.toRoute<CopyFromStudent>()
            CopyToDiaryRoute(
                deviceId = route.deviceId,
                role = ContactRole.STUDENT,
                what = CopyArgs.what(route.kind, route.date, route.meal, route.index),
                onDone = { navController.leave(entry) },
            )
        }
        composable<PlanEditor> { entry ->
            val planId = entry.toRoute<PlanEditor>().planId
            PlanEditorRoute(
                planId = planId,
                onBack = { navController.leave(entry) },
                onAddFood = { day, meal -> navController.navigate(PlanAddFood(planId, day, meal.dbValue)) },
            )
        }
        composable<PlanAddFood> { entry ->
            PlanAddFoodRoute(entry.toRoute<PlanAddFood>(), onDone = { navController.leave(entry) })
        }
        composable<Invite> { entry ->
            val route = entry.toRoute<Invite>()
            InviteRoute(
                inviteId = route.inviteId,
                replaces = route.replaces,
                onBack = { navController.leave(entry) },
                onFoodDatabases = onFoodDatabases,
            )
        }
        composable<StudentsRecheck> { entry ->
            ConfirmPhraseRoute(
                onBack = { navController.leave(entry) },
                onSeeAgain = { navController.navigate(StudentsPhrase) },
                onConfirmed = { navController.leave(entry) },
                recheck = true,
            )
        }
        composable<StudentsPhrase> { entry -> RecoveryPhraseRoute(onBack = { navController.leave(entry) }, onNext = null) }
    }
}

/** One student in the list (UX 3.8): the name, the state or today's intake, and the "no entries" flag. */
data class StudentRow(
    val deviceId: String,
    val name: String,
    val status: StudentStatus,
    /** Days without entries when the student is flagged (2 or more), else null. */
    val flagDays: Int? = null,
)

sealed interface StudentStatus {
    /** [todayKcal] null: nothing logged today (or plans only). */
    data class Active(val level: AccessLevel, val todayKcal: Double? = null) : StudentStatus
    data class Stopped(val on: String) : StudentStatus
    data class Left(val on: String) : StudentStatus
    data object Gone : StudentStatus
    data object Broken : StudentStatus
}

data class InviteRow(val inviteId: String, val sent: String)

data class StudentsHomeState(
    val students: List<StudentRow>,
    val invites: List<InviteRow>,
    val recheckDue: Boolean,
    val offlineOnly: Boolean,
)

/** The MVP flag (UX 3.8): sharing at least daily totals and no entries for 2 or more days (since connecting, if none). */
internal fun flagDays(contact: Contact, days: StudentDays?, today: LocalDate?): Int? {
    if (today == null || contact.state != ContactState.ACTIVE || contact.level == AccessLevel.PLANS_ONLY) return null
    val since = Instant.fromEpochMilliseconds(contact.since).toLocalDateTime(TimeZone.currentSystemDefault()).date
    val from = days?.lastEntry ?: since
    val without = from.daysUntil(today)
    return without.takeIf { it >= FLAG_AFTER_DAYS }
}

private const val FLAG_AFTER_DAYS = 2

private fun Contact.toRow(format: Formatters, days: StudentDays?, today: LocalDate?) = StudentRow(
    deviceId = deviceId,
    name = name,
    status = when (state) {
        ContactState.ACTIVE -> StudentStatus.Active(level, days?.todayKcal?.takeIf { days.todayEntries > 0 })
        ContactState.STOPPED -> StudentStatus.Stopped(format.dateOf(stateAt))
        ContactState.LEFT -> StudentStatus.Left(format.dateOf(stateAt))
        ContactState.GONE -> StudentStatus.Gone
        ContactState.BROKEN -> StudentStatus.Broken
    },
    flagDays = flagDays(this, days, today),
)

/**
 * Students (UX 3.8): students with no entries for 2+ days first, under their own heading and with a flag and text;
 * then everyone else by name, each row saying today's intake or the state; open invites last. Search filters by name
 * as you type.
 */
@Composable
fun StudentsHomeScreen(
    state: StudentsHomeState,
    onInvite: () -> Unit,
    onOpenInvite: (String) -> Unit,
    onOpenStudent: (String) -> Unit,
    onRecheck: () -> Unit,
    onRecheckLater: () -> Unit,
    onFoodDatabases: () -> Unit,
    modifier: Modifier = Modifier,
    banner: @Composable () -> Unit = {},
) {
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val empty = state.students.isEmpty() && state.invites.isEmpty()
    val shown = state.students
        .filter { query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) }
        .sortedBy { it.name.lowercase() }
    val (flagged, others) = shown.partition { it.flagDays != null }
    Scaffold(
        modifier = modifier,
        topBar = {
            NutriTopAppBar(
                if (state.students.isEmpty()) stringResource(Res.string.nav_students)
                else stringResource(Res.string.students_title_count, state.students.size),
                actions = {
                    if (state.students.isNotEmpty()) {
                        IconButton(onClick = {
                            searching = !searching
                            if (!searching) query = ""
                        }) {
                            Icon(
                                painterResource(if (searching) Res.drawable.ic_close else Res.drawable.ic_search),
                                stringResource(if (searching) Res.string.students_search_close else Res.string.students_search),
                            )
                        }
                    }
                    if (!empty) TextButton(onClick = onInvite) { Text(stringResource(Res.string.invite_action)) }
                },
            )
        },
        snackbarHost = { NutriSnackbarHost() },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            if (searching) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(Res.string.students_search)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            banner()
            if (state.offlineOnly) OfflineBanner(onFoodDatabases, Modifier.padding(16.dp))
            if (state.recheckDue) RecheckCard(onCheck = onRecheck, onLater = onRecheckLater, modifier = Modifier.padding(16.dp))
            if (empty) {
                Text(stringResource(Res.string.students_empty), Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge)
                Button(onClick = onInvite, modifier = Modifier.padding(horizontal = 16.dp)) { Text(stringResource(Res.string.invite_first)) }
            }
            if (shown.isEmpty() && query.isNotBlank()) {
                Text(stringResource(Res.string.students_no_match, query.trim()), Modifier.padding(16.dp))
            }
            if (flagged.isNotEmpty()) {
                SectionHeading(stringResource(Res.string.students_flagged, flagged.size))
                flagged.forEach { StudentListRow(it, onOpenStudent) }
                if (others.isNotEmpty()) SectionHeading(stringResource(Res.string.students_others))
            }
            others.forEach { StudentListRow(it, onOpenStudent) }
            if (query.isBlank()) {
                for (invite in state.invites) {
                    ListItem(
                        headlineContent = { Text(stringResource(Res.string.invite_row)) },
                        supportingContent = { Text(stringResource(Res.string.invite_row_pending, invite.sent)) },
                        modifier = Modifier.clickable { onOpenInvite(invite.inviteId) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp).semantics { heading() },
    )
}

@Composable
private fun StudentListRow(student: StudentRow, onOpen: (String) -> Unit) {
    val flag = student.flagDays
    ListItem(
        headlineContent = { Text(student.name.ifEmpty { "—" }) },
        supportingContent = {
            Text(
                if (flag != null) {
                    stringResource(Res.string.student_no_entries, pluralStringResource(Res.plurals.unit_days, flag, flag.toString()))
                } else {
                    rowText(student.status)
                },
            )
        },
        // Never colour alone: the flag icon goes with the text above.
        trailingContent = if (flag != null) {
            { Icon(painterResource(Res.drawable.ic_flag), stringResource(Res.string.student_flag)) }
        } else {
            null
        },
        modifier = Modifier.clickable { onOpen(student.deviceId) },
    )
}

@Composable
private fun rowText(status: StudentStatus): String {
    val format = LocalFormatters.current
    return when (status) {
        is StudentStatus.Active -> {
            val level = levelName(status.level)
            when {
                status.level == AccessLevel.PLANS_ONLY -> stringResource(Res.string.student_plans_only)
                status.todayKcal == null -> stringResource(Res.string.student_nothing_today, level)
                else -> stringResource(Res.string.student_today, level, format.kcalWithUnit(status.todayKcal))
            }
        }
        else -> statusText(status)
    }
}

/** A state in words: the access level for a connected student, else what happened and when. */
@Composable
internal fun statusText(status: StudentStatus): String = when (status) {
    is StudentStatus.Active -> if (status.level == AccessLevel.PLANS_ONLY) stringResource(Res.string.student_plans_only) else levelName(status.level)
    is StudentStatus.Stopped -> stringResource(Res.string.student_stopped, status.on)
    is StudentStatus.Left -> stringResource(Res.string.student_left, status.on)
    StudentStatus.Gone -> stringResource(Res.string.student_gone)
    StudentStatus.Broken -> stringResource(Res.string.student_broken)
}

@Composable
internal fun levelName(level: AccessLevel): String = when (level) {
    AccessLevel.PLANS_ONLY -> stringResource(Res.string.student_plans_only)
    AccessLevel.TOTALS -> stringResource(Res.string.level_totals)
    AccessLevel.FULL -> stringResource(Res.string.level_full)
}
