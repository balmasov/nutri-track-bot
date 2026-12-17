package com.nutritrack.app.ui.export

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.File

/**
 * Writes the file to `cache/shared/` (replacing what an earlier share left there) and opens the Android share sheet
 * with a read-only content URI from the app's `FileProvider` (authority `<package>.files`, `res/xml/shared_files.xml`
 * in `androidApp`). Nothing leaves the phone unless the user picks an app.
 */
@Composable
actual fun rememberFileSharer(): FileSharer {
    val context = LocalContext.current
    return remember(context) {
        FileSharer { fileName, mimeType, bytes, chooserTitle -> share(context, fileName, mimeType, bytes, chooserTitle) }
    }
}

private fun share(context: Context, fileName: String, mimeType: String, bytes: ByteArray, chooserTitle: String) {
    val dir = File(context.cacheDir, SHARED_DIR)
    dir.deleteRecursively()
    dir.mkdirs()
    val file = File(dir, fileName).apply { writeBytes(bytes) }
    val uri = FileProvider.getUriForFile(context, context.packageName + AUTHORITY_SUFFIX, file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TITLE, fileName)
        clipData = ClipData.newRawUri(fileName, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(send, chooserTitle)
    if (context !is android.app.Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(chooser)
}

private const val SHARED_DIR = "shared"
private const val AUTHORITY_SUFFIX = ".files"

@Composable
actual fun rememberFileSaver(mimeType: String, onSaved: (Boolean) -> Unit): FileSaver {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    val saved by rememberUpdatedState(onSaved)
    var pending by remember { mutableStateOf<ByteArray?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mimeType)) { uri ->
        val bytes = pending
        pending = null
        if (uri == null || bytes == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { resolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } != null }.getOrDefault(false)
            }
            saved(ok)
        }
    }
    return remember(launcher) {
        FileSaver { fileName, bytes ->
            pending = bytes
            launcher.launch(fileName)
        }
    }
}

@Composable
actual fun rememberTextCopier(): TextCopier {
    val context = LocalContext.current
    return remember(context) {
        TextCopier { label, text ->
            context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(label, text))
        }
    }
}

/**
 * Copies a secret (the recovery phrase): marked sensitive, so the clipboard preview and keyboards hide it, and
 * cleared [SECRET_CLIP_SECONDS] later unless something else was copied since.
 */
@Composable
actual fun rememberSecretCopier(): TextCopier {
    val context = LocalContext.current.applicationContext
    return remember(context) {
        TextCopier { label, text ->
            val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return@TextCopier
            val clip = ClipData.newPlainText(label, text)
            clip.description.extras = android.os.PersistableBundle().apply {
                // ClipDescription.EXTRA_IS_SENSITIVE (API 33); the key is read by older versions' keyboards too.
                putBoolean("android.content.extra.IS_SENSITIVE", true)
            }
            clipboard.setPrimaryClip(clip)
            // The system stamps the clip when it becomes the primary one: that stamp tells it apart from a later copy.
            val stamp = runCatching { clipboard.primaryClipDescription?.timestamp }.getOrNull()
            android.os.Handler(android.os.Looper.getMainLooper())
                .postDelayed({ clearSecret(clipboard, label, stamp) }, SECRET_CLIP_SECONDS * 1000L)
        }
    }
}

/**
 * Clears the clipboard if it still holds the secret. In the background Android may not let the app read the
 * clipboard (no description): then it is cleared too, since the secret may still be there.
 */
private fun clearSecret(clipboard: ClipboardManager, label: String, stamp: Long?) {
    val description = runCatching { clipboard.primaryClipDescription }.getOrNull()
    if (description != null) {
        val same = if (stamp != null) description.timestamp == stamp else description.label?.toString() == label
        if (!same) return
    }
    runCatching {
        if (android.os.Build.VERSION.SDK_INT >= 28) clipboard.clearPrimaryClip() else clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
    }
}

/** How long a copied secret stays on the clipboard. */
internal const val SECRET_CLIP_SECONDS = 60L

@Composable
actual fun rememberTextSharer(): TextSharer {
    val context = LocalContext.current
    return remember(context) {
        TextSharer { text ->
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
            context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
