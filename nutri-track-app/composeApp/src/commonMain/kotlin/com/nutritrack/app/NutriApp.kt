package com.nutritrack.app

import androidx.compose.runtime.Composable
import com.nutritrack.app.ui.navigation.NutriAppShell
import com.nutritrack.app.ui.theme.NutriTheme

/** The whole app. Platform entry points (Android `MainActivity`, later iOS) call only this. */
@Composable
fun NutriApp() {
    NutriTheme { NutriAppShell() }
}
