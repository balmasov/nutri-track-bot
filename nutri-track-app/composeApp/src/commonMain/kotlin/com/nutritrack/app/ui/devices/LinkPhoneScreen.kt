package com.nutritrack.app.ui.devices

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.devices_offline
import com.nutritrack.app.resources.linkphone_already
import com.nutritrack.app.resources.linkphone_confirm
import com.nutritrack.app.resources.linkphone_contact
import com.nutritrack.app.resources.linkphone_done_text
import com.nutritrack.app.resources.linkphone_done_title
import com.nutritrack.app.resources.linkphone_gone
import com.nutritrack.app.resources.linkphone_history
import com.nutritrack.app.resources.linkphone_history_all
import com.nutritrack.app.resources.linkphone_history_all_text
import com.nutritrack.app.resources.linkphone_history_today
import com.nutritrack.app.resources.linkphone_history_today_text
import com.nutritrack.app.resources.linkphone_linking
import com.nutritrack.app.resources.linkphone_lock_button
import com.nutritrack.app.resources.linkphone_lock_text
import com.nutritrack.app.resources.linkphone_names_title
import com.nutritrack.app.resources.linkphone_new_name
import com.nutritrack.app.resources.linkphone_new_name_hint
import com.nutritrack.app.resources.linkphone_no_answer_text
import com.nutritrack.app.resources.linkphone_no_answer_title
import com.nutritrack.app.resources.linkphone_no_camera
import com.nutritrack.app.resources.linkphone_no_lock
import com.nutritrack.app.resources.linkphone_no_lock_button
import com.nutritrack.app.resources.linkphone_not_code
import com.nutritrack.app.resources.linkphone_own
import com.nutritrack.app.resources.linkphone_own_name
import com.nutritrack.app.resources.linkphone_own_name_hint
import com.nutritrack.app.resources.linkphone_refused
import com.nutritrack.app.resources.linkphone_scan_again
import com.nutritrack.app.resources.linkphone_scan_hint
import com.nutritrack.app.resources.linkphone_scan_warning
import com.nutritrack.app.resources.linkphone_title
import com.nutritrack.app.resources.linkphone_too_many
import com.nutritrack.app.resources.linkphone_unreachable
import com.nutritrack.app.resources.linkphone_waiting
import com.nutritrack.app.resources.scan_allow
import com.nutritrack.app.resources.scan_permission
import com.nutritrack.app.resources.scan_settings
import com.nutritrack.app.ui.coach.Body
import com.nutritrack.app.ui.coach.CoachHeading
import com.nutritrack.app.ui.coach.MAX_NAME
import com.nutritrack.app.ui.coach.OfflineBanner
import com.nutritrack.app.ui.components.FoundationPreviews
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.more.UpdateRequiredCard
import com.nutritrack.app.ui.more.rememberOpenStore
import com.nutritrack.app.ui.scanner.CameraAccess
import com.nutritrack.app.ui.scanner.CameraPermission
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.app.ui.theme.NutriTheme
import com.nutritrack.shared.p2.P2Devices
import com.nutritrack.shared.p2.RelayProblem

/** The steps of linking another phone from this one. The scanner is only ever drawn for [Scan]. */
sealed interface LinkPhoneUi {
    /** The system's screen lock has not been passed yet. [isSet] false: this phone has none. */
    data class Locked(val isSet: Boolean) : LinkPhoneUi

    /** [found]: why the code that was read last cannot be used. */
    data class Scan(val found: P2Devices.Scanned? = null) : LinkPhoneUi

    /** [ownName]: what linked phones already call this one; null: asked here, with [suggestion] filled in. */
    data class Names(val ownName: String?, val suggestion: String) : LinkPhoneUi

    data object Linking : LinkPhoneUi

    /** Sent; [name] has not answered yet. */
    data class Waiting(val name: String) : LinkPhoneUi

    data class Done(val name: String) : LinkPhoneUi

    /** Sent, but no answer: the code had expired, or the other phone lost its connection. */
    data class NoAnswer(val name: String) : LinkPhoneUi

    data object Gone : LinkPhoneUi

    data class Failed(val problem: RelayProblem) : LinkPhoneUi
}

/** What the user typed and chose for the new phone. */
data class NewPhone(val name: String, val ownName: String, val everything: Boolean)

/** "Link a phone" on the phone that has the diary (P2-DESIGN.md §7.2). [camera] is the scanner's picture. */
@Composable
fun LinkPhoneScreen(
    state: LinkPhoneUi,
    onBack: () -> Unit,
    onUnlock: () -> Unit,
    onSecuritySettings: () -> Unit,
    onLink: (NewPhone) -> Unit,
    onScanAgain: () -> Unit,
    onFoodDatabases: () -> Unit,
    onDone: () -> Unit,
    permission: CameraPermission,
    camera: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(modifier = modifier, topBar = { NutriTopAppBar(stringResource(Res.string.linkphone_title), onBack = onBack) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
            when (state) {
                is LinkPhoneUi.Locked -> if (state.isSet) {
                    Body(stringResource(Res.string.linkphone_lock_text))
                    Next(stringResource(Res.string.linkphone_lock_button), onUnlock)
                } else {
                    Body(stringResource(Res.string.linkphone_no_lock))
                    Next(stringResource(Res.string.linkphone_no_lock_button), onSecuritySettings)
                }
                is LinkPhoneUi.Scan -> Scanner(state.found, permission, camera)
                is LinkPhoneUi.Names -> NamesForm(state, onLink)
                LinkPhoneUi.Linking -> Busy(stringResource(Res.string.linkphone_linking))
                is LinkPhoneUi.Waiting -> Busy(stringResource(Res.string.linkphone_waiting, state.name))
                is LinkPhoneUi.Done ->
                    Result(stringResource(Res.string.linkphone_done_title, state.name), stringResource(Res.string.linkphone_done_text), onDone)
                is LinkPhoneUi.NoAnswer -> Result(
                    stringResource(Res.string.linkphone_no_answer_title, state.name), stringResource(Res.string.linkphone_no_answer_text), onDone,
                )
                LinkPhoneUi.Gone -> {
                    Problem(stringResource(Res.string.linkphone_gone))
                    Next(stringResource(Res.string.linkphone_scan_again), onScanAgain)
                }
                is LinkPhoneUi.Failed -> when (state.problem) {
                    RelayProblem.OFFLINE_ONLY -> OfflineBanner(onFoodDatabases, text = stringResource(Res.string.devices_offline))
                    RelayProblem.UPDATE_REQUIRED -> UpdateRequiredCard(rememberOpenStore())
                    RelayProblem.UNREACHABLE, RelayProblem.REFUSED -> {
                        val refused = state.problem == RelayProblem.REFUSED
                        Problem(stringResource(if (refused) Res.string.linkphone_refused else Res.string.linkphone_unreachable))
                        Next(stringResource(Res.string.linkphone_scan_again), onScanAgain)
                    }
                }
            }
        }
    }
}

@Composable
private fun Next(label: String, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.padding(top = 16.dp)) { Text(label) }
}

@Composable
private fun Problem(text: String) = Body(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite })

@Composable
private fun Busy(text: String) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(Modifier.padding(24.dp))
        Body(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
}

@Composable
private fun Scanner(found: P2Devices.Scanned?, permission: CameraPermission, camera: @Composable (Modifier) -> Unit) {
    LaunchedEffect(permission.access) {
        if (permission.access == CameraAccess.ASK) permission.request()
    }
    when (permission.access) {
        CameraAccess.GRANTED -> {
            Text(
                stringResource(Res.string.linkphone_scan_warning),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Body(stringResource(Res.string.linkphone_scan_hint))
            // Above the picture: under it the text would be off the screen at large font sizes.
            scannedText(found)?.let { Problem(it) }
            Box(Modifier.fillMaxWidth().aspectRatio(1f).padding(vertical = 16.dp)) { camera(Modifier.fillMaxSize()) }
        }
        CameraAccess.UNAVAILABLE -> Body(stringResource(Res.string.linkphone_no_camera))
        CameraAccess.ASK -> {
            Body(stringResource(Res.string.scan_permission))
            Next(stringResource(Res.string.scan_allow), permission::request)
        }
        CameraAccess.DENIED -> {
            Body(stringResource(Res.string.scan_permission))
            Next(stringResource(Res.string.scan_settings), permission::openSettings)
        }
    }
}

/** Why a code cannot be used; null for one that can, and before the first. */
@Composable
private fun scannedText(found: P2Devices.Scanned?): String? = when (found) {
    null, is P2Devices.Scanned.Ok -> null
    P2Devices.Scanned.NotACode -> stringResource(Res.string.linkphone_not_code)
    P2Devices.Scanned.Own -> stringResource(Res.string.linkphone_own)
    is P2Devices.Scanned.Contact -> stringResource(Res.string.linkphone_contact, found.name)
    P2Devices.Scanned.AlreadyLinked -> stringResource(Res.string.linkphone_already)
    P2Devices.Scanned.TooMany -> stringResource(Res.string.linkphone_too_many)
}

@Composable
private fun NamesForm(state: LinkPhoneUi.Names, onLink: (NewPhone) -> Unit) {
    var name by remember { mutableStateOf("") }
    var ownName by remember { mutableStateOf(state.ownName ?: state.suggestion.take(MAX_NAME)) }
    var everything by remember { mutableStateOf(true) }
    CoachHeading(stringResource(Res.string.linkphone_names_title), Modifier.padding(top = 0.dp))
    Name(name, { name = it }, stringResource(Res.string.linkphone_new_name), stringResource(Res.string.linkphone_new_name_hint), last = state.ownName != null)
    if (state.ownName == null) {
        Name(ownName, { ownName = it }, stringResource(Res.string.linkphone_own_name), stringResource(Res.string.linkphone_own_name_hint), last = true)
    }
    CoachHeading(stringResource(Res.string.linkphone_history))
    Column(Modifier.selectableGroup()) {
        Choice(stringResource(Res.string.linkphone_history_all), stringResource(Res.string.linkphone_history_all_text), everything) { everything = true }
        Choice(stringResource(Res.string.linkphone_history_today), stringResource(Res.string.linkphone_history_today_text), !everything) { everything = false }
    }
    Button(
        onClick = { onLink(NewPhone(name.trim(), ownName.trim(), everything)) },
        enabled = name.isNotBlank() && ownName.isNotBlank(),
        modifier = Modifier.padding(top = 16.dp),
    ) { Text(stringResource(Res.string.linkphone_confirm)) }
    Spacer(Modifier.height(24.dp))
}

@Composable
private fun Name(value: String, onChange: (String) -> Unit, label: String, hint: String, last: Boolean) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.take(MAX_NAME)) },
        singleLine = true,
        label = { Text(label) },
        supportingText = { Text(hint) },
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            imeAction = if (last) ImeAction.Done else ImeAction.Next,
        ),
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
    )
}

@Composable
private fun Choice(title: String, text: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected, role = Role.RadioButton, onClick = onSelect).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(Modifier.padding(start = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A camera permission that is always [access]: previews and tests. */
internal class FixedCamera(override val access: CameraAccess) : CameraPermission {
    override fun request() = Unit
    override fun openSettings() = Unit
}

@Composable
internal fun SampleLinkPhone(state: LinkPhoneUi) = NutriTheme {
    LinkPhoneScreen(state, {}, {}, {}, {}, {}, {}, {}, FixedCamera(CameraAccess.GRANTED), camera = { Box(it) })
}

@FoundationPreviews
@Composable
private fun LinkPhoneLockedPreview() = SampleLinkPhone(LinkPhoneUi.Locked(isSet = false))

@FoundationPreviews
@Composable
private fun LinkPhoneScanPreview() = SampleLinkPhone(LinkPhoneUi.Scan(P2Devices.Scanned.Contact("Maria")))

@FoundationPreviews
@Composable
private fun LinkPhoneNamesPreview() = SampleLinkPhone(LinkPhoneUi.Names(null, "Pixel 8"))

@FoundationPreviews
@Composable
private fun LinkPhoneNoAnswerPreview() = SampleLinkPhone(LinkPhoneUi.NoAnswer("Tablet"))
