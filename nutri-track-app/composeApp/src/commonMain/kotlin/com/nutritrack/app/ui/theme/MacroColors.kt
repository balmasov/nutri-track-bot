package com.nutritrack.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * The three custom data colours. Use them only for a macro's own bar or dot, always next to the macro's name;
 * colour is never the only way to tell macros apart. They are not for text.
 */
@Immutable
data class MacroColors(
    val protein: Color,
    val fat: Color,
    val carbs: Color,
)

/*
 * ColorBrewer Dark2 (protein #7570B3, fat #D95F02, carbs #1B9E77). Where the original was below 3:1 against one of
 * our surfaces or the bar track, its tone was moved (same hue and chroma) until it passed; MacroColorsTest keeps
 * that true when the scheme changes.
 */
internal val LightMacroColors = MacroColors(
    protein = Color(0xFF7570B3),
    fat = Color(0xFFD15B00),
    carbs = Color(0xFF00906B),
)

internal val DarkMacroColors = MacroColors(
    protein = Color(0xFF7D78BB),
    fat = Color(0xFFD95F02),
    carbs = Color(0xFF1B9E77),
)

internal val LocalMacroColors = staticCompositionLocalOf { LightMacroColors }

/** WCAG contrast ratio of two opaque colours, 1.0 to 21.0. */
internal fun contrastRatio(a: Color, b: Color): Float {
    val la = a.luminance()
    val lb = b.luminance()
    return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
}
