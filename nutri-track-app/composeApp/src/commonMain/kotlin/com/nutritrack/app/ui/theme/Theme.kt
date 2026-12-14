package com.nutritrack.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.format.rememberFormatters

/**
 * The app theme: static light and dark schemes from the brand colour (or the wallpaper's, with [dynamicColor]),
 * Inter type scale, macro colours and the formatters for the current UI language. Every screen and every
 * preview is wrapped in it.
 *
 * Colours come from roles (`MaterialTheme.colorScheme`), never from literals. `error` is only for invalid input
 * and failed operations, never for food or for going over a goal.
 */
@Composable
fun NutriTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = (if (dynamicColor) platformDynamicColorScheme(darkTheme) else null)
        ?: if (darkTheme) DarkColors else LightColors
    CompositionLocalProvider(
        LocalMacroColors provides if (darkTheme) DarkMacroColors else LightMacroColors,
        LocalFormatters provides rememberFormatters(),
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = nutriTypography(),
            content = content,
        )
    }
}

/** The theme from the user's [AppearanceSettings]: light, dark or the system's, and wallpaper colours. */
@Composable
fun NutriTheme(
    appearance: AppearanceSettings,
    content: @Composable () -> Unit,
) {
    val dark = appearance.themeMode.isDark(isSystemInDarkTheme())
    SystemBarsAppearance(dark)
    NutriTheme(
        darkTheme = dark,
        dynamicColor = appearance.dynamicColor,
        content = content,
    )
}

/** Theme values that Material 3 has no slot for. */
object NutriTheme {
    val macroColors: MacroColors
        @Composable @ReadOnlyComposable get() = LocalMacroColors.current
}
