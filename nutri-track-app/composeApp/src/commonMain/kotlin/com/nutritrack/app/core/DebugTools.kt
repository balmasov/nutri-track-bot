package com.nutritrack.app.core

import androidx.compose.runtime.Composable

/**
 * Settings for testing the app, in a debug build only: the platform passes them to [AppCore] in a debug build and
 * null in a release one. What implements this ([com.nutritrack.app.ui.text.PadTexts]) is named only by the debug
 * source set of `androidApp`, so R8 leaves it out of a release build (`tools/check_release.py` checks it).
 */
interface DebugTools {
    /** The settings' rows in More → About. */
    @Composable
    fun AboutRows()
}
