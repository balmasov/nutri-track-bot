package com.nutritrack.app.ui.devices

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.nutritrack.app.core.DeviceSync
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.coach_cancel
import com.nutritrack.app.resources.devices_gone
import com.nutritrack.app.resources.devices_intro
import com.nutritrack.app.resources.devices_last
import com.nutritrack.app.resources.devices_last_none
import com.nutritrack.app.resources.devices_link
import com.nutritrack.app.resources.devices_link_more
import com.nutritrack.app.resources.devices_linked_on
import com.nutritrack.app.resources.devices_list_title
import com.nutritrack.app.resources.devices_lost_text
import com.nutritrack.app.resources.devices_lost_title
import com.nutritrack.app.resources.devices_max
import com.nutritrack.app.resources.devices_new_text
import com.nutritrack.app.resources.devices_new_title
import com.nutritrack.app.resources.devices_offline
import com.nutritrack.app.resources.devices_ok
import com.nutritrack.app.resources.devices_old_text
import com.nutritrack.app.resources.devices_old_title
import com.nutritrack.app.resources.devices_problem_elsewhere
import com.nutritrack.app.resources.devices_problem_keys
import com.nutritrack.app.resources.devices_problem_moved
import com.nutritrack.app.resources.devices_problem_restore
import com.nutritrack.app.resources.devices_problem_title
import com.nutritrack.app.resources.devices_problem_title_off
import com.nutritrack.app.resources.devices_remove
import com.nutritrack.app.resources.devices_remove_a11y
import com.nutritrack.app.resources.devices_remove_text
import com.nutritrack.app.resources.devices_remove_title
import com.nutritrack.app.resources.devices_removed_text
import com.nutritrack.app.resources.devices_removed_title
import com.nutritrack.app.resources.devices_rename
import com.nutritrack.app.resources.devices_rename_a11y
import com.nutritrack.app.resources.devices_rename_hint
import com.nutritrack.app.resources.devices_rename_label
import com.nutritrack.app.resources.devices_rename_save
import com.nutritrack.app.resources.devices_rename_title
import com.nutritrack.app.resources.devices_show_code
import com.nutritrack.app.resources.devices_stop
import com.nutritrack.app.resources.devices_stop_confirm
import com.nutritrack.app.resources.devices_stop_text
import com.nutritrack.app.resources.devices_stop_text_coach
import com.nutritrack.app.resources.devices_stop_title
import com.nutritrack.app.resources.devices_synced
import com.nutritrack.app.resources.devices_this
import com.nutritrack.app.resources.devices_this_name
import com.nutritrack.app.resources.devices_title
import com.nutritrack.app.resources.more_coach
import com.nutritrack.app.resources.sync_on_intro
import com.nutritrack.app.resources.sync_on_off_anytime
import com.nutritrack.app.resources.sync_on_title
import com.nutritrack.app.resources.sync_server_cannot
import com.nutritrack.app.resources.sync_server_details
import com.nutritrack.app.resources.sync_server_install
import com.nutritrack.app.resources.turn_on_confirm
import com.nutritrack.app.resources.turn_on_details
import com.nutritrack.app.resources.turn_on_not_now
import com.nutritrack.app.ui.coach.Body
import com.nutritrack.app.ui.coach.CoachHeading
import com.nutritrack.app.ui.coach.EqualButtons
import com.nutritrack.app.ui.coach.MAX_NAME
import com.nutritrack.app.ui.coach.OfflineBanner
import com.nutritrack.app.ui.coach.ServerDetailsDialog
import com.nutritrack.app.ui.coach.ServerSeesList
import com.nutritrack.app.ui.components.FoundationPreviews
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.app.ui.theme.NutriTheme

/**
 * One phone of the list, its dates formatted.
 *
 * @param lastUpdate when something last came from it; null: nothing yet
 * @param reachable  false: its ID is gone from our server, nothing reaches it any more
 */
data class DeviceRow(val id: String, val name: String, val linkedOn: String, val lastUpdate: String?, val reachable: Boolean = true)

/**
 * What "Devices and sync" shows.
 *
 * @param devices    the other phones; empty: sync is off
 * @param removedOn  the day another phone removed this one, until the note is closed
 * @param linkLost   restored from a backup of a linked phone
 * @param coaching   coach features or a coach use this phone's ID too, so it stays when the sync stops
 */
data class DevicesState(
    val devices: List<DeviceRow> = emptyList(),
    val ownName: String? = null,
    val removedOn: String? = null,
    val linkLost: Boolean = false,
    val problem: DeviceSync.Problem? = null,
    val offlineOnly: Boolean = false,
    val coaching: Boolean = false,
    val canAdd: Boolean = true,
    val busy: Boolean = false,
)

/**
 * More → Devices and sync (UX 6.5, P2-DESIGN.md §7). Off: the two ways to start, one for each phone. On: the linked
 * phones, each with its dates, Rename and Remove, and "Stop syncing this phone".
 */
@Composable
fun DevicesScreen(
    state: DevicesState,
    onBack: () -> Unit,
    onShowCode: () -> Unit,
    onLink: () -> Unit,
    onRename: (String, String) -> Unit,
    onRemove: (DeviceRow) -> Unit,
    onStop: () -> Unit,
    onDismissRemoved: () -> Unit,
    onDismissLost: () -> Unit,
    onFoodDatabases: () -> Unit,
    onCoach: () -> Unit,
    modifier: Modifier = Modifier,
    banner: @Composable () -> Unit = {},
) {
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    var removing by rememberSaveable { mutableStateOf<String?>(null) }
    var stopping by rememberSaveable { mutableStateOf(false) }
    val canLink = !state.offlineOnly && state.problem == null && !state.busy
    Scaffold(
        modifier = modifier,
        topBar = { NutriTopAppBar(stringResource(Res.string.devices_title), onBack = onBack) },
        snackbarHost = { NutriSnackbarHost() },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            banner()
            if (state.removedOn != null) {
                Notice(
                    stringResource(Res.string.devices_removed_title),
                    stringResource(Res.string.devices_removed_text, state.removedOn),
                    stringResource(Res.string.devices_ok), onDismissRemoved, enabled = !state.busy,
                )
            }
            if (state.linkLost) {
                Notice(
                    stringResource(Res.string.devices_lost_title), stringResource(Res.string.devices_lost_text),
                    stringResource(Res.string.devices_ok), onDismissLost,
                )
            }
            if (state.problem != null) ProblemCard(state.problem, on = state.devices.isNotEmpty(), onCoach)
            if (state.offlineOnly) {
                OfflineBanner(onFoodDatabases, Modifier.padding(top = 16.dp), stringResource(Res.string.devices_offline))
            }
            if (state.devices.isEmpty()) {
                Body(stringResource(Res.string.devices_intro), Modifier.padding(top = 8.dp))
                CoachHeading(stringResource(Res.string.devices_new_title))
                Body(stringResource(Res.string.devices_new_text))
                OutlinedButton(onClick = onShowCode, enabled = canLink, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(Res.string.devices_show_code))
                }
                CoachHeading(stringResource(Res.string.devices_old_title))
                Body(stringResource(Res.string.devices_old_text))
                OutlinedButton(onClick = onLink, enabled = canLink, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(Res.string.devices_link))
                }
                Body(stringResource(Res.string.devices_synced), Modifier.padding(top = 16.dp), muted = true)
            } else {
                CoachHeading(stringResource(Res.string.devices_this))
                state.ownName?.let { Body(stringResource(Res.string.devices_this_name, it)) }
                CoachHeading(stringResource(Res.string.devices_list_title))
                state.devices.forEach { DeviceItem(it, enabled = !state.busy, onRename = { renaming = it.id }, onRemove = { removing = it.id }) }
                if (state.canAdd) {
                    OutlinedButton(onClick = onLink, enabled = canLink, modifier = Modifier.padding(top = 8.dp).fillMaxWidth()) {
                        Text(stringResource(Res.string.devices_link_more))
                    }
                } else {
                    Body(stringResource(Res.string.devices_max), Modifier.padding(top = 8.dp), muted = true)
                }
                Body(stringResource(Res.string.devices_synced), Modifier.padding(top = 16.dp), muted = true)
                HorizontalDivider(Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                OutlinedButton(onClick = { stopping = true }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(Res.string.devices_stop))
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    state.devices.firstOrNull { it.id == renaming }?.let { device ->
        RenameDialog(device.name, onDismiss = { renaming = null }, onSave = { renaming = null; onRename(device.id, it) })
    }
    state.devices.firstOrNull { it.id == removing }?.let { device ->
        Question(
            stringResource(Res.string.devices_remove_title, device.name), stringResource(Res.string.devices_remove_text),
            stringResource(Res.string.devices_remove), onDismiss = { removing = null }, onConfirm = { removing = null; onRemove(device) },
        )
    }
    if (stopping && state.devices.isNotEmpty()) {
        Question(
            stringResource(Res.string.devices_stop_title),
            stringResource(if (state.coaching) Res.string.devices_stop_text_coach else Res.string.devices_stop_text),
            stringResource(Res.string.devices_stop_confirm), onDismiss = { stopping = false }, onConfirm = { stopping = false; onStop() },
        )
    }
}

/** Name, dates and the two actions, whose spoken labels name the phone: every row has the same two buttons. */
@Composable
private fun DeviceItem(device: DeviceRow, enabled: Boolean, onRename: () -> Unit, onRemove: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Column(Modifier.semantics(mergeDescendants = true) {}) {
            Text(device.name, style = MaterialTheme.typography.bodyLarge)
            if (!device.reachable) {
                Text(
                    stringResource(Res.string.devices_gone),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Small(stringResource(Res.string.devices_linked_on, device.linkedOn))
            Small(device.lastUpdate?.let { stringResource(Res.string.devices_last, it) } ?: stringResource(Res.string.devices_last_none))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Action(stringResource(Res.string.devices_rename), stringResource(Res.string.devices_rename_a11y, device.name), enabled, onRename)
            Action(stringResource(Res.string.devices_remove), stringResource(Res.string.devices_remove_a11y, device.name), enabled, onRemove)
        }
    }
}

@Composable
private fun Small(text: String) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Action(label: String, spoken: String, enabled: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled, modifier = Modifier.semantics { contentDescription = spoken }) { Text(label) }
}

@Composable
private fun ProblemCard(problem: DeviceSync.Problem, on: Boolean, onCoach: () -> Unit) {
    val ofCoach = problem == DeviceSync.Problem.RESTORE || problem == DeviceSync.Problem.MOVED
    Notice(
        title = stringResource(if (on) Res.string.devices_problem_title else Res.string.devices_problem_title_off),
        text = stringResource(
            when (problem) {
                DeviceSync.Problem.RESTORE -> Res.string.devices_problem_restore
                DeviceSync.Problem.MOVED -> Res.string.devices_problem_moved
                DeviceSync.Problem.KEYS -> Res.string.devices_problem_keys
                DeviceSync.Problem.ELSEWHERE -> Res.string.devices_problem_elsewhere
            },
        ),
        button = if (ofCoach) stringResource(Res.string.more_coach) else null,
        onButton = onCoach,
        color = MaterialTheme.colorScheme.errorContainer,
    )
}

@Composable
private fun Notice(
    title: String,
    text: String,
    button: String?,
    onButton: () -> Unit,
    enabled: Boolean = true,
    color: Color = MaterialTheme.colorScheme.secondaryContainer,
) {
    Card(Modifier.fillMaxWidth().padding(top = 16.dp), colors = CardDefaults.cardColors(containerColor = color)) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
            if (button != null) {
                OutlinedButton(onClick = onButton, enabled = enabled, modifier = Modifier.padding(top = 8.dp)) { Text(button) }
            }
        }
    }
}

@Composable
private fun Question(title: String, text: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.coach_cancel)) } },
    )
}

@Composable
private fun RenameDialog(name: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var typed by rememberSaveable { mutableStateOf(name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.devices_rename_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it.take(MAX_NAME) },
                    singleLine = true,
                    label = { Text(stringResource(Res.string.devices_rename_label)) },
                    supportingText = { Text(stringResource(Res.string.devices_rename_hint)) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(typed.trim()) }, enabled = typed.isNotBlank()) { Text(stringResource(Res.string.devices_rename_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.coach_cancel)) } },
    )
}

/**
 * "Turn on sync" (UX 6.3): what the server will and will not see, before the first use on either phone. Nothing is made
 * or sent before "Turn on"; leaving the screen is not consent.
 */
@Composable
fun TurnOnSyncScreen(onTurnOn: () -> Unit, onNotNow: () -> Unit, modifier: Modifier = Modifier) {
    var details by rememberSaveable { mutableStateOf(false) }
    val install = stringResource(Res.string.sync_server_install)
    val cannot = stringResource(Res.string.sync_server_cannot)
    Scaffold(modifier = modifier, topBar = { NutriTopAppBar(stringResource(Res.string.sync_on_title), onBack = onNotNow) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Body(stringResource(Res.string.sync_on_intro), Modifier.padding(top = 8.dp))
            ServerSeesList(install = install, cannot = cannot)
            Body(stringResource(Res.string.sync_on_off_anytime), Modifier.padding(top = 12.dp))
            TextButton(onClick = { details = true }) { Text(stringResource(Res.string.turn_on_details)) }
            Spacer(Modifier.height(16.dp))
            EqualButtons(stringResource(Res.string.turn_on_not_now), onNotNow, stringResource(Res.string.turn_on_confirm), onTurnOn)
            Spacer(Modifier.height(24.dp))
        }
    }
    if (details) {
        ServerDetailsDialog(onDismiss = { details = false }, text = stringResource(Res.string.sync_server_details)) {
            ServerSeesList(install = install, cannot = cannot)
        }
    }
}

internal val SAMPLE_DEVICES = listOf(
    DeviceRow("1", "Tablet", "Dec 5", "Dec 22, 2:05 PM"),
    DeviceRow("2", "Old phone", "Dec 1", null, reachable = false),
)

@FoundationPreviews
@Composable
private fun DevicesScreenPreview() = NutriTheme {
    DevicesScreen(DevicesState(SAMPLE_DEVICES, ownName = "Phone"), {}, {}, {}, { _, _ -> }, {}, {}, {}, {}, {}, {})
}

@FoundationPreviews
@Composable
private fun DevicesScreenOffPreview() = NutriTheme {
    DevicesScreen(DevicesState(removedOn = "Dec 22"), {}, {}, {}, { _, _ -> }, {}, {}, {}, {}, {}, {})
}

@FoundationPreviews
@Composable
private fun TurnOnSyncScreenPreview() = NutriTheme { TurnOnSyncScreen({}, {}) }
