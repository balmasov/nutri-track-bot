package com.nutritrack.app.ui.backup

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

/** iOS comes later: picking and saving files is not wired yet, so both report nothing. */
@Composable
actual fun rememberBackupFileActions(onOpened: (ByteArray?) -> Unit, onSaved: (Boolean) -> Unit): BackupFileActions =
    remember {
        object : BackupFileActions {
            override fun open() = onOpened(null)
            override fun save(fileName: String, bytes: ByteArray) = onSaved(false)
        }
    }
