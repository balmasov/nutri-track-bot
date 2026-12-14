package com.nutritrack.app.ui.export

import androidx.compose.runtime.Composable

/** iOS comes later: the share sheet (`UIActivityViewController`) is not wired yet, so sharing does nothing. */
@Composable
actual fun rememberFileSharer(): FileSharer = FileSharer { _, _, _, _ -> }
