package com.nutritrack.app.ui.export

import androidx.compose.runtime.Composable

/** Hands a file the app made to another app through the system share sheet. The app itself sends nothing. */
fun interface FileSharer {
    /** @param chooserTitle the share sheet's title, e.g. "Share CSV" */
    fun share(fileName: String, mimeType: String, bytes: ByteArray, chooserTitle: String)
}

@Composable
expect fun rememberFileSharer(): FileSharer
