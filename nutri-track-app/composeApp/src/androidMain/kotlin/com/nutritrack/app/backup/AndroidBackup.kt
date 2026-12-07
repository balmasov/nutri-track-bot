package com.nutritrack.app.backup

import android.content.Context
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.backup.AutomaticBackup
import java.io.File

/**
 * Wires the automatic backup on Android (UX foundation 6.5).
 *
 * - `files/snapshots/`: the daily local snapshots, gzip, encrypted with [KeystoreCipher]. They never leave the
 *   phone (not in Android Auto Backup), so a device-bound key is fine there.
 * - `files/autobackup/`: one gzip JSON copy of the latest data, **not** encrypted by the app, so it restores on any
 *   phone. It is the only thing Android Auto Backup takes (androidApp `res/xml/backup_rules.xml`,
 *   `data_extraction_rules.xml`); Android encrypts it end to end with the screen lock. The databases, including
 *   the reference food database that comes with the app, are left out, which keeps far below the 25 MB limit.
 *
 * At start, off the main thread and before the first-run stage: `BackupController.restoreSystemCopyIfEmpty()`,
 * so a phone that Android restored gets its diary back and skips Welcome.
 */
object AndroidBackup {
    fun automatic(context: Context, core: NutriCore): AutomaticBackup {
        val files = context.applicationContext.filesDir
        return AutomaticBackup(
            backup = core.backup,
            snapshots = FileBackupStorage(File(files, SNAPSHOTS_DIR), KeystoreCipher()),
            systemCopy = FileBackupStorage(File(files, SYSTEM_COPY_DIR)),
            clock = core.clock,
            zone = { core.profiles.get().zone },
            isFreshDatabase = { !core.appState.get().onboarded && !core.appState.hasAnyEntry() },
        )
    }

    const val SNAPSHOTS_DIR = "snapshots"

    /** Must match `<include domain="file" path="autobackup/">` in androidApp's backup rules. */
    const val SYSTEM_COPY_DIR = "autobackup"
}
