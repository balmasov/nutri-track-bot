package com.nutritrack.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** WCAG 2.2 SC 1.4.11: graphics need 3:1 against what they sit on. Here: the surfaces and the bar track. */
class MacroColorsTest {
    @Test
    fun contrastRatioMatchesTheWcagDefinition() {
        assertEquals(21f, contrastRatio(Color.Black, Color.White), 0.01f)
        assertEquals(1f, contrastRatio(Color.White, Color.White), 0.01f)
    }

    @Test
    fun lightMacroColorsPassOnLightSurfaces() = check(LightMacroColors, LightColors)

    @Test
    fun darkMacroColorsPassOnDarkSurfaces() = check(DarkMacroColors, DarkColors)

    @Test
    fun calorieBarAndGoalMarkPassOnTheTrack() {
        for (scheme in listOf(LightColors, DarkColors)) {
            assertTrue(contrastRatio(scheme.primary, scheme.surfaceContainerHighest) >= 3f)
            assertTrue(contrastRatio(scheme.onSurface, scheme.surfaceContainerHighest) >= 3f)
            // The goal mark is drawn with a gap in the surface colour on both sides, so it never touches the fill.
            assertTrue(contrastRatio(scheme.onSurface, scheme.surface) >= 3f)
        }
    }

    private fun check(macros: MacroColors, scheme: ColorScheme) {
        val backgrounds = mapOf(
            "surface" to scheme.surface,
            "surfaceContainerLow" to scheme.surfaceContainerLow,
            "surfaceContainerHighest (bar track)" to scheme.surfaceContainerHighest,
        )
        val colors = mapOf("protein" to macros.protein, "fat" to macros.fat, "carbs" to macros.carbs)
        for ((name, color) in colors) {
            for ((backgroundName, background) in backgrounds) {
                val ratio = contrastRatio(color, background)
                assertTrue(ratio >= 3f, "$name on $backgroundName is $ratio:1, needs 3:1")
            }
        }
    }
}
