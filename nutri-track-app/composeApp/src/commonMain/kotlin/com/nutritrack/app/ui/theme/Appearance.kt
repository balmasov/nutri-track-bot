package com.nutritrack.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable

/** The user's theme choice in Settings. [SYSTEM] follows the phone's dark mode. */
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK;

    fun isDark(systemDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemDark
        LIGHT -> false
        DARK -> true
    }
}

/**
 * Appearance settings the theme reads. The default is the static brand scheme following the system's dark mode;
 * the Settings screen stores the user's choice and passes it to `NutriApp`.
 *
 * [dynamicColor] takes the colours from the wallpaper where the platform has that (Android 12 and later) and is
 * ignored elsewhere. It is off by default so data colours stay predictable (UX foundation 4.1). The macro colours
 * stay the same with it; their 3:1 contrast is tested against the static schemes only.
 */
data class AppearanceSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
)

/** The wallpaper-based scheme, or null where the platform has none (iOS, Android before 12). */
@Composable
internal expect fun platformDynamicColorScheme(darkTheme: Boolean): ColorScheme?
