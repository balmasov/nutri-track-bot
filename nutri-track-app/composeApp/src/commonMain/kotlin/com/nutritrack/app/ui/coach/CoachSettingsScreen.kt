package com.nutritrack.app.ui.coach

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.coach_cancel
import com.nutritrack.app.resources.coach_continue_setup
import com.nutritrack.app.resources.coach_features
import com.nutritrack.app.resources.coach_features_off_hint
import com.nutritrack.app.resources.coach_features_on
import com.nutritrack.app.resources.coach_name
import com.nutritrack.app.resources.coach_phrase
import com.nutritrack.app.resources.coach_phrase_confirmed
import com.nutritrack.app.resources.coach_phrase_recheck
import com.nutritrack.app.resources.coach_phrase_see
import com.nutritrack.app.resources.coach_title
import com.nutritrack.app.resources.coach_turn_off
import com.nutritrack.app.resources.coach_turn_off_confirm
import com.nutritrack.app.resources.coach_turn_off_text
import com.nutritrack.app.resources.coach_turn_off_text_sync
import com.nutritrack.app.resources.coach_turn_off_title
import com.nutritrack.app.resources.coach_turn_on
import com.nutritrack.app.resources.restore_keys_enter
import com.nutritrack.app.resources.restore_keys_none
import com.nutritrack.app.resources.restore_keys_text
import com.nutritrack.app.resources.restore_keys_title
import com.nutritrack.app.resources.restore_none_confirm
import com.nutritrack.app.resources.restore_none_text
import com.nutritrack.app.resources.restore_none_title
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.text.stringResource

/**
 * What Coach and sharing shows of the coach side.
 *
 * @param since       when coach mode was turned on (formatted), null when off
 * @param confirmedOn when the phrase was last confirmed (formatted)
 */
data class CoachSettingsState(
    val coachActive: Boolean,
    val setupPending: Boolean,
    val name: String,
    val since: String?,
    val confirmedOn: String?,
    val recheckOn: Boolean,
    val offlineOnly: Boolean,
    val busy: Boolean = false,
    /** Restored from a backup without the keys: enter the phrase or go on without it (UX 6.5). */
    val keysMissing: Boolean = false,
    /** Phones are linked too: turning coach features off leaves them, and with them this phone's ID (P2-DESIGN.md §7.5). */
    val phonesLinked: Boolean = false,
)

/**
 * More → Coach and sharing, the coach part (UX 3.12, 6.3–6.5): turn coach features on, or with them on, the name
 * students see, the recovery phrase (see again, occasional re-check) and "Turn off". [studentPart] is the student's
 * side (the coach they share with), shown above.
 */
@Composable
fun CoachSettingsScreen(
    state: CoachSettingsState,
    onBack: () -> Unit,
    onTurnOn: () -> Unit,
    onContinueSetup: () -> Unit,
    onName: () -> Unit,
    onSeePhrase: () -> Unit,
    onRecheck: (Boolean) -> Unit,
    onTurnOff: () -> Unit,
    onFoodDatabases: () -> Unit,
    modifier: Modifier = Modifier,
    studentPart: @Composable () -> Unit = {},
    onEnterPhrase: () -> Unit = {},
    onWithoutPhrase: () -> Unit = {},
    banner: @Composable () -> Unit = {},
) {
    var confirmOff by rememberSaveable { mutableStateOf(false) }
    var confirmWithout by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        modifier = modifier,
        topBar = { NutriTopAppBar(stringResource(Res.string.coach_title), onBack = onBack) },
        snackbarHost = { NutriSnackbarHost() },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            if (state.offlineOnly && (state.coachActive || state.setupPending)) {
                OfflineBanner(onFoodDatabases, Modifier.padding(16.dp))
            }
            banner()
            if (state.keysMissing) {
                CoachHeading(stringResource(Res.string.restore_keys_title), Modifier.padding(horizontal = 16.dp))
                Body(stringResource(Res.string.restore_keys_text), Modifier.padding(horizontal = 16.dp))
                Button(onClick = onEnterPhrase, enabled = !state.busy, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(stringResource(Res.string.restore_keys_enter))
                }
                OutlinedButton(onClick = { confirmWithout = true }, enabled = !state.busy, modifier = Modifier.padding(horizontal = 16.dp)) {
                    Text(stringResource(Res.string.restore_keys_none))
                }
                Spacer(Modifier.height(24.dp))
                return@Column
            }
            studentPart()
            CoachHeading(stringResource(Res.string.coach_features), Modifier.padding(horizontal = 16.dp))
            when {
                state.coachActive -> {
                    ListItem(headlineContent = { Text(stringResource(Res.string.coach_features_on, state.since.orEmpty())) })
                    ListItem(
                        headlineContent = { Text(stringResource(Res.string.coach_name)) },
                        supportingContent = { Text(state.name) },
                        modifier = Modifier.clickable(onClick = onName),
                    )
                    ListItem(
                        headlineContent = { Text(stringResource(Res.string.coach_phrase)) },
                        supportingContent = { Text(stringResource(Res.string.coach_phrase_confirmed, state.confirmedOn.orEmpty())) },
                    )
                    TextButton(onClick = onSeePhrase, modifier = Modifier.padding(horizontal = 8.dp)) {
                        Text(stringResource(Res.string.coach_phrase_see))
                    }
                    ListItem(
                        headlineContent = { Text(stringResource(Res.string.coach_phrase_recheck)) },
                        trailingContent = { Switch(checked = state.recheckOn, onCheckedChange = null) },
                        modifier = Modifier.clickable(role = Role.Switch) { onRecheck(!state.recheckOn) },
                    )
                    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    OutlinedButton(
                        onClick = { confirmOff = true },
                        enabled = !state.busy,
                        modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
                    ) { Text(stringResource(Res.string.coach_turn_off)) }
                }
                state.setupPending -> {
                    Body(stringResource(Res.string.coach_features_off_hint), Modifier.padding(horizontal = 16.dp))
                    Button(onClick = onContinueSetup, modifier = Modifier.padding(16.dp)) {
                        Text(stringResource(Res.string.coach_continue_setup))
                    }
                    OutlinedButton(
                        onClick = { confirmOff = true },
                        enabled = !state.busy,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    ) { Text(stringResource(Res.string.coach_turn_off)) }
                }
                else -> {
                    Body(stringResource(Res.string.coach_features_off_hint), Modifier.padding(horizontal = 16.dp))
                    Button(onClick = onTurnOn, modifier = Modifier.padding(16.dp)) { Text(stringResource(Res.string.coach_turn_on)) }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (confirmWithout) {
        AlertDialog(
            onDismissRequest = { confirmWithout = false },
            title = { Text(stringResource(Res.string.restore_none_title)) },
            text = { Text(stringResource(Res.string.restore_none_text), Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(onClick = {
                    confirmWithout = false
                    onWithoutPhrase()
                }) { Text(stringResource(Res.string.restore_none_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmWithout = false }) { Text(stringResource(Res.string.coach_cancel)) } },
        )
    }
    if (confirmOff) {
        AlertDialog(
            onDismissRequest = { confirmOff = false },
            title = { Text(stringResource(Res.string.coach_turn_off_title)) },
            text = {
                Text(
                    stringResource(if (state.phonesLinked) Res.string.coach_turn_off_text_sync else Res.string.coach_turn_off_text),
                    Modifier.verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmOff = false
                    onTurnOff()
                }) { Text(stringResource(Res.string.coach_turn_off_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmOff = false }) { Text(stringResource(Res.string.coach_cancel)) } },
        )
    }
}
