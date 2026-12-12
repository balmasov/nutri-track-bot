package com.nutritrack.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.inter_variable
import org.jetbrains.compose.resources.Font

/*
 * Inter (bundled, SIL Open Font License, see docs/licenses/Inter-OFL.txt): Latin and Cyrillic, tabular figures,
 * the same metrics on every device and later on iOS. One variable file serves all weights.
 *
 * Which styles to use (UX foundation 4.2), about nine of the fifteen:
 *   headlineMedium  the day's calorie number (with .tabular)
 *   titleLarge      screen titles
 *   titleMedium     meal headers, card titles
 *   bodyLarge       entry names, list rows
 *   bodyMedium      amounts, kcal in rows, macro lines (with .tabular)
 *   bodySmall       source labels, hints
 *   labelLarge      chips, buttons, unit labels
 */

@Composable
internal fun interFontFamily(): FontFamily = FontFamily(
    Font(Res.font.inter_variable, FontWeight.Normal),
    Font(Res.font.inter_variable, FontWeight.Medium),
    Font(Res.font.inter_variable, FontWeight.SemiBold),
    Font(Res.font.inter_variable, FontWeight.Bold),
)

/** The Material 3 type scale (default sizes and line heights) set in Inter. */
@Composable
internal fun nutriTypography(): Typography {
    val inter = interFontFamily()
    val base = Typography()
    return Typography(
        displayLarge = base.displayLarge.copy(fontFamily = inter),
        displayMedium = base.displayMedium.copy(fontFamily = inter),
        displaySmall = base.displaySmall.copy(fontFamily = inter),
        headlineLarge = base.headlineLarge.copy(fontFamily = inter),
        headlineMedium = base.headlineMedium.copy(fontFamily = inter),
        headlineSmall = base.headlineSmall.copy(fontFamily = inter),
        titleLarge = base.titleLarge.copy(fontFamily = inter),
        titleMedium = base.titleMedium.copy(fontFamily = inter),
        titleSmall = base.titleSmall.copy(fontFamily = inter),
        bodyLarge = base.bodyLarge.copy(fontFamily = inter),
        bodyMedium = base.bodyMedium.copy(fontFamily = inter),
        bodySmall = base.bodySmall.copy(fontFamily = inter),
        labelLarge = base.labelLarge.copy(fontFamily = inter),
        labelMedium = base.labelMedium.copy(fontFamily = inter),
        labelSmall = base.labelSmall.copy(fontFamily = inter),
    )
}

/**
 * The same style with tabular (fixed-width) figures. Use it for every number that sits in a column or changes
 * in place: amounts, kcal, macros, totals. Right-align such columns.
 */
val TextStyle.tabular: TextStyle
    get() = copy(fontFeatureSettings = "tnum")
