package com.nutritrack.app.ui.fooddb

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_cancel
import com.nutritrack.app.resources.fooddb_action_cancel
import com.nutritrack.app.resources.fooddb_action_delete
import com.nutritrack.app.resources.fooddb_action_download
import com.nutritrack.app.resources.fooddb_action_retry
import com.nutritrack.app.resources.fooddb_action_update
import com.nutritrack.app.resources.fooddb_check
import com.nutritrack.app.resources.fooddb_check_failed
import com.nutritrack.app.resources.fooddb_checked_at
import com.nutritrack.app.resources.fooddb_checking
import com.nutritrack.app.resources.fooddb_delete_text
import com.nutritrack.app.resources.fooddb_delete_title
import com.nutritrack.app.resources.fooddb_failed_damaged
import com.nutritrack.app.resources.fooddb_failed_newer_app
import com.nutritrack.app.resources.fooddb_failed_not_published
import com.nutritrack.app.resources.fooddb_failed_not_verified
import com.nutritrack.app.resources.fooddb_failed_no_space
import com.nutritrack.app.resources.fooddb_failed_not_saved
import com.nutritrack.app.resources.fooddb_failed_storage
import com.nutritrack.app.resources.fooddb_failed_unreachable
import com.nutritrack.app.resources.fooddb_foods
import com.nutritrack.app.resources.fooddb_mode
import com.nutritrack.app.resources.fooddb_mode_offline
import com.nutritrack.app.resources.fooddb_mode_offline_hint
import com.nutritrack.app.resources.fooddb_mode_online
import com.nutritrack.app.resources.fooddb_mode_online_hint
import com.nutritrack.app.resources.fooddb_never_checked
import com.nutritrack.app.resources.fooddb_no_server
import com.nutritrack.app.resources.fooddb_offline_actions_hint
import com.nutritrack.app.resources.fooddb_offline_dialog_anyway
import com.nutritrack.app.resources.fooddb_offline_dialog_download
import com.nutritrack.app.resources.fooddb_offline_dialog_text
import com.nutritrack.app.resources.fooddb_offline_dialog_title
import com.nutritrack.app.resources.fooddb_pack_branded
import com.nutritrack.app.resources.fooddb_pack_branded_about
import com.nutritrack.app.resources.fooddb_pack_details
import com.nutritrack.app.resources.fooddb_pack_generic
import com.nutritrack.app.resources.fooddb_pack_generic_about
import com.nutritrack.app.resources.fooddb_pack_off_us
import com.nutritrack.app.resources.fooddb_pack_off_us_about
import com.nutritrack.app.resources.fooddb_pack_off_us_licence
import com.nutritrack.app.resources.fooddb_packs
import com.nutritrack.app.resources.fooddb_packs_hint
import com.nutritrack.app.resources.fooddb_packs_on_phone
import com.nutritrack.app.resources.fooddb_products
import com.nutritrack.app.resources.fooddb_row_no_packs
import com.nutritrack.app.resources.fooddb_row_no_server
import com.nutritrack.app.resources.fooddb_row_offline
import com.nutritrack.app.resources.fooddb_row_online
import com.nutritrack.app.resources.fooddb_row_state
import com.nutritrack.app.resources.fooddb_source_off
import com.nutritrack.app.resources.fooddb_source_usda
import com.nutritrack.app.resources.fooddb_sources
import com.nutritrack.app.resources.fooddb_status_available
import com.nutritrack.app.resources.fooddb_status_downloading
import com.nutritrack.app.resources.fooddb_status_installed
import com.nutritrack.app.resources.fooddb_status_installing
import com.nutritrack.app.resources.fooddb_status_not_installed
import com.nutritrack.app.resources.fooddb_status_not_published
import com.nutritrack.app.resources.fooddb_status_removing
import com.nutritrack.app.resources.fooddb_status_starting
import com.nutritrack.app.resources.fooddb_status_update
import com.nutritrack.app.resources.fooddb_status_verifying
import com.nutritrack.app.resources.fooddb_status_waiting
import com.nutritrack.app.resources.fooddb_status_waiting_wifi
import com.nutritrack.app.resources.fooddb_title
import com.nutritrack.app.resources.fooddb_wifi_only
import com.nutritrack.app.resources.goals_percent_symbol
import com.nutritrack.app.resources.unit_gb
import com.nutritrack.app.resources.unit_kb
import com.nutritrack.app.resources.unit_mb
import com.nutritrack.app.ui.backup.backupWhen
import com.nutritrack.app.ui.components.FoundationPreviews
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.text.pluralStringResource
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.app.ui.theme.NutriTheme
import com.nutritrack.app.ui.theme.tabular
import com.nutritrack.shared.app.FoodMode
import com.nutritrack.shared.packs.PackFailure
import com.nutritrack.shared.packs.PackKind
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.StringResource

/**
 * More → Food databases: where foods are searched (online through our server, or only on this phone), and the
 * databases that can be downloaded for use without a connection.
 *
 * The screen only shows [state] and reports taps; the rules (what a mode switch needs, which buttons a pack has)
 * are in [FoodDatabasesState]. Its two dialogs are its own: the question before offline-only without the basic
 * foods, and the confirmation of a delete.
 *
 * @param onMode     the mode was chosen (after the question, when one was needed)
 * @param onDownload download, update or try again: the same install
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FoodDatabasesScreen(
    state: FoodDatabasesState,
    onBack: () -> Unit,
    onMode: (FoodMode) -> Unit,
    onDownload: (PackKind) -> Unit,
    onCancel: (PackKind) -> Unit,
    onDelete: (PackKind) -> Unit,
    onWifiOnly: (PackKind, Boolean) -> Unit,
    onCheck: () -> Unit,
    modifier: Modifier = Modifier,
    banner: @Composable () -> Unit = {},
) {
    var askBasicFirst by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }

    fun choose(mode: FoodMode) {
        when (state.switchTo(mode)) {
            ModeSwitch.NONE -> Unit
            ModeSwitch.APPLY -> onMode(mode)
            ModeSwitch.ASK_BASIC_FIRST -> askBasicFirst = true
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = { NutriTopAppBar(title = stringResource(Res.string.fooddb_title), onBack = onBack) },
        snackbarHost = { NutriSnackbarHost() },
    ) { innerPadding ->
        LazyColumn(contentPadding = innerPadding) {
            item { banner() }
            item { SectionHeader(stringResource(Res.string.fooddb_mode)) }
            if (state.serverAvailable) {
                item {
                    ModeOption(
                        title = stringResource(Res.string.fooddb_mode_online),
                        hint = stringResource(Res.string.fooddb_mode_online_hint),
                        selected = state.mode == FoodMode.ONLINE,
                        onClick = { choose(FoodMode.ONLINE) },
                    )
                }
                item {
                    ModeOption(
                        title = stringResource(Res.string.fooddb_mode_offline),
                        hint = stringResource(Res.string.fooddb_mode_offline_hint),
                        selected = state.mode == FoodMode.OFFLINE_ONLY,
                        onClick = { choose(FoodMode.OFFLINE_ONLY) },
                    )
                }
            } else {
                item { Note(stringResource(Res.string.fooddb_no_server)) }
            }

            item { HorizontalDivider(Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.outlineVariant) }
            item { SectionHeader(stringResource(Res.string.fooddb_packs)) }
            item { Note(stringResource(Res.string.fooddb_packs_hint)) }
            items(state.packs, key = { it.kind.id }) { pack ->
                PackCard(
                    pack = pack,
                    onDownload = { onDownload(pack.kind) },
                    onCancel = { onCancel(pack.kind) },
                    onDelete = { deleting = pack.kind.id },
                    onWifiOnly = { onWifiOnly(pack.kind, it) },
                )
            }
            if (state.serverAvailable) {
                item {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                        OutlinedButton(onClick = onCheck, enabled = state.canCheck) {
                            Text(stringResource(if (state.checking) Res.string.fooddb_checking else Res.string.fooddb_check))
                        }
                        val line = when {
                            !state.online -> stringResource(Res.string.fooddb_offline_actions_hint)
                            state.checkFailed -> stringResource(Res.string.fooddb_check_failed)
                            else -> checkedLine(state.checkedAt)
                        }
                        Text(
                            line,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.online && state.checkFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }

            item { HorizontalDivider(Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.outlineVariant) }
            item { SectionHeader(stringResource(Res.string.fooddb_sources)) }
            item { Note(stringResource(Res.string.fooddb_source_usda)) }
            item { Note(stringResource(Res.string.fooddb_source_off)) }
        }
    }

    if (askBasicFirst) {
        AlertDialog(
            onDismissRequest = { askBasicFirst = false },
            title = { Text(stringResource(Res.string.fooddb_offline_dialog_title)) },
            text = { Text(stringResource(Res.string.fooddb_offline_dialog_text)) },
            confirmButton = {
                // The download needs the network, so the mode stays online; offline-only is one tap away afterwards.
                TextButton(onClick = { askBasicFirst = false; onDownload(PackKind.GENERIC) }) {
                    Text(stringResource(Res.string.fooddb_offline_dialog_download))
                }
            },
            dismissButton = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { askBasicFirst = false }) { Text(stringResource(Res.string.action_cancel)) }
                    TextButton(onClick = { askBasicFirst = false; onMode(FoodMode.OFFLINE_ONLY) }) {
                        Text(stringResource(Res.string.fooddb_offline_dialog_anyway))
                    }
                }
            },
        )
    }
    deleting?.let(PackKind::of)?.let { kind ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(Res.string.fooddb_delete_title, stringResource(packName(kind)))) },
            text = { Text(stringResource(Res.string.fooddb_delete_text)) },
            confirmButton = {
                TextButton(onClick = { deleting = null; onDelete(kind) }) { Text(stringResource(Res.string.fooddb_action_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(Res.string.action_cancel)) } },
        )
    }
}

/** The More row's state line: "Online · 1 pack on this phone". */
@Composable
fun foodDatabasesRowState(state: FoodDatabasesRowState): String {
    val mode = stringResource(
        when {
            !state.serverAvailable -> Res.string.fooddb_row_no_server
            state.mode == FoodMode.OFFLINE_ONLY -> Res.string.fooddb_row_offline
            else -> Res.string.fooddb_row_online
        },
    )
    val packs = if (state.installedPacks == 0) {
        stringResource(Res.string.fooddb_row_no_packs)
    } else {
        pluralStringResource(
            Res.plurals.fooddb_packs_on_phone, state.installedPacks,
            LocalFormatters.current.numbers.whole(state.installedPacks.toDouble()),
        )
    }
    return stringResource(Res.string.fooddb_row_state, mode, packs)
}

internal fun packName(kind: PackKind): StringResource = when (kind) {
    PackKind.GENERIC -> Res.string.fooddb_pack_generic
    PackKind.BRANDED -> Res.string.fooddb_pack_branded
    PackKind.OFF_US -> Res.string.fooddb_pack_off_us
}

internal fun packAbout(kind: PackKind): StringResource = when (kind) {
    PackKind.GENERIC -> Res.string.fooddb_pack_generic_about
    PackKind.BRANDED -> Res.string.fooddb_pack_branded_about
    PackKind.OFF_US -> Res.string.fooddb_pack_off_us_about
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp).semantics { heading() },
    )
}

@Composable
private fun Note(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
}

/** One of the two modes: a radio button with its name and what it means, read and tapped as one item. */
@Composable
private fun ModeOption(title: String, hint: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PackCard(
    pack: PackRow,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onWifiOnly: (Boolean) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Column(
            // Name, description and status are one item for a screen reader; the buttons and the switch are their own.
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(stringResource(packName(pack.kind)), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(packAbout(pack.kind)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            packDetails(pack)?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium.tabular, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                statusText(pack.status),
                style = MaterialTheme.typography.bodyMedium.tabular,
                color = if (pack.status is PackStatus.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            if (pack.kind == PackKind.OFF_US) {
                Text(
                    pack.attribution ?: stringResource(Res.string.fooddb_pack_off_us_licence),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (pack.status.busy) {
            val progress = pack.progress
            val bar = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            if (progress != null) LinearProgressIndicator(progress = { progress }, modifier = bar) else LinearProgressIndicator(bar)
        }
        if (pack.actions.isNotEmpty()) {
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pack.actions.forEach { action ->
                    when (action) {
                        PackAction.DOWNLOAD -> Button(onClick = onDownload) { Text(stringResource(Res.string.fooddb_action_download)) }
                        PackAction.UPDATE -> Button(onClick = onDownload) { Text(stringResource(Res.string.fooddb_action_update)) }
                        PackAction.RETRY -> Button(onClick = onDownload) { Text(stringResource(Res.string.fooddb_action_retry)) }
                        PackAction.CANCEL -> OutlinedButton(onClick = onCancel) { Text(stringResource(Res.string.fooddb_action_cancel)) }
                        PackAction.DELETE -> OutlinedButton(onClick = onDelete) { Text(stringResource(Res.string.fooddb_action_delete)) }
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth()
                .toggleable(value = pack.wifiOnly, role = Role.Switch, onValueChange = onWifiOnly)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val wifiOnly = stringResource(Res.string.fooddb_wifi_only)
            // There is one such switch per database: a screen reader says for which.
            val spoken = "$wifiOnly, ${stringResource(packName(pack.kind))}"
            Text(
                wifiOnly,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f).semantics { contentDescription = spoken },
            )
            Switch(checked = pack.wifiOnly, onCheckedChange = null)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** "15,000 foods · 4.1 MB", or the part of it that is known. */
@Composable
private fun packDetails(pack: PackRow): String? {
    val format = LocalFormatters.current
    val items = pack.items?.takeIf { it in 0..Int.MAX_VALUE }?.let { count ->
        pluralStringResource(
            if (pack.kind == PackKind.GENERIC) Res.plurals.fooddb_foods else Res.plurals.fooddb_products,
            count.toInt(), format.numbers.whole(count.toDouble()),
        )
    }
    val size = pack.sizeBytes?.let { packSizeText(it) }
    return when {
        items != null && size != null -> stringResource(Res.string.fooddb_pack_details, items, size)
        else -> items ?: size
    }
}

/** "4.1 MB": a size in the units of the language. */
@Composable
internal fun packSizeText(bytes: Long): String {
    val format = LocalFormatters.current
    val size = PackSize.of(bytes)
    val unit = stringResource(
        when (size.unit) {
            PackSize.SizeUnit.KB -> Res.string.unit_kb
            PackSize.SizeUnit.MB -> Res.string.unit_mb
            PackSize.SizeUnit.GB -> Res.string.unit_gb
        },
    )
    return format.withUnit(format.numbers.decimal(size.value, size.fractionDigits), unit)
}

@Composable
internal fun statusText(status: PackStatus): String {
    val format = LocalFormatters.current

    @Composable
    fun version(version: String): String = FoodDatabasesState.versionDate(version)?.let { format.dates.longDateWithYear(it) } ?: version

    @Composable
    fun percent(value: Int): String = format.withUnit(format.numbers.whole(value.toDouble()), stringResource(Res.string.goals_percent_symbol))

    return when (status) {
        is PackStatus.NotInstalled -> status.version?.let { stringResource(Res.string.fooddb_status_available, version(it)) }
            ?: stringResource(Res.string.fooddb_status_not_installed)
        PackStatus.NotPublished -> stringResource(Res.string.fooddb_status_not_published)
        is PackStatus.Installed -> stringResource(Res.string.fooddb_status_installed, version(status.version))
        is PackStatus.UpdateAvailable -> stringResource(Res.string.fooddb_status_update, version(status.version))
        is PackStatus.Waiting ->
            stringResource(if (status.forWifi) Res.string.fooddb_status_waiting_wifi else Res.string.fooddb_status_waiting)
        is PackStatus.Downloading -> status.percent?.let { stringResource(Res.string.fooddb_status_downloading, percent(it)) }
            ?: stringResource(Res.string.fooddb_status_starting)
        PackStatus.Verifying -> stringResource(Res.string.fooddb_status_verifying)
        is PackStatus.Installing -> status.percent?.let { stringResource(Res.string.fooddb_status_installing, percent(it)) }
            ?: stringResource(Res.string.fooddb_status_verifying)
        PackStatus.Removing -> stringResource(Res.string.fooddb_status_removing)
        is PackStatus.Failed -> stringResource(
            when (status.reason) {
                PackFailure.UNREACHABLE -> Res.string.fooddb_failed_unreachable
                PackFailure.NOT_PUBLISHED -> Res.string.fooddb_failed_not_published
                PackFailure.DAMAGED -> Res.string.fooddb_failed_damaged
                PackFailure.NEEDS_NEWER_APP -> Res.string.fooddb_failed_newer_app
                PackFailure.NO_SPACE -> Res.string.fooddb_failed_no_space
                PackFailure.STORAGE -> Res.string.fooddb_failed_storage
                PackFailure.NOT_SAVED -> Res.string.fooddb_failed_not_saved
                PackFailure.NOT_VERIFIED -> Res.string.fooddb_failed_not_verified
            },
        )
    }
}

@Composable
private fun checkedLine(checkedAt: Instant?): String =
    if (checkedAt == null) stringResource(Res.string.fooddb_never_checked)
    else stringResource(Res.string.fooddb_checked_at, backupWhen(checkedAt, TimeZone.currentSystemDefault()))

private fun sampleState(mode: FoodMode) = FoodDatabasesState(
    mode = mode,
    serverAvailable = true,
    packs = listOf(
        PackRow(PackKind.GENERIC, PackStatus.Installed("2026-12-13.1"), listOf(PackAction.DELETE), 4_100_000, 14_312, false, null),
        PackRow(PackKind.BRANDED, PackStatus.Downloading(42), listOf(PackAction.CANCEL), 148_000_000, 452_998, true, null),
        PackRow(PackKind.OFF_US, PackStatus.Failed(PackFailure.UNREACHABLE), listOf(PackAction.RETRY), 96_000_000, 812_450, true, null),
    ),
    checkedAt = Instant.parse("2026-12-13T09:05:00Z"),
    checking = false,
    checkFailed = false,
)

@FoundationPreviews
@Composable
private fun FoodDatabasesScreenPreview() = NutriTheme {
    FoodDatabasesScreen(sampleState(FoodMode.ONLINE), onBack = {}, onMode = {}, onDownload = {}, onCancel = {}, onDelete = {},
        onWifiOnly = { _, _ -> }, onCheck = {})
}

@FoundationPreviews
@Composable
private fun FoodDatabasesOfflinePreview() = NutriTheme {
    val state = FoodDatabasesState(
        mode = FoodMode.OFFLINE_ONLY,
        serverAvailable = true,
        packs = listOf(
            PackRow(PackKind.GENERIC, PackStatus.UpdateAvailable("2026-12-20.1"), listOf(PackAction.DELETE), 4_100_000, 14_312, false, null),
            PackRow(PackKind.BRANDED, PackStatus.NotInstalled("2026-12-13.1"), emptyList(), 148_000_000, 452_998, true, null),
            PackRow(PackKind.OFF_US, PackStatus.NotPublished, emptyList(), null, null, true, null),
        ),
        checkedAt = null,
        checking = false,
        checkFailed = false,
    )
    FoodDatabasesScreen(state, onBack = {}, onMode = {}, onDownload = {}, onCancel = {}, onDelete = {}, onWifiOnly = { _, _ -> }, onCheck = {})
}
