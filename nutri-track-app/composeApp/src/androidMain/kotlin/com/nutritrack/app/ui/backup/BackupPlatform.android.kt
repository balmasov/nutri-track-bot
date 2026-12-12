package com.nutritrack.app.ui.backup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.nutritrack.app.backup.BackupFileCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
actual fun rememberBackupFileActions(onOpened: (ByteArray?) -> Unit, onSaved: (Boolean) -> Unit): BackupFileActions {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    val opened by rememberUpdatedState(onOpened)
    val saved by rememberUpdatedState(onSaved)
    var pending by remember { mutableStateOf<ByteArray?>(null) }

    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            opened(null)
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching { resolver.openInputStream(uri)?.use { BackupFileCodec.decode(it.readBytes()) } }.getOrNull()
            }
            // Unreadable bytes still go on: decoding them reports "not a backup" to the user.
            opened(bytes ?: ByteArray(0))
        }
    }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(MIME_TYPE)) { uri ->
        val bytes = pending
        pending = null
        if (uri == null || bytes == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    resolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } != null
                }.getOrDefault(false)
            }
            saved(ok)
        }
    }
    return remember(openLauncher, saveLauncher) {
        object : BackupFileActions {
            // Any type: providers label backup files inconsistently (octet-stream, gzip or nothing).
            override fun open() = openLauncher.launch(arrayOf("*/*"))

            override fun save(fileName: String, bytes: ByteArray) {
                pending = bytes
                saveLauncher.launch(fileName)
            }
        }
    }
}

// Plain JSON (BackupFormat.fileName ends in .json), so it restores on any phone and opens in any editor.
private const val MIME_TYPE = "application/json"
