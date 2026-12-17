package com.nutritrack.app.ui.students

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
import com.nutritrack.app.resources.detail_totals_only
import com.nutritrack.app.resources.student_invite_again
import com.nutritrack.app.resources.student_remove
import com.nutritrack.app.resources.student_remove_text
import com.nutritrack.app.resources.student_remove_title
import com.nutritrack.app.resources.student_removed
import com.nutritrack.app.ui.coach.OfflineBanner
import com.nutritrack.app.ui.coach.SyncedDayView
import com.nutritrack.app.ui.coach.dateOf
import com.nutritrack.app.ui.components.DateNavigationTitle
import com.nutritrack.app.ui.components.LocalSnackbarHostState
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.diary.DayPickerDialog
import com.nutritrack.app.ui.format.Formatters
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.text.getString
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.shared.p2.ContactState
import com.nutritrack.shared.p2.envelope.AccessLevel
import com.nutritrack.shared.p2.envelope.SyncedDay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlin.time.Instant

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
    data class Shown(val day: SyncedDay?, val totalsOnly: Boolean) : DayTab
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
)

@Composable
fun StudentDetailRoute(deviceId: String, onBack: () -> Unit, onInviteAgain: (String) -> Unit, onFoodDatabases: () -> Unit) {
    val app = LocalAppCore.current
    val host = LocalSnackbarHostState.current
    val format = LocalFormatters.current
    val status by app.p2.collectAsState()
    val changes by app.changes.collectAsState()
    val contact = status.students.firstOrNull { it.deviceId == deviceId }
    // Removed (here or on another screen): nothing to show.
    LaunchedEffect(contact == null) { if (contact == null) onBack() }
    contact ?: return
    val today = status.today ?: return
    var dateText by rememberSaveable { mutableStateOf(today.toString()) }
    val date = LocalDate.parse(dateText)
    val day by produceState<SyncedDay?>(null, deviceId, dateText, changes) {
        value = withContext(Dispatchers.Default) { app.core.p2.days.day(deviceId, date) }
    }
    val lastUpdate = status.days[deviceId]?.lastUpdate
    val row = StudentRow(deviceId, contact.name, when (contact.state) {
        ContactState.ACTIVE -> StudentStatus.Active(contact.level)
        ContactState.STOPPED -> StudentStatus.Stopped(format.dateOf(contact.stateAt))
        ContactState.LEFT -> StudentStatus.Left(format.dateOf(contact.stateAt))
        ContactState.GONE -> StudentStatus.Gone
        ContactState.BROKEN -> StudentStatus.Broken
    })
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
                else -> DayTab.Shown(day, totalsOnly = contact.level == AccessLevel.TOTALS)
            },
            offlineOnly = status.offlineOnly,
        ),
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
    )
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
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var calendar by rememberSaveable { mutableStateOf(false) }
    var confirmRemove by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        modifier = modifier,
        topBar = { NutriTopAppBar(state.name, onBack = onBack) },
        snackbarHost = { NutriSnackbarHost() },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            PrimaryScrollableTabRow(selectedTabIndex = tab, edgePadding = 16.dp) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(Res.string.detail_tab_day)) })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(Res.string.detail_tab_access)) })
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                if (state.offlineOnly) OfflineBanner(onFoodDatabases, Modifier.padding(16.dp))
                when (tab) {
                    0 -> DayPart(state, onDateChange, onOpenCalendar = { calendar = true })
                    else -> AccessPart(state, onRemove = { confirmRemove = true }, onInviteAgain = onInviteAgain)
                }
            }
        }
    }
    if (calendar) {
        DayPickerDialog(state.date, onPick = { onDateChange(minOf(it, state.today)); calendar = false }, onDismiss = { calendar = false })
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
private fun DayPart(state: StudentDetailState, onDateChange: (LocalDate) -> Unit, onOpenCalendar: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    when (val day = state.day) {
        DayTab.PlansOnly -> Body(stringResource(Res.string.detail_plans_only, state.name))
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
            val shown = day.day
            if (shown == null) {
                Body(stringResource(Res.string.detail_nothing_day))
            } else {
                SyncedDayView(shown, Modifier.padding(16.dp), showDate = false)
            }
            if (day.totalsOnly) Body(stringResource(Res.string.detail_totals_only, state.name))
        }
    }
}

@Composable
private fun AccessPart(state: StudentDetailState, onRemove: () -> Unit, onInviteAgain: () -> Unit) {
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
    }
    ListItem(
        headlineContent = { Text(stringResource(Res.string.detail_since)) },
        supportingContent = { Text(state.since) },
    )
    Body(stringResource(Res.string.detail_choice))
    if (state.status == StudentStatus.Broken) {
        OutlinedButton(onClick = onInviteAgain, modifier = Modifier.padding(horizontal = 16.dp)) {
            Text(stringResource(Res.string.student_invite_again))
        }
    }
    OutlinedButton(onClick = onRemove, modifier = Modifier.padding(16.dp)) { Text(stringResource(Res.string.student_remove)) }
}

@Composable
private fun Body(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
}
