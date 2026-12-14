package com.nutritrack.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable

/** iOS has no wallpaper colours; the static brand scheme is used. */
@Composable
internal actual fun platformDynamicColorScheme(darkTheme: Boolean): ColorScheme? = null

internal actual fun dynamicColorSupported(): Boolean = false

@Composable
internal actual fun SystemBarsAppearance(darkTheme: Boolean) = Unit
