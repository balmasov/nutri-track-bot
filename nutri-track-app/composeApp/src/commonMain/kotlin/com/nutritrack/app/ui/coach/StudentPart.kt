package com.nutritrack.app.ui.coach

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.accept_full
import com.nutritrack.app.resources.accept_nothing
import com.nutritrack.app.resources.accept_totals
import com.nutritrack.app.resources.change_save
import com.nutritrack.app.resources.change_title
import com.nutritrack.app.resources.coach_broken_state
import com.nutritrack.app.resources.coach_can_see
import com.nutritrack.app.resources.coach_cancel
import com.nutritrack.app.resources.coach_change
import com.nutritrack.app.resources.coach_forget
import com.nutritrack.app.resources.coach_gone_state
import com.nutritrack.app.resources.coach_last_sent
import com.nutritrack.app.resources.coach_leave
import com.nutritrack.app.resources.coach_leave_confirm
import com.nutritrack.app.resources.coach_leave_text
import com.nutritrack.app.resources.coach_leave_title
import com.nutritrack.app.resources.coach_never_sent
import com.nutritrack.app.resources.coach_sees_nothing
import com.nutritrack.app.resources.coach_share_again
import com.nutritrack.app.resources.coach_sharing_offline
import com.nutritrack.app.resources.coach_stop
import com.nutritrack.app.resources.coach_stop_text
import com.nutritrack.app.resources.coach_stop_title
import com.nutritrack.app.resources.coach_stopped_state
import com.nutritrack.app.resources.have_coach
import com.nutritrack.app.resources.have_coach_text
import com.nutritrack.app.resources.level_full
import com.nutritrack.app.resources.level_totals
import com.nutritrack.app.resources.more_food_databases
import com.nutritrack.app.resources.coach_diary_off
import com.nutritrack.app.resources.coach_diary_open
import com.nutritrack.app.resources.coach_diary_row
import com.nutritrack.app.resources.coach_diary_shared_full
import com.nutritrack.app.resources.coach_diary_shared_totals
import com.nutritrack.app.resources.scan_invite
import com.nutritrack.app.resources.sharing_plan
import com.nutritrack.app.resources.your_coach
import com.nutritrack.app.resources.your_coach_row
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.shared.p2.envelope.AccessLevel
import com.nutritrack.app.resources.edit_perm_title
import com.nutritrack.app.resources.edit_perm_text
import com.nutritrack.app.resources.edit_perm_needs_full
import com.nutritrack.app.resources.edit_perm_on
import com.nutritrack.app.resources.edit_perm_off
import com.nutritrack.app.resources.edit_perm_confirm_title
import com.nutritrack.app.resources.edit_perm_allow
import androidx.compose.material3.Switch
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription

/** The student's side of Coach and sharing (UX 3.11): the coach, what they see, and the ways to change or stop. */
data class StudentPartState(
    val coachName: String,
    val since: String,
    val level: AccessLevel,
    val recipes: Boolean,
    /** Sharing stopped on this date (plans still arrive); null: not stopped. */
    val stoppedOn: String?,
    /** The coach ended the connection on this date; null: connected. */
    val goneOn: String?,
    /** The connection was broken by a restore without the keys (then [goneOn] is set too). */
    val broken: Boolean = false,
    val lastSent: String?,
    val offlineOnly: Boolean,
    val busy: Boolean = false,
    /** "December · Dec 21 – Dec 27": the coach's plan that runs today or comes next. */
    val plan: String? = null,
    /** What the coach shares of the coach's own diary (S5-03); [AccessLevel.PLANS_ONLY]: nothing. */
    val coachShares: AccessLevel = AccessLevel.PLANS_ONLY,
    /** "Can edit my diary" is on (S5-03 part 4); it can only be on with the full diary, shared. */
    val canEdit: Boolean = false,
)

@Composable
fun StudentPart(
    state: StudentPartState,
    onChange: (AccessLevel) -> Unit,
    onStop: () -> Unit,
    onLeave: () -> Unit,
    onFoodDatabases: () -> Unit,
    onOpenCoachDiary: () -> Unit = {},
    onEdit: (Boolean) -> Unit = {},
) {
    var changing by rememberSaveable { mutableStateOf(false) }
    var confirmEdit by rememberSaveable { mutableStateOf(false) }
    var confirmStop by rememberSaveable { mutableStateOf(false) }
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    val coach = state.coachName
    Column {
        CoachHeading(stringResource(Res.string.your_coach), Modifier.padding(horizontal = 16.dp))
        if (state.offlineOnly && state.goneOn == null) {
            Body(stringResource(Res.string.coach_sharing_offline), Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            TextButton(onClick = onFoodDatabases, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text(stringResource(Res.string.more_food_databases))
            }
        }
        if (state.goneOn != null) {
            Body(
                if (state.broken) stringResource(Res.string.coach_broken_state, coach) else stringResource(Res.string.coach_gone_state, coach, state.goneOn),
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            OutlinedButton(onClick = onLeave, enabled = !state.busy, modifier = Modifier.padding(horizontal = 16.dp)) {
                Text(stringResource(Res.string.coach_forget))
            }
        } else {
            ListItem(headlineContent = { Text(stringResource(Res.string.your_coach_row, coach, state.since)) })
            ListItem(
                headlineContent = { Text(stringResource(Res.string.coach_can_see)) },
                supportingContent = {
                    Text(
                        if (state.stoppedOn != null) {
                            stringResource(Res.string.coach_stopped_state, state.stoppedOn)
                        } else {
                            levelText(state.level)
                        },
                    )
                },
                trailingContent = {
                    TextButton(onClick = { changing = true }, enabled = !state.busy) {
                        Text(stringResource(if (state.stoppedOn != null) Res.string.coach_share_again else Res.string.coach_change))
                    }
                },
            )
            // "Can edit my diary": a switch of its own beside the level. Off takes effect at once; on asks first and
            // says what it allows.
            val fullDiary = state.level == AccessLevel.FULL && state.stoppedOn == null
            val editOn = state.canEdit && fullDiary
            val stateText = stringResource(if (editOn) Res.string.edit_perm_on else Res.string.edit_perm_off)
            ListItem(
                headlineContent = { Text(stringResource(Res.string.edit_perm_title)) },
                supportingContent = {
                    Text(if (fullDiary) stringResource(Res.string.edit_perm_text, coach) else stringResource(Res.string.edit_perm_needs_full))
                },
                trailingContent = { Switch(checked = editOn, onCheckedChange = null, enabled = fullDiary && !state.busy) },
                modifier = Modifier
                    .toggleable(value = editOn, enabled = fullDiary && !state.busy, role = Role.Switch) { on ->
                        if (on) confirmEdit = true else onEdit(false)
                    }
                    .semantics { stateDescription = stateText },
            )
            ListItem(
                headlineContent = { Text(stringResource(Res.string.coach_last_sent)) },
                supportingContent = { Text(state.lastSent ?: stringResource(Res.string.coach_never_sent)) },
            )
            state.plan?.let { ListItem(headlineContent = { Text(stringResource(Res.string.sharing_plan)) }, supportingContent = { Text(it) }) }
            // The other direction: what the coach lets this phone see of the coach's own diary.
            ListItem(
                headlineContent = { Text(stringResource(Res.string.coach_diary_row)) },
                supportingContent = {
                    Text(
                        stringResource(
                            when (state.coachShares) {
                                AccessLevel.PLANS_ONLY -> Res.string.coach_diary_off
                                AccessLevel.TOTALS -> Res.string.coach_diary_shared_totals
                                AccessLevel.FULL -> Res.string.coach_diary_shared_full
                            },
                            coach,
                        ),
                    )
                },
            )
            // Under the row, not at its end: the sentence keeps its width at a large font.
            if (state.coachShares != AccessLevel.PLANS_ONLY) {
                TextButton(onClick = onOpenCoachDiary, modifier = Modifier.padding(horizontal = 4.dp)) {
                    Text(stringResource(Res.string.coach_diary_open))
                }
            }
            androidx.compose.foundation.layout.FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            ) {
                if (state.stoppedOn == null) {
                    OutlinedButton(onClick = { confirmStop = true }, enabled = !state.busy) { Text(stringResource(Res.string.coach_stop)) }
                }
                OutlinedButton(onClick = { confirmLeave = true }, enabled = !state.busy) { Text(stringResource(Res.string.coach_leave)) }
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
    }
    if (changing) {
        ChangeAccessDialog(coach, if (state.stoppedOn != null) AccessLevel.PLANS_ONLY else state.level, onDismiss = { changing = false }) {
            changing = false
            onChange(it)
        }
    }
    if (confirmEdit) {
        AlertDialog(
            onDismissRequest = { confirmEdit = false },
            title = { Text(stringResource(Res.string.edit_perm_confirm_title, coach)) },
            text = { Text(stringResource(Res.string.edit_perm_text, coach), Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(onClick = {
                    confirmEdit = false
                    onEdit(true)
                }) { Text(stringResource(Res.string.edit_perm_allow)) }
            },
            dismissButton = { TextButton(onClick = { confirmEdit = false }) { Text(stringResource(Res.string.coach_cancel)) } },
        )
    }
    if (confirmStop) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text(stringResource(Res.string.coach_stop_title, coach)) },
            text = { Text(stringResource(Res.string.coach_stop_text), Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(onClick = {
                    confirmStop = false
                    onStop()
                }) { Text(stringResource(Res.string.coach_stop)) }
            },
            dismissButton = { TextButton(onClick = { confirmStop = false }) { Text(stringResource(Res.string.coach_cancel)) } },
        )
    }
    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text(stringResource(Res.string.coach_leave_title, coach)) },
            text = { Text(stringResource(Res.string.coach_leave_text), Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(onClick = {
                    confirmLeave = false
                    onLeave()
                }) { Text(stringResource(Res.string.coach_leave_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text(stringResource(Res.string.coach_cancel)) } },
        )
    }
}

/** No coach yet: how to connect (the link opens the app; or scan the QR here). */
@Composable
fun HaveCoachPart(onScan: () -> Unit) {
    Column {
        CoachHeading(stringResource(Res.string.have_coach), Modifier.padding(horizontal = 16.dp))
        Body(stringResource(Res.string.have_coach_text), Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        Button(onClick = onScan, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { Text(stringResource(Res.string.scan_invite)) }
        HorizontalDivider(Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** The level in a few words, as the coach row and the student list say it. */
@Composable
fun levelText(level: AccessLevel): String = when (level) {
    AccessLevel.PLANS_ONLY -> stringResource(Res.string.coach_sees_nothing)
    AccessLevel.TOTALS -> stringResource(Res.string.level_totals)
    AccessLevel.FULL -> stringResource(Res.string.level_full)
}

/** The same three choices as the invite, with the current one selected; one confirmation, no extra steps (UX 6.4). */
@Composable
private fun ChangeAccessDialog(coach: String, current: AccessLevel, onDismiss: () -> Unit, onSave: (AccessLevel) -> Unit) {
    var level by rememberSaveable { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.change_title, coach)) },
        text = {
            Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
                for ((value, label) in listOf(
                    AccessLevel.PLANS_ONLY to Res.string.accept_nothing,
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
        },
        confirmButton = { TextButton(onClick = { onSave(level) }) { Text(stringResource(Res.string.change_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.coach_cancel)) } },
    )
}
