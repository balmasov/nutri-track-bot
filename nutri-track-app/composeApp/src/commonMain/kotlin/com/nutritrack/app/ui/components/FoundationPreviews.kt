package com.nutritrack.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nutritrack.app.ui.theme.NutriTheme

// android.content.res.Configuration.UI_MODE_NIGHT_YES or UI_MODE_TYPE_NORMAL; the constant is not in common code.
private const val UI_MODE_NIGHT = 0x21

/**
 * The four previews every component and screen has: light, dark, Russian, and Russian at 200 % font size
 * (the worst case for length). Put it on a private preview function that wraps its content in [PreviewSurface].
 */
@Preview(name = "1 Light", widthDp = 360)
@Preview(name = "2 Dark", widthDp = 360, uiMode = UI_MODE_NIGHT)
@Preview(name = "3 RU", widthDp = 360, locale = "ru")
@Preview(name = "4 RU, font 200 %", widthDp = 360, locale = "ru", fontScale = 2f)
annotation class FoundationPreviews

/** Theme and a `surface` background for a preview. */
@Composable
fun PreviewSurface(content: @Composable () -> Unit) {
    NutriTheme {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Box(Modifier.padding(16.dp)) { content() }
        }
    }
}
