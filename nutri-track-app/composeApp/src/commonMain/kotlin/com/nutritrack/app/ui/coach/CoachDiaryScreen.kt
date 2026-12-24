package com.nutritrack.app.ui.coach

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.coach_diary_title
import com.nutritrack.app.resources.coach_diary_totals_only
import com.nutritrack.app.resources.detail_last_update
import com.nutritrack.app.resources.detail_no_update
import com.nutritrack.app.resources.detail_nothing_day
import com.nutritrack.app.ui.components.DateNavigationTitle
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.diary.DayPickerDialog
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.students.dateTimeOf
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.shared.p2.ContactRole
import com.nutritrack.shared.p2.P2Copy
import com.nutritrack.shared.p2.envelope.AccessLevel
import com.nutritrack.shared.p2.envelope.SyncedDay
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/** Coach and sharing → Coach's diary (S5-03 part 3): what the coach shares of its own diary, on the student's phone. */
@Serializable
data object CoachDiary

/**
 * @property totalsOnly the coach shares the totals of a day, not its foods: nothing can be copied
 * @property day what came for [date]; null: nothing
 * @property lastUpdate when a day of the coach last arrived, as a text; null: never
 */
data class CoachDiaryState(
    val coachName: String,
    val totalsOnly: Boolean,
    val date: LocalDate,
    val today: LocalDate,
    val day: SyncedDay?,
    val lastUpdate: String?,
)

@Composable
internal fun CoachDiaryRoute(onBack: () -> Unit, onCopy: (deviceId: String, what: P2Copy.What) -> Unit) {
    val app = LocalAppCore.current
    val format = LocalFormatters.current
    val status by app.p2.collectAsState()
    val changes by app.changes.collectAsState()
    // Sharing was turned off, or the connection ended, while the screen was open: there is nothing to show.
    val coach = status.coach?.takeIf { it.reachable && it.coachLevel != AccessLevel.PLANS_ONLY }
    LaunchedEffect(coach == null) { if (coach == null) onBack() }
    coach ?: return
    val today = status.today ?: return
    var dateText by rememberSaveable { mutableStateOf(today.toString()) }
    val date = LocalDate.parse(dateText)
    val day by produceState<SyncedDay?>(null, coach.deviceId, dateText, changes) {
        value = app.io { p2.days.day(coach.deviceId, date, ContactRole.COACH) }
    }
    val lastUpdate by produceState<Long?>(null, coach.deviceId, changes) {
        value = app.io { p2.days.lastUpdate(coach.deviceId, ContactRole.COACH) }
    }
    CoachDiaryScreen(
        state = CoachDiaryState(
            coachName = coach.name,
            totalsOnly = coach.coachLevel == AccessLevel.TOTALS,
            date = date,
            today = today,
            day = day,
            lastUpdate = lastUpdate?.let { format.dateTimeOf(it) },
        ),
        onBack = onBack,
        onDateChange = { dateText = it.toString() },
        onCopy = { onCopy(coach.deviceId, it) },
    )
}

/**
 * The coach's own diary, read-only, with the diary's date navigation. With the full diary every entry, meal, day
 * and week can be copied into the student's own diary.
 */
@Composable
internal fun CoachDiaryScreen(
    state: CoachDiaryState,
    onBack: () -> Unit,
    onDateChange: (LocalDate) -> Unit,
    onCopy: (P2Copy.What) -> Unit,
) {
    var calendar by rememberSaveable { mutableStateOf(false) }
    val dates = LocalFormatters.current.dates
    Scaffold(
        topBar = { NutriTopAppBar(stringResource(Res.string.coach_diary_title, state.coachName), onBack = onBack) },
        snackbarHost = { NutriSnackbarHost() },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            DateNavigationTitle(
                date = state.date,
                today = state.today,
                onDateChange = { onDateChange(minOf(it, state.today)) },
                onOpenCalendar = { calendar = true },
                modifier = Modifier.padding(horizontal = 8.dp),
                lastDate = state.today,
            )
            Text(
                state.lastUpdate?.let { stringResource(Res.string.detail_last_update, it) } ?: stringResource(Res.string.detail_no_update),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            val day = state.day
            if (day == null) {
                Text(
                    stringResource(Res.string.detail_nothing_day),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            } else {
                SharedDayView(day, state.date, Modifier.padding(16.dp), onCopy = onCopy.takeIf { !state.totalsOnly })
            }
            if (state.totalsOnly) {
                Text(
                    stringResource(Res.string.coach_diary_totals_only, state.coachName),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            } else {
                CopyDayButtons(
                    onCopyDay = if (day?.items.isNullOrEmpty()) null else ({ onCopy(P2Copy.What.Day(state.date)) }),
                    onCopyWeek = { onCopy(P2Copy.What.Week(dates.weekContaining(state.date).first())) },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }
    if (calendar) {
        DayPickerDialog(state.date, onPick = { onDateChange(minOf(it, state.today)); calendar = false }, onDismiss = { calendar = false })
    }
}
