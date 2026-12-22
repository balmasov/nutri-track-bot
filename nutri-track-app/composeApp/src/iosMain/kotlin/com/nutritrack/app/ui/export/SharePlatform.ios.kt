package com.nutritrack.app.ui.export

import androidx.compose.runtime.Composable

/** iOS comes later: the share sheet (`UIActivityViewController`) is not wired yet, so sharing does nothing. */
@Composable
actual fun rememberFileSharer(): FileSharer = FileSharer { _, _, _, _ -> }

/** iOS comes later: the document picker is not wired yet. */
@Composable
actual fun rememberFileSaver(mimeType: String, onSaved: (Boolean) -> Unit): FileSaver = FileSaver { _, _ -> onSaved(false) }

/** iOS comes later: `UIPasteboard` is not wired yet. */
@Composable
actual fun rememberTextCopier(): TextCopier = TextCopier { _, _ -> }

/** iOS comes later: `UIPasteboard` is not wired yet. */
@Composable
actual fun rememberSecretCopier(): TextCopier = TextCopier { _, _ -> }

/** iOS comes later: the activity sheet is not wired yet. */
@Composable
actual fun rememberTextSharer(): TextSharer = TextSharer { }
