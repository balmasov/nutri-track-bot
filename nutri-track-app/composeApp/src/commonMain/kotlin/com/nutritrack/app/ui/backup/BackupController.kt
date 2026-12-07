package com.nutritrack.app.ui.backup

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nutritrack.shared.backup.AutomaticBackup
import com.nutritrack.shared.backup.BackupException
import com.nutritrack.shared.backup.BackupFile
import com.nutritrack.shared.backup.BackupFormat
import com.nutritrack.shared.backup.BackupService
import com.nutritrack.shared.backup.Snapshot
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Instant

/** What the Backup screen and the More row show. */
data class BackupUiState(
    /** When the newest local snapshot was taken; null before the first one. */
    val lastBackupAt: Instant? = null,
    /** Local snapshots, newest first. */
    val snapshots: List<Snapshot> = emptyList(),
    /** The last automatic or manual backup failed to write. */
    val failed: Boolean = false,
    val working: Boolean = false,
    /** A backup waiting for the user to confirm the restore, with what it holds. */
    val pendingRestore: PendingRestore? = null,
    /** A file the user picked could not be read. */
    val openError: OpenError? = null,
    /** Last finished action, for a one-line confirmation (snackbar). */
    val done: Done? = null,
) {
    enum class Done { BACKED_UP, RESTORED, COPY_SAVED, COPY_FAILED, RESTORE_FAILED }

    enum class OpenError { NOT_A_BACKUP, TOO_NEW, UNREADABLE }
}

/** A backup waiting for confirmation; `file.preview` is what the dialog shows. */
data class PendingRestore(val file: BackupFile)

/**
 * Backup and restore for the UI (UX foundation 3.12, 5.1, 6.5). Database and file work runs on [io]; the state
 * is Compose state, read on the main thread.
 *
 * @param onRestored called after a restore replaced the data (the first-run flow ends, screens reload)
 */
class BackupController(
    private val automatic: AutomaticBackup,
    private val backup: BackupService,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.Default,
    private val onRestored: () -> Unit = {},
) {
    var state by mutableStateOf(BackupUiState())
        private set

    /** Reads the snapshot list; call when the Backup screen or the More tab opens. */
    fun refresh() {
        scope.launch {
            val snapshots = withContext(io) { automatic.snapshots() }
            state = state.copy(
                snapshots = snapshots,
                lastBackupAt = snapshots.firstOrNull()?.createdAt,
                failed = automatic.lastFailure != null,
            )
        }
    }

    /**
     * First start after a reinstall: brings back the diary from the copy Android restored. Call once at start,
     * before the first-run stage is computed. Returns true if it restored.
     */
    suspend fun restoreSystemCopyIfEmpty(): Boolean = withContext(io) { automatic.restoreSystemCopyIfEmpty() }

    /** App start or back in the foreground: the daily snapshot. */
    fun onAppStart() = background { automatic.onAppStart() }

    /** App in the background: refresh the copy that Android backs up. */
    fun onAppStop() = background { automatic.onAppStop() }

    fun backUpNow() = action(BackupUiState.Done.BACKED_UP) { automatic.backUpNow() }

    /** A snapshot from the list: show what it holds before anything is replaced. */
    fun chooseSnapshot(snapshot: Snapshot) = open { automatic.read(snapshot) }

    /** A file the user picked (already decompressed by the platform), or null if they cancelled. */
    fun openFile(bytes: ByteArray?) {
        if (bytes == null) return
        open { backup.read(bytes.decodeToString()) }
    }

    fun confirmRestore() {
        val pending = state.pendingRestore ?: return
        state = state.copy(pendingRestore = null, working = true)
        scope.launch {
            val ok = withContext(io) { runCatching { automatic.restore(pending.file) }.isSuccess }
            state = state.copy(working = false, done = if (ok) BackupUiState.Done.RESTORED else BackupUiState.Done.RESTORE_FAILED)
            refresh()
            if (ok) onRestored()
        }
    }

    fun cancelRestore() {
        state = state.copy(pendingRestore = null)
    }

    fun dismissOpenError() {
        state = state.copy(openError = null)
    }

    fun consumeDone() {
        state = state.copy(done = null)
    }

    /** The bytes of a copy to save where the user chooses ("Save a copy"): plain JSON, readable on any phone. */
    suspend fun exportCopy(): ByteArray = withContext(io) { backup.exportJson().encodeToByteArray() }

    fun copySaved(ok: Boolean) {
        state = state.copy(done = if (ok) BackupUiState.Done.COPY_SAVED else BackupUiState.Done.COPY_FAILED)
    }

    private fun open(read: () -> BackupFile) {
        scope.launch {
            val result = withContext(io) { runCatching { read() } }
            state = result.fold(
                onSuccess = { state.copy(pendingRestore = PendingRestore(it), openError = null) },
                onFailure = { e -> state.copy(openError = openErrorOf(e)) },
            )
        }
    }

    private fun background(block: () -> Unit) {
        scope.launch {
            withContext(io) { block() }
            refresh()
        }
    }

    private fun action(done: BackupUiState.Done, block: () -> Unit) {
        state = state.copy(working = true)
        scope.launch {
            val ok = withContext(io) { runCatching(block).isSuccess }
            state = state.copy(working = false, done = if (ok) done else null)
            refresh()
        }
    }

    companion object {
        /** Suggested file name of a saved copy: "nutritrack-backup-2026-12-07.json". */
        fun copyFileName(at: kotlin.time.Instant): String = BackupFormat.fileName(at)

        internal fun openErrorOf(e: Throwable): BackupUiState.OpenError = when ((e as? BackupException)?.reason) {
            BackupException.Reason.NOT_A_BACKUP -> BackupUiState.OpenError.NOT_A_BACKUP
            BackupException.Reason.TOO_NEW -> BackupUiState.OpenError.TOO_NEW
            null -> BackupUiState.OpenError.UNREADABLE
        }
    }
}
