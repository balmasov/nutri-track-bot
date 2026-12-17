package com.nutritrack.app.ui.students

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.nav_students
import com.nutritrack.app.resources.students_empty
import com.nutritrack.app.ui.coach.ConfirmPhraseRoute
import com.nutritrack.app.ui.coach.OfflineBanner
import com.nutritrack.app.ui.coach.RecheckCard
import com.nutritrack.app.ui.coach.RecoveryPhraseRoute
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.navigation.StudentsGraph
import com.nutritrack.app.ui.text.stringResource
import kotlinx.serialization.Serializable
import androidx.compose.foundation.clickable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ListItem
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.navigation.toRoute
import com.nutritrack.app.resources.coach_cancel
import com.nutritrack.app.resources.coach_close
import com.nutritrack.app.resources.invite_action
import com.nutritrack.app.resources.invite_first
import com.nutritrack.app.resources.invite_row
import com.nutritrack.app.resources.invite_row_pending
import com.nutritrack.app.resources.level_full
import com.nutritrack.app.resources.level_totals
import com.nutritrack.app.resources.student_access
import com.nutritrack.app.resources.student_broken
import com.nutritrack.app.resources.student_gone
import com.nutritrack.app.resources.student_invite_again
import com.nutritrack.app.resources.student_left
import com.nutritrack.app.resources.student_plans_only
import com.nutritrack.app.resources.student_remove
import com.nutritrack.app.resources.student_remove_text
import com.nutritrack.app.resources.student_remove_title
import com.nutritrack.app.resources.student_removed
import com.nutritrack.app.resources.student_since
import com.nutritrack.app.resources.student_stopped
import com.nutritrack.app.resources.students_title_count
import com.nutritrack.app.ui.coach.Invite
import com.nutritrack.app.ui.coach.InviteRoute
import com.nutritrack.app.ui.coach.dateOf
import com.nutritrack.app.ui.components.LocalSnackbarHostState
import com.nutritrack.app.ui.format.Formatters
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.shared.p2.Contact
import com.nutritrack.shared.p2.ContactState
import com.nutritrack.shared.p2.envelope.AccessLevel
import kotlinx.coroutines.launch
import com.nutritrack.app.ui.text.getString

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
            val host = LocalSnackbarHostState.current
            val format = LocalFormatters.current
            val status by app.p2.collectAsState()
            StudentsHomeScreen(
                state = StudentsHomeState(
                    students = status.students.map { it.toRow(format) },
                    invites = status.invites.map { InviteRow(it.inviteId, format.dateOf(it.createdAt)) },
                    recheckDue = status.recheckDue,
                    offlineOnly = status.offlineOnly,
                ),
                onInvite = { navController.navigate(Invite()) },
                onOpenInvite = { navController.navigate(Invite(inviteId = it)) },
                onInviteAgain = { navController.navigate(Invite(replaces = it)) },
                onRemove = { deviceId ->
                    app.scope.launch {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { app.core.p2.sharing.removeStudent(deviceId) }
                        app.changed()
                        host.showSnackbar(getString(Res.string.student_removed))
                    }
                },
                onRecheck = { navController.navigate(StudentsRecheck) },
                onRecheckLater = { app.write({ p2.identity.snoozeRecheck() }) },
                onFoodDatabases = onFoodDatabases,
            )
        }
        composable<Invite> { entry ->
            val route = entry.toRoute<Invite>()
            InviteRoute(
                inviteId = route.inviteId,
                replaces = route.replaces,
                onBack = { navController.popBackStack() },
                onFoodDatabases = onFoodDatabases,
            )
        }
        composable<StudentsRecheck> {
            ConfirmPhraseRoute(
                onBack = { navController.popBackStack() },
                onSeeAgain = { navController.navigate(StudentsPhrase) },
                onConfirmed = { navController.popBackStack() },
                recheck = true,
            )
        }
        composable<StudentsPhrase> { RecoveryPhraseRoute(onBack = { navController.popBackStack() }, onNext = null) }
    }
}

/** One student in the list: the name and what the row says about the connection (UX 3.8). */
data class StudentRow(
    val deviceId: String,
    val name: String,
    val status: StudentStatus,
    val since: String,
    val level: AccessLevel,
)

sealed interface StudentStatus {
    data class Active(val level: AccessLevel) : StudentStatus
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

private fun Contact.toRow(format: Formatters) = StudentRow(
    deviceId = deviceId,
    name = name,
    status = when (state) {
        ContactState.ACTIVE -> StudentStatus.Active(level)
        ContactState.STOPPED -> StudentStatus.Stopped(format.dateOf(stateAt))
        ContactState.LEFT -> StudentStatus.Left(format.dateOf(stateAt))
        ContactState.GONE -> StudentStatus.Gone
        ContactState.BROKEN -> StudentStatus.Broken
    },
    since = format.dateOf(since),
    level = level,
)

/**
 * Students (UX 3.8): open invites and students, each row saying the access level or the state; the Invite button in
 * the bar and in the empty state. Days, flags and the student detail come with day sync.
 */
@Composable
fun StudentsHomeScreen(
    state: StudentsHomeState,
    onInvite: () -> Unit,
    onOpenInvite: (String) -> Unit,
    onInviteAgain: (String) -> Unit,
    onRemove: (String) -> Unit,
    onRecheck: () -> Unit,
    onRecheckLater: () -> Unit,
    onFoodDatabases: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val empty = state.students.isEmpty() && state.invites.isEmpty()
    Scaffold(
        modifier = modifier,
        topBar = {
            NutriTopAppBar(
                if (state.students.isEmpty()) stringResource(Res.string.nav_students)
                else stringResource(Res.string.students_title_count, state.students.size),
                actions = { if (!empty) TextButton(onClick = onInvite) { Text(stringResource(Res.string.invite_action)) } },
            )
        },
        snackbarHost = { NutriSnackbarHost() },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            if (state.offlineOnly) OfflineBanner(onFoodDatabases, Modifier.padding(16.dp))
            if (state.recheckDue) RecheckCard(onCheck = onRecheck, onLater = onRecheckLater, modifier = Modifier.padding(16.dp))
            if (empty) {
                Text(stringResource(Res.string.students_empty), Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge)
                Button(onClick = onInvite, modifier = Modifier.padding(horizontal = 16.dp)) { Text(stringResource(Res.string.invite_first)) }
            }
            for (student in state.students) {
                ListItem(
                    headlineContent = { Text(student.name.ifEmpty { "—" }) },
                    supportingContent = { Text(statusText(student.status)) },
                    modifier = Modifier.clickable { open = student.deviceId },
                )
            }
            for (invite in state.invites) {
                ListItem(
                    headlineContent = { Text(stringResource(Res.string.invite_row)) },
                    supportingContent = { Text(stringResource(Res.string.invite_row_pending, invite.sent)) },
                    modifier = Modifier.clickable { onOpenInvite(invite.inviteId) },
                )
            }
        }
    }
    val student = state.students.firstOrNull { it.deviceId == open }
    if (student != null) StudentDialog(student, onDismiss = { open = null }, onRemove = {
        open = null
        onRemove(student.deviceId)
    }, onInviteAgain = {
        open = null
        onInviteAgain(student.deviceId)
    })
}

@Composable
private fun statusText(status: StudentStatus): String = when (status) {
    is StudentStatus.Active -> when (status.level) {
        AccessLevel.PLANS_ONLY -> stringResource(Res.string.student_plans_only)
        AccessLevel.TOTALS -> stringResource(Res.string.level_totals)
        AccessLevel.FULL -> stringResource(Res.string.level_full)
    }
    is StudentStatus.Stopped -> stringResource(Res.string.student_stopped, status.on)
    is StudentStatus.Left -> stringResource(Res.string.student_left, status.on)
    StudentStatus.Gone -> stringResource(Res.string.student_gone)
    StudentStatus.Broken -> stringResource(Res.string.student_broken)
}

/** A student's connection: since when, what they share, and Remove (one plain confirmation) or Invite again. */
@Composable
private fun StudentDialog(student: StudentRow, onDismiss: () -> Unit, onRemove: () -> Unit, onInviteAgain: () -> Unit) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    if (confirm) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(Res.string.student_remove_title, student.name)) },
            text = { Text(stringResource(Res.string.student_remove_text), Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton(onClick = onRemove) { Text(stringResource(Res.string.student_remove)) } },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.coach_cancel)) } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(student.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(Res.string.student_since, student.since))
                Text(stringResource(Res.string.student_access, statusText(student.status)))
            }
        },
        confirmButton = {
            if (student.status == StudentStatus.Broken) {
                TextButton(onClick = onInviteAgain) { Text(stringResource(Res.string.student_invite_again)) }
            } else {
                TextButton(onClick = { confirm = true }) { Text(stringResource(Res.string.student_remove)) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.coach_close)) } },
    )
}
