package com.nutritrack.app.ui.devices

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nutritrack.app.core.LinkCodeUi
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.devices_offline
import com.nutritrack.app.resources.invite_failed
import com.nutritrack.app.resources.invite_retry
import com.nutritrack.app.resources.linkcode_done
import com.nutritrack.app.resources.linkcode_done_text
import com.nutritrack.app.resources.linkcode_done_title
import com.nutritrack.app.resources.linkcode_expired
import com.nutritrack.app.resources.linkcode_failed
import com.nutritrack.app.resources.linkcode_how
import com.nutritrack.app.resources.linkcode_making
import com.nutritrack.app.resources.linkcode_new
import com.nutritrack.app.resources.linkcode_no_connection
import com.nutritrack.app.resources.linkcode_private
import com.nutritrack.app.resources.linkcode_qr
import com.nutritrack.app.resources.linkcode_title
import com.nutritrack.app.resources.linkcode_valid
import com.nutritrack.app.resources.linkcode_waiting
import com.nutritrack.app.ui.coach.Body
import com.nutritrack.app.ui.coach.OfflineBanner
import com.nutritrack.app.ui.coach.QrImage
import com.nutritrack.app.ui.coach.SecureWindow
import com.nutritrack.app.ui.components.FoundationPreviews
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.more.UpdateRequiredCard
import com.nutritrack.app.ui.more.rememberOpenStore
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.app.ui.theme.NutriTheme
import com.nutritrack.shared.p2.RelayProblem
import com.nutritrack.shared.util.QrCode
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

/**
 * The new phone's code (P2-DESIGN.md §7.2): a QR code for the other phone's scanner, good for 5 minutes and for one phone.
 * Screenshots and the recent-apps picture are blocked, as for the recovery phrase: who has the code can link a phone.
 */
@Composable
fun LinkCodeScreen(
    state: LinkCodeUi,
    onBack: () -> Unit,
    onNewCode: () -> Unit,
    onFoodDatabases: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    SecureWindow()
    Scaffold(modifier = modifier, topBar = { NutriTopAppBar(stringResource(Res.string.linkcode_title), onBack = onBack) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (state) {
                LinkCodeUi.Making -> {
                    CircularProgressIndicator(Modifier.padding(24.dp))
                    Body(stringResource(Res.string.linkcode_making))
                }
                is LinkCodeUi.Ready -> ReadyCode(state, now)
                LinkCodeUi.Expired -> {
                    Body(stringResource(Res.string.linkcode_expired), Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite })
                    Button(onClick = onNewCode, modifier = Modifier.padding(top = 16.dp)) { Text(stringResource(Res.string.linkcode_new)) }
                }
                is LinkCodeUi.Failed -> when (state.problem) {
                    RelayProblem.OFFLINE_ONLY -> OfflineBanner(onFoodDatabases, text = stringResource(Res.string.devices_offline))
                    RelayProblem.UPDATE_REQUIRED -> UpdateRequiredCard(rememberOpenStore())
                    RelayProblem.UNREACHABLE, RelayProblem.REFUSED -> {
                        val text = if (state.problem == RelayProblem.REFUSED) Res.string.linkcode_failed else Res.string.invite_failed
                        Body(stringResource(text), Modifier.fillMaxWidth())
                        Button(onClick = onNewCode, modifier = Modifier.padding(top = 16.dp)) { Text(stringResource(Res.string.invite_retry)) }
                    }
                }
                is LinkCodeUi.Linked -> Result(
                    stringResource(Res.string.linkcode_done_title, state.name), stringResource(Res.string.linkcode_done_text), onDone,
                )
            }
        }
    }
}

@Composable
private fun ReadyCode(state: LinkCodeUi.Ready, now: () -> Long) {
    var left by remember(state.expiresAt) { mutableLongStateOf(state.expiresAt - now()) }
    LaunchedEffect(state.expiresAt) {
        while (left > 0) {
            delay(1000)
            left = state.expiresAt - now()
        }
    }
    Body(stringResource(Res.string.linkcode_how), Modifier.fillMaxWidth())
    Spacer(Modifier.height(16.dp))
    val description = stringResource(Res.string.linkcode_qr)
    QrImage(
        remember(state.text) { QrCode.encode(state.text) },
        Modifier.widthIn(max = 320.dp).fillMaxWidth().keepScreenOn().semantics { contentDescription = description },
    )
    Spacer(Modifier.height(16.dp))
    Body(stringResource(Res.string.linkcode_valid, minutesAndSeconds(left)), Modifier.fillMaxWidth())
    Body(stringResource(Res.string.linkcode_private), Modifier.fillMaxWidth())
    Body(
        stringResource(if (state.connected) Res.string.linkcode_waiting else Res.string.linkcode_no_connection),
        Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        muted = true,
    )
}

/** "4:05". */
internal fun minutesAndSeconds(ms: Long): String {
    val seconds = ms.coerceAtLeast(0).milliseconds.inWholeSeconds
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

/** The end of linking, on either phone. */
@Composable
internal fun Result(title: String, text: String, onDone: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics {
                heading()
                liveRegion = LiveRegionMode.Polite
            },
        )
        Body(text, Modifier.padding(top = 8.dp))
        Button(onClick = onDone, modifier = Modifier.padding(top = 16.dp)) { Text(stringResource(Res.string.linkcode_done)) }
    }
}

@FoundationPreviews
@Composable
private fun LinkCodeScreenPreview() = NutriTheme {
    LinkCodeScreen(LinkCodeUi.Ready("nutritrack://link/" + "A".repeat(128), 299_000), {}, {}, {}, {}, now = { 0 })
}

@FoundationPreviews
@Composable
private fun LinkCodeExpiredPreview() = NutriTheme { LinkCodeScreen(LinkCodeUi.Expired, {}, {}, {}, {}) }

@FoundationPreviews
@Composable
private fun LinkCodeLinkedPreview() = NutriTheme { LinkCodeScreen(LinkCodeUi.Linked("Phone"), {}, {}, {}, {}) }
