package com.nutritrack.app.ui.privacy

import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.privacy_now_relay
import com.nutritrack.app.resources.privacy_now_relay_sync
import com.nutritrack.app.resources.privacy_now_sync
import com.nutritrack.app.resources.privacy_sync
import com.nutritrack.app.resources.privacy_coach
import com.nutritrack.app.resources.more_privacy_coach
import com.nutritrack.app.resources.more_privacy_relay_sync
import com.nutritrack.app.resources.more_privacy_sync
import com.nutritrack.app.resources.about_policy
import com.nutritrack.app.resources.about_policy_state
import com.nutritrack.app.resources.about_source
import com.nutritrack.app.resources.more_privacy_offline
import com.nutritrack.app.resources.more_privacy_online
import com.nutritrack.app.resources.privacy_backup
import com.nutritrack.app.resources.privacy_diary
import com.nutritrack.app.resources.privacy_diary_sync
import com.nutritrack.app.resources.privacy_kind_barcode
import com.nutritrack.app.resources.privacy_kind_food
import com.nutritrack.app.resources.privacy_kind_mirror_pack_file
import com.nutritrack.app.resources.privacy_kind_mirror_pack_list
import com.nutritrack.app.resources.privacy_kind_pack_file
import com.nutritrack.app.resources.privacy_kind_pack_list
import com.nutritrack.app.resources.privacy_kind_search
import com.nutritrack.app.resources.privacy_kind_status
import com.nutritrack.app.resources.privacy_log_clear
import com.nutritrack.app.resources.privacy_log_empty
import com.nutritrack.app.resources.privacy_log_hint
import com.nutritrack.app.resources.privacy_log_title
import com.nutritrack.app.resources.privacy_now_offline
import com.nutritrack.app.resources.privacy_now_online
import com.nutritrack.app.resources.privacy_outcome_answered
import com.nutritrack.app.resources.privacy_outcome_failed
import com.nutritrack.app.resources.privacy_outcome_not_found
import com.nutritrack.app.resources.privacy_pack_mirror
import com.nutritrack.app.resources.more_privacy_direct
import com.nutritrack.app.resources.privacy_direct_hint
import com.nutritrack.app.resources.privacy_direct_now
import com.nutritrack.app.resources.privacy_direct_offline
import com.nutritrack.app.resources.privacy_direct_title
import com.nutritrack.app.resources.privacy_kind_direct_barcode
import com.nutritrack.app.resources.privacy_kind_direct_search
import com.nutritrack.app.resources.privacy_promises
import com.nutritrack.app.resources.privacy_request_line
import com.nutritrack.app.resources.privacy_search_online
import com.nutritrack.app.resources.privacy_search_online_hint
import com.nutritrack.app.resources.privacy_search_online_off
import com.nutritrack.app.resources.privacy_search_online_on
import com.nutritrack.app.resources.privacy_title
import com.nutritrack.app.resources.privacy_what_leaves
import com.nutritrack.app.ui.components.FoundationPreviews
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.more.SOURCE_CODE_URL
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.app.ui.theme.NutriTheme
import com.nutritrack.shared.app.FoodMode
import com.nutritrack.shared.net.RequestLog
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * What Privacy shows.
 *
 * @param sendsToServer the app may send search text and barcodes to our server now: online mode with a server
 *                      configured. False in offline-only mode (nothing leaves the phone) and in a build with no server.
 * @param hasServer     the build has a server; without one the online search row is not shown
 * @param backupState   `backupRowState(...)`, e.g. "Automatic · this phone only"
 * @param requests      [RequestLog.requests], newest first
 * @param policyUrl     our server's page with the privacy policy; null in a build with no server
 * @param coach         coach features' line (`privacyCoachState`); null hides the row (a build with no server)
 * @param relay         encrypted messages to a coach or students go through our server
 * @param sync          the line of the sync between the user's phones (`privacySyncState`); null hides the row
 * @param phonesLinked  encrypted messages to the user's other phones go through our server
 * @param packMirror    the build downloads food databases from GitHub when our server cannot be reached
 * @param directLookup  the switch "Look up Open Food Facts directly when our server is down"; null hides it (a build
 *                      that never asks Open Food Facts)
 */
data class PrivacyState(
    val sendsToServer: Boolean,
    val hasServer: Boolean,
    val backupState: String,
    val requests: List<RequestLog.Request>,
    val coach: String? = null,
    val relay: Boolean = false,
    val sync: String? = null,
    val phonesLinked: Boolean = false,
    val policyUrl: String? = null,
    val packMirror: Boolean = false,
    val directLookup: Boolean? = null,
) {
    /** A lookup may go to Open Food Facts now: the switch is on and the app is not offline-only. */
    val directNow: Boolean get() = sendsToServer && directLookup == true

    companion object {
        fun sendsToServer(mode: FoodMode, hasServer: Boolean): Boolean = hasServer && mode == FoodMode.ONLINE
    }
}

/**
 * The More row's state line: what leaves the phone right now.
 *
 * @param direct a lookup goes to Open Food Facts while our server is down (`PrivacyState.directNow`)
 */
@Composable
fun privacyRowState(sendsToServer: Boolean, relay: Boolean = false, sync: Boolean = false, direct: Boolean = false): String {
    val now = stringResource(
        when {
            sendsToServer && relay && sync -> Res.string.more_privacy_relay_sync
            sendsToServer && sync -> Res.string.more_privacy_sync
            sendsToServer && relay -> Res.string.more_privacy_coach
            sendsToServer -> Res.string.more_privacy_online
            else -> Res.string.more_privacy_offline
        },
    )
    // "… the NutriTrack server only" has one exception, said right under it.
    return if (sendsToServer && direct) now + "\n" + stringResource(Res.string.more_privacy_direct) else now
}

/**
 * Privacy (UX foundation 3.12, 6.2): what really leaves the phone right now, in plain sentences; the one switch that
 * changes it (in Food databases, one tap away); and the requests the app has sent to our server since it started,
 * with what each carried. The log is kept in memory only ([RequestLog]), so no search text outlives it.
 */
@Composable
fun PrivacyScreen(
    state: PrivacyState,
    onBack: () -> Unit,
    onFoodDatabases: () -> Unit,
    onBackup: () -> Unit,
    onClearLog: () -> Unit,
    modifier: Modifier = Modifier,
    onCoach: () -> Unit = {},
    onDevices: () -> Unit = {},
    onDirectLookup: (Boolean) -> Unit = {},
) {
    Scaffold(
        modifier = modifier,
        topBar = { NutriTopAppBar(title = stringResource(Res.string.privacy_title), onBack = onBack) },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            item { Heading(stringResource(Res.string.privacy_what_leaves)) }
            item {
                Paragraph(
                    stringResource(
                        when {
                            // Offline-only blocks the relay too, so "nothing leaves" stays true with coach features or sync on.
                            state.sendsToServer && state.relay && state.phonesLinked -> Res.string.privacy_now_relay_sync
                            state.sendsToServer && state.phonesLinked -> Res.string.privacy_now_sync
                            state.sendsToServer && state.relay -> Res.string.privacy_now_relay
                            state.sendsToServer -> Res.string.privacy_now_online
                            else -> Res.string.privacy_now_offline
                        },
                    ),
                )
            }
            // The one other host, said where "what leaves this phone" is said; nothing goes there in offline-only mode.
            if (state.sendsToServer && state.packMirror) item { Paragraph(stringResource(Res.string.privacy_pack_mirror)) }
            if (state.directNow) item { Paragraph(stringResource(Res.string.privacy_direct_now)) }
            item { Paragraph(stringResource(if (state.phonesLinked) Res.string.privacy_diary_sync else Res.string.privacy_diary)) }
            item { Paragraph(stringResource(Res.string.privacy_promises)) }
            if (state.hasServer) {
                item {
                    LinkRow(
                        title = stringResource(Res.string.privacy_search_online),
                        state = stringResource(
                            if (state.sendsToServer) Res.string.privacy_search_online_on else Res.string.privacy_search_online_off,
                        ),
                        hint = stringResource(Res.string.privacy_search_online_hint),
                        onClick = onFoodDatabases,
                    )
                }
            }
            if (state.hasServer && state.directLookup != null) {
                item {
                    // Offline-only mode sends nothing anywhere: the switch shows off and waits for the online mode.
                    SwitchRow(
                        title = stringResource(Res.string.privacy_direct_title),
                        hint = stringResource(if (state.sendsToServer) Res.string.privacy_direct_hint else Res.string.privacy_direct_offline),
                        checked = state.directNow,
                        enabled = state.sendsToServer,
                        onChange = onDirectLookup,
                    )
                }
            }
            if (state.coach != null) {
                item { LinkRow(title = stringResource(Res.string.privacy_coach), state = state.coach, onClick = onCoach) }
            }
            if (state.sync != null) {
                item { LinkRow(title = stringResource(Res.string.privacy_sync), state = state.sync, onClick = onDevices) }
            }
            item {
                LinkRow(title = stringResource(Res.string.privacy_backup), state = state.backupState, onClick = onBackup)
            }
            if (state.policyUrl != null) {
                item {
                    val uriHandler = LocalUriHandler.current
                    LinkRow(
                        title = stringResource(Res.string.about_policy),
                        state = stringResource(Res.string.about_policy_state),
                        onClick = { uriHandler.openUri(state.policyUrl) },
                    )
                }
            }
            item {
                val uriHandler = LocalUriHandler.current
                // The proof one tap away (UX 6.2, 4): anyone can check what the app sends.
                LinkRow(title = stringResource(Res.string.about_source), state = SOURCE_CODE_URL, onClick = { uriHandler.openUri(SOURCE_CODE_URL) })
            }
            item { HorizontalDivider(Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.outlineVariant) }
            item {
                Row(
                    Modifier.fillMaxWidth().padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Heading(stringResource(Res.string.privacy_log_title), Modifier.weight(1f))
                    if (state.requests.isNotEmpty()) {
                        TextButton(onClick = onClearLog) { Text(stringResource(Res.string.privacy_log_clear)) }
                    }
                }
            }
            item { Paragraph(stringResource(Res.string.privacy_log_hint), muted = true) }
            if (state.requests.isEmpty()) {
                item { Paragraph(stringResource(Res.string.privacy_log_empty)) }
            }
            items(state.requests) { RequestRow(it) }
        }
    }
}

@Composable
private fun Heading(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp).semantics { heading() },
    )
}

@Composable
private fun Paragraph(text: String, muted: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
    )
}

@Composable
private fun LinkRow(title: String, state: String, onClick: () -> Unit, hint: String? = null) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = {
            Text(
                if (hint == null) state else "$state\n$hint",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

/** A setting that is changed here: the whole row is the switch, for a finger and for a screen reader. */
@Composable
private fun SwitchRow(title: String, hint: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
        modifier = Modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
    )
}

/** "Search: oatmeal" over "14:05 · answered", read as one item. */
@Composable
private fun RequestRow(request: RequestLog.Request) {
    val format = LocalFormatters.current
    val what = when (request.kind) {
        RequestLog.Kind.SEARCH -> stringResource(Res.string.privacy_kind_search, request.detail)
        RequestLog.Kind.FOOD -> stringResource(Res.string.privacy_kind_food, request.detail)
        RequestLog.Kind.BARCODE -> stringResource(Res.string.privacy_kind_barcode, request.detail)
        RequestLog.Kind.PACK_LIST -> stringResource(Res.string.privacy_kind_pack_list)
        RequestLog.Kind.STATUS -> stringResource(Res.string.privacy_kind_status)
        RequestLog.Kind.PACK_FILE -> stringResource(Res.string.privacy_kind_pack_file, request.detail.substringAfterLast('/'))
        RequestLog.Kind.MIRROR_PACK_LIST -> stringResource(Res.string.privacy_kind_mirror_pack_list)
        RequestLog.Kind.MIRROR_PACK_FILE -> stringResource(Res.string.privacy_kind_mirror_pack_file, request.detail)
        RequestLog.Kind.DIRECT_BARCODE -> stringResource(Res.string.privacy_kind_direct_barcode, request.detail)
        RequestLog.Kind.DIRECT_SEARCH -> stringResource(Res.string.privacy_kind_direct_search, request.detail)
    }
    val outcome = stringResource(
        when (request.outcome) {
            RequestLog.Outcome.ANSWERED -> Res.string.privacy_outcome_answered
            RequestLog.Outcome.NOT_FOUND -> Res.string.privacy_outcome_not_found
            RequestLog.Outcome.FAILED -> Res.string.privacy_outcome_failed
        },
    )
    val time = format.dates.time(request.at.toLocalDateTime(TimeZone.currentSystemDefault()).time)
    ListItem(
        headlineContent = { Text(what) },
        supportingContent = {
            Text(stringResource(Res.string.privacy_request_line, time, outcome), color = MaterialTheme.colorScheme.onSurfaceVariant)
        },
    )
}

@FoundationPreviews
@Composable
private fun PrivacyScreenPreview() = NutriTheme {
    val at = Instant.fromEpochMilliseconds(1_797_000_000_000)
    PrivacyScreen(
        state = PrivacyState(
            sendsToServer = true,
            hasServer = true,
            backupState = "Automatic · this phone only",
            requests = listOf(
                RequestLog.Request(at, RequestLog.Kind.BARCODE, "4600682000143", RequestLog.Outcome.NOT_FOUND),
                RequestLog.Request(at, RequestLog.Kind.SEARCH, "oatmeal", RequestLog.Outcome.ANSWERED),
            ),
        ),
        onBack = {},
        onFoodDatabases = {},
        onBackup = {},
        onClearLog = {},
    )
}
