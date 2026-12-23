package com.nutritrack.app.ui.fooddb

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.fooddb_action_download
import com.nutritrack.app.resources.fooddb_packs
import com.nutritrack.app.resources.fooddb_packs_hint
import com.nutritrack.app.resources.fooddb_wifi_only
import com.nutritrack.app.resources.pack_offer_background
import com.nutritrack.app.resources.pack_offer_close
import com.nutritrack.app.resources.pack_offer_down_body
import com.nutritrack.app.resources.pack_offer_down_title
import com.nutritrack.app.resources.pack_offer_line
import com.nutritrack.app.resources.pack_offer_not_now
import com.nutritrack.app.resources.pack_offer_scan_body
import com.nutritrack.app.resources.pack_offer_scan_title
import com.nutritrack.app.resources.pack_offer_size_about
import com.nutritrack.app.ui.components.NutriSheet
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.app.ui.theme.tabular
import com.nutritrack.shared.packs.PackKind
import com.nutritrack.shared.packs.PackOfferEnd
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

/** How long a queued download may take to start before the sheet says that it waits (for Wi-Fi, for a network). */
private val START_GRACE = 6.seconds

/** From this font scale up the two buttons go under each other, each as wide as the sheet. */
private const val STACKED_BUTTONS_FONT_SCALE = 1.5f

/**
 * The sheet that offers the food databases for download (S5-02): one checkbox per database that is not on the phone,
 * with what it adds and its size, a "Wi-Fi only" switch, and "Not now" and "Download" side by side with the same
 * weight. Nothing is ticked beforehand except "Wi-Fi only".
 *
 * "Download" queues the chosen databases with `AppCore.packDownloads` (on Android a WorkManager job with its
 * notification), so the download goes on when the sheet, the screen or the app is left. The sheet then shows the
 * progress, and closes by itself when everything chosen is on the phone.
 *
 * @param lookedUp what could not be looked up, as the user typed or scanned it; only with [PackOfferReason.SERVER_DOWN]
 * @param onEnd    how the offer ended; told once. After [PackOfferEnd.CANNOT_START] the sheet stays open and says why
 *                 nothing runs, so the caller goes on without the databases.
 * @param onClose  the sheet is to be taken off the screen
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PackOfferSheet(reason: PackOfferReason, lookedUp: String?, onEnd: (PackOfferEnd) -> Unit, onClose: () -> Unit) {
    val app = LocalAppCore.current
    val packs by app.core.packs.state.collectAsState()
    // What is offered is settled when the sheet opens: a row does not vanish when its database arrives.
    var offeredIds by rememberSaveable { mutableStateOf<String?>(null) }
    var chosenIds by rememberSaveable { mutableStateOf("") }
    var startedIds by rememberSaveable { mutableStateOf("") }
    var wifiOnly by rememberSaveable { mutableStateOf(true) }
    var waited by remember { mutableStateOf(false) }
    var ended by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (offeredIds == null) offeredIds = PackOffer.offered(app.io { this.packs.refresh() }).ids()
    }
    val offered = offeredIds?.kinds() ?: return
    val chosen = chosenIds.kinds().toSet()
    val started = startedIds.kinds().toSet()

    fun end(how: PackOfferEnd) {
        if (!ended) {
            ended = true
            onEnd(how)
        }
    }

    // Nothing left to offer (everything arrived while the screen was open): there is no sheet to show.
    LaunchedEffect(offered) {
        if (offered.isEmpty()) onClose()
    }
    LaunchedEffect(startedIds) {
        if (started.isNotEmpty()) {
            waited = false
            delay(START_GRACE)
            waited = true
        }
    }
    val progress = PackOffer.progress(packs, started, waited)
    LaunchedEffect(progress, started.isNotEmpty()) {
        if (started.isEmpty()) return@LaunchedEffect
        when (progress) {
            PackOfferProgress.DONE -> {
                end(PackOfferEnd.DOWNLOADED)
                onClose()
            }
            PackOfferProgress.STALLED -> end(PackOfferEnd.CANNOT_START)
            PackOfferProgress.STARTING, PackOfferProgress.RUNNING -> Unit
        }
    }
    if (offered.isEmpty()) return

    fun dismiss() {
        end(if (started.isEmpty()) PackOfferEnd.NOT_NOW else PackOfferEnd.HIDDEN)
        onClose()
    }

    NutriSheet(onDismiss = ::dismiss) {
        val title = when (reason) {
            PackOfferReason.SERVER_DOWN -> stringResource(Res.string.pack_offer_down_title)
            PackOfferReason.FIRST_SCAN -> stringResource(Res.string.pack_offer_scan_title)
            PackOfferReason.ASKED -> stringResource(Res.string.fooddb_packs)
        }
        val body = when (reason) {
            PackOfferReason.SERVER_DOWN -> lookedUp?.let { stringResource(Res.string.pack_offer_down_body, it) }
                ?: stringResource(Res.string.fooddb_packs_hint)
            PackOfferReason.FIRST_SCAN -> stringResource(Res.string.pack_offer_scan_body)
            PackOfferReason.ASKED -> stringResource(Res.string.fooddb_packs_hint)
        }
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

        if (started.isEmpty()) {
            PackOffer.rows(packs, offered).forEach { row ->
                ChoiceRow(row, checked = row.kind in chosen) { tick ->
                    chosenIds = (if (tick) chosen + row.kind else chosen - row.kind).ids()
                }
            }
            Row(
                Modifier.fillMaxWidth().toggleable(value = wifiOnly, role = Role.Switch, onValueChange = { wifiOnly = it }).padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(stringResource(Res.string.fooddb_wifi_only), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(checked = wifiOnly, onCheckedChange = null)
            }
            // The same button twice: neither answer is the one the app wants.
            TwoButtons(
                first = stringResource(Res.string.pack_offer_not_now) to ::dismiss,
                second = stringResource(Res.string.fooddb_action_download) to {
                    val kinds = offered.filter { it in chosen }
                    val onWifi = wifiOnly
                    startedIds = kinds.ids()
                    // In the app's scope: closing the sheet right after the tap must not lose the download.
                    app.scope.launch {
                        app.io { kinds.forEach { this.packs.setWifiOnly(it, onWifi) } }
                        kinds.forEach { app.packDownloads.start(it, onWifi) }
                    }
                    Unit
                },
                secondEnabled = chosen.isNotEmpty(),
            )
        } else {
            PackOffer.rows(packs, offered.filter { it in started }).forEach { ProgressRow(it) }
            Text(
                stringResource(Res.string.pack_offer_background),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FilledTonalButton(onClick = ::dismiss, modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.pack_offer_close)) }
        }
    }
}

/**
 * "Download databases to search without internet": the small line under a lookup that failed because our server
 * cannot be reached. It opens the sheet, however often the sheet came up by itself before.
 */
@Composable
fun PackOfferLine(onClick: () -> Unit, modifier: Modifier = Modifier) {
    TextButton(onClick = onClick, modifier = modifier) {
        Text(stringResource(Res.string.pack_offer_line), style = MaterialTheme.typography.labelLarge)
    }
}

/** A database to tick: its name, what it adds and its size are one item for a screen reader, with the checkbox. */
@Composable
private fun ChoiceRow(row: PackOfferRow, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Checkbox, onValueChange = onChecked).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(packName(row.kind)), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(packAbout(row.kind)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val size = packSizeText(row.sizeBytes)
            Text(
                if (row.approximate) stringResource(Res.string.pack_offer_size_about, size) else size,
                style = MaterialTheme.typography.bodyMedium.tabular,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A database that is on its way: its name, what is being done, and the bar. */
@Composable
private fun ProgressRow(row: PackOfferRow) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(packName(row.kind)), style = MaterialTheme.typography.bodyLarge)
        Text(
            statusText(row.status),
            style = MaterialTheme.typography.bodyMedium.tabular,
            color = if (row.status is PackStatus.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
        if (row.status.busy) {
            val progress = row.progress
            if (progress != null) {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    }
}

/** Two buttons of the same kind and width: side by side, or under each other when the font is large. */
@Composable
private fun TwoButtons(first: Pair<String, () -> Unit>, second: Pair<String, () -> Unit>, secondEnabled: Boolean) {
    if (LocalDensity.current.fontScale >= STACKED_BUTTONS_FONT_SCALE) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = first.second, modifier = Modifier.fillMaxWidth()) { Text(first.first) }
            FilledTonalButton(onClick = second.second, enabled = secondEnabled, modifier = Modifier.fillMaxWidth()) { Text(second.first) }
        }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = first.second, modifier = Modifier.weight(1f)) { Text(first.first) }
            FilledTonalButton(onClick = second.second, enabled = secondEnabled, modifier = Modifier.weight(1f)) { Text(second.first) }
        }
    }
}

private fun Collection<PackKind>.ids(): String = joinToString(",") { it.id }

private fun String.kinds(): List<PackKind> = split(',').mapNotNull(PackKind::of)
