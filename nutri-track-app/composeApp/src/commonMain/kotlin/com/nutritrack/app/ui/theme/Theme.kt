package com.nutritrack.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.format.rememberFormatters

/**
 * The app theme: static light and dark schemes from the brand colour, Inter type scale, macro colours and the
 * formatters for the current UI language. Every screen and every preview is wrapped in it.
 *
 * Colours come from roles (`MaterialTheme.colorScheme`), never from literals. `error` is only for invalid input
 * and failed operations, never for food or for going over a goal.
 */
@Composable
fun NutriTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalMacroColors provides if (darkTheme) DarkMacroColors else LightMacroColors,
        LocalFormatters provides rememberFormatters(),
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = nutriTypography(),
            content = content,
        )
    }
}

/** Theme values that Material 3 has no slot for. */
object NutriTheme {
    val macroColors: MacroColors
        @Composable @ReadOnlyComposable get() = LocalMacroColors.current
}
