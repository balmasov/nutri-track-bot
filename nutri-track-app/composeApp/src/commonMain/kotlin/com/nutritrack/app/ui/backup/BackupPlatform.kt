package com.nutritrack.app.ui.backup

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/** The system file picker for backup files: Android's Storage Access Framework, so no storage permission. */
interface BackupFileActions {
    /** Lets the user pick a backup file; the bytes (decompressed) or null arrive in `onOpened`. */
    fun open()

    /** Lets the user choose where to save [bytes] as [fileName]; success arrives in `onSaved`. */
    fun save(fileName: String, bytes: ByteArray)
}

@Composable
expect fun rememberBackupFileActions(onOpened: (ByteArray?) -> Unit, onSaved: (Boolean) -> Unit): BackupFileActions

/**
 * Runs the automatic backup with the app's lifecycle: the daily snapshot when the app comes to the foreground,
 * the refresh of the copy Android backs up when it goes to the background. Put it once near the root.
 */
@Composable
fun AutomaticBackupEffect(controller: BackupController) {
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, controller) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> controller.onAppStart()
                Lifecycle.Event.ON_STOP -> controller.onAppStop()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
}
