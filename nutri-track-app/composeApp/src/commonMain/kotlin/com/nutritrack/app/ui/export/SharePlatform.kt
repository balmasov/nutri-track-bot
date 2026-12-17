package com.nutritrack.app.ui.export

import androidx.compose.runtime.Composable

/** Hands a file the app made to another app through the system share sheet. The app itself sends nothing. */
fun interface FileSharer {
    /** @param chooserTitle the share sheet's title, e.g. "Share CSV" */
    fun share(fileName: String, mimeType: String, bytes: ByteArray, chooserTitle: String)
}

@Composable
expect fun rememberFileSharer(): FileSharer

/** Saves a file the app made where the user chooses (the system file picker, no storage permission). */
fun interface FileSaver {
    fun save(fileName: String, bytes: ByteArray)
}

/** @param onSaved true once written; false when it could not be written. Not called when the user cancels. */
@Composable
expect fun rememberFileSaver(mimeType: String, onSaved: (Boolean) -> Unit): FileSaver

/** Puts text on the system clipboard. */
fun interface TextCopier {
    fun copy(label: String, text: String)
}

@Composable
expect fun rememberTextCopier(): TextCopier

/**
 * Puts a secret (the recovery phrase) on the clipboard, marked sensitive: Android 13+ then hides it from the
 * clipboard preview and keyboard suggestions.
 */
@Composable
expect fun rememberSecretCopier(): TextCopier

/** Shares a short text (an invite link) through the system share sheet; the user picks where it goes. */
fun interface TextSharer {
    fun share(text: String)
}

@Composable
expect fun rememberTextSharer(): TextSharer
