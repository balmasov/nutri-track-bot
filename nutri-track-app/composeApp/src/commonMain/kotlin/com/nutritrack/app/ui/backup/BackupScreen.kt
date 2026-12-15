package com.nutritrack.app.ui.backup

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.backup_automatic
import com.nutritrack.app.resources.backup_export
import com.nutritrack.app.resources.backup_export_hint
import com.nutritrack.app.resources.backup_automatic_last
import com.nutritrack.app.resources.backup_automatic_none
import com.nutritrack.app.resources.backup_automatic_on
import com.nutritrack.app.resources.backup_cancel
import com.nutritrack.app.resources.backup_done_backed_up
import com.nutritrack.app.resources.backup_done_copy_failed
import com.nutritrack.app.resources.backup_done_copy_saved
import com.nutritrack.app.resources.backup_done_restore_failed
import com.nutritrack.app.resources.backup_done_restored
import com.nutritrack.app.resources.backup_failed
import com.nutritrack.app.resources.backup_lost_phone
import com.nutritrack.app.resources.backup_now
import com.nutritrack.app.resources.backup_ok
import com.nutritrack.app.resources.backup_open_damaged
import com.nutritrack.app.resources.backup_open_not_a_backup
import com.nutritrack.app.resources.backup_open_too_new
import com.nutritrack.app.resources.backup_restore_body
import com.nutritrack.app.resources.backup_restore_confirm
import com.nutritrack.app.resources.backup_restore_file
import com.nutritrack.app.resources.backup_restore_title
import com.nutritrack.app.resources.backup_row_failed
import com.nutritrack.app.resources.backup_row_state
import com.nutritrack.app.resources.backup_save_copy
import com.nutritrack.app.resources.backup_snapshots
import com.nutritrack.app.resources.backup_title
import com.nutritrack.app.resources.backup_when_date
import com.nutritrack.app.resources.backup_when_today
import com.nutritrack.app.ui.components.FoundationPreviews
import com.nutritrack.app.ui.components.LocalSnackbarHostState
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.theme.NutriTheme
import com.nutritrack.shared.backup.Snapshot
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * More → Backup (UX foundation 3.12): the automatic backup and when it last ran, a plain warning that these
 * copies do not survive a lost phone, Back up now, Save a copy to a file, Restore from a file, and the snapshots
 * on this phone. Every restore shows what the backup holds before anything is replaced ([RestoreDialogs]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BackupScreen(
    state: BackupUiState,
    onBack: () -> Unit,
    onBackUpNow: () -> Unit,
    onSaveCopy: () -> Unit,
    onRestoreFile: () -> Unit,
    onSnapshot: (Snapshot) -> Unit,
    onConfirmRestore: () -> Unit,
    onCancelRestore: () -> Unit,
    onDismissOpenError: () -> Unit,
    onDoneShown: () -> Unit,
    modifier: Modifier = Modifier,
    onExport: (() -> Unit)? = null,
    zone: TimeZone = TimeZone.currentSystemDefault(),
    clock: Clock = Clock.System,
) {
    Scaffold(
        modifier = modifier,
        topBar = { NutriTopAppBar(title = stringResource(Res.string.backup_title), onBack = onBack) },
        snackbarHost = { NutriSnackbarHost() },
    ) { innerPadding ->
        LazyColumn(contentPadding = innerPadding) {
            item {
                ListItem(
                    headlineContent = { Text(stringResource(Res.string.backup_automatic)) },
                    supportingContent = {
                        val last = state.lastBackupAt
                        Text(
                            if (last == null) {
                                stringResource(Res.string.backup_automatic_none)
                            } else {
                                stringResource(Res.string.backup_automatic_last, backupWhen(last, zone, clock))
                            },
                        )
                    },
                    trailingContent = { Text(stringResource(Res.string.backup_automatic_on), style = MaterialTheme.typography.labelLarge) },
                )
            }
            if (state.failed) {
                item {
                    Text(
                        stringResource(Res.string.backup_failed),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }
            item {
                Text(
                    stringResource(Res.string.backup_lost_phone),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            item {
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(onClick = onBackUpNow, enabled = !state.working) { Text(stringResource(Res.string.backup_now)) }
                    OutlinedButton(onClick = onSaveCopy, enabled = !state.working) { Text(stringResource(Res.string.backup_save_copy)) }
                    OutlinedButton(onClick = onRestoreFile, enabled = !state.working) { Text(stringResource(Res.string.backup_restore_file)) }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            if (onExport != null) {
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(Res.string.backup_export)) },
                        supportingContent = { Text(stringResource(Res.string.backup_export_hint)) },
                        modifier = Modifier.clickable(onClick = onExport),
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
            if (state.snapshots.isNotEmpty()) {
                item {
                    Text(
                        stringResource(Res.string.backup_snapshots),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(16.dp).semantics { heading() },
                    )
                }
                items(state.snapshots, key = { it.name }) { snapshot ->
                    ListItem(
                        headlineContent = { Text(backupWhen(snapshot.createdAt, zone, clock)) },
                        trailingContent = { Text(stringResource(Res.string.backup_restore_confirm), color = MaterialTheme.colorScheme.primary) },
                        modifier = Modifier.clickable(enabled = !state.working) { onSnapshot(snapshot) },
                    )
                }
            }
        }
    }

    RestoreDialogs(state, onConfirmRestore, onCancelRestore, onDismissOpenError, zone, clock)
    DoneSnackbar(state.done, onDoneShown)
}

/**
 * The confirmation before a restore ("Backup from Dec 5, 21:40. Entries: 412 …") and the message for a file that
 * is not a readable backup. Used by the Backup screen and by Welcome's "Restore from a backup".
 */
@Composable
fun RestoreDialogs(
    state: BackupUiState,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    onDismissError: () -> Unit,
    zone: TimeZone = TimeZone.currentSystemDefault(),
    clock: Clock = Clock.System,
) {
    val format = LocalFormatters.current
    state.pendingRestore?.let { pending ->
        val s = pending.file.preview
        AlertDialog(
            onDismissRequest = onCancel,
            title = { Text(stringResource(Res.string.backup_restore_title)) },
            text = {
                Text(
                    stringResource(
                        Res.string.backup_restore_body,
                        backupWhen(s.createdAt, zone, clock),
                        format.numbers.whole(s.entries.toDouble()),
                        format.numbers.whole(s.daysWithEntries.toDouble()),
                        format.numbers.whole(s.recipes.toDouble()),
                    ),
                )
            },
            confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(Res.string.backup_restore_confirm)) } },
            dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(Res.string.backup_cancel)) } },
        )
    }
    state.openError?.let { reason ->
        AlertDialog(
            onDismissRequest = onDismissError,
            text = {
                Text(
                    stringResource(
                        when (reason) {
                            BackupUiState.OpenError.NOT_A_BACKUP -> Res.string.backup_open_not_a_backup
                            BackupUiState.OpenError.TOO_NEW -> Res.string.backup_open_too_new
                            BackupUiState.OpenError.UNREADABLE -> Res.string.backup_open_damaged
                        },
                    ),
                )
            },
            confirmButton = { TextButton(onClick = onDismissError) { Text(stringResource(Res.string.backup_ok)) } },
        )
    }
}

/** The More row's state line: "Automatic · this phone only", or the failure (3.12: on the row, never a pop-up). */
@Composable
fun backupRowState(state: BackupUiState): String =
    stringResource(if (state.failed) Res.string.backup_row_failed else Res.string.backup_row_state)

/** "today, 03:10" or "Dec 5, 21:40" in the user's language. */
@Composable
fun backupWhen(instant: Instant, zone: TimeZone, clock: Clock = Clock.System): String {
    val format = LocalFormatters.current
    val at = instant.toLocalDateTime(zone)
    val today = clock.now().toLocalDateTime(zone).date
    val time = format.dates.time(at.time)
    return if (at.date == today) {
        stringResource(Res.string.backup_when_today, time)
    } else {
        stringResource(Res.string.backup_when_date, format.dates.shortDate(at.date), time)
    }
}

@Composable
private fun DoneSnackbar(done: BackupUiState.Done?, onShown: () -> Unit) {
    val host = LocalSnackbarHostState.current
    val text = done?.let {
        stringResource(
            when (it) {
                BackupUiState.Done.BACKED_UP -> Res.string.backup_done_backed_up
                BackupUiState.Done.RESTORED -> Res.string.backup_done_restored
                BackupUiState.Done.COPY_SAVED -> Res.string.backup_done_copy_saved
                BackupUiState.Done.COPY_FAILED -> Res.string.backup_done_copy_failed
                BackupUiState.Done.RESTORE_FAILED -> Res.string.backup_done_restore_failed
            },
        )
    }
    LaunchedEffect(done) {
        if (text != null) {
            try {
                host.showSnackbar(text)
            } finally {
                onShown()
            }
        }
    }
}

@FoundationPreviews
@Composable
private fun BackupScreenPreview() = NutriTheme {
    val now = Clock.System.now()
    BackupScreen(
        state = BackupUiState(
            lastBackupAt = now,
            snapshots = listOf(Snapshot("a", now, "1"), Snapshot("b", now - kotlin.time.Duration.parse("1d"), "2")),
        ),
        onBack = {}, onBackUpNow = {}, onSaveCopy = {}, onRestoreFile = {}, onSnapshot = {},
        onConfirmRestore = {}, onCancelRestore = {}, onDismissOpenError = {}, onDoneShown = {},
    )
}
