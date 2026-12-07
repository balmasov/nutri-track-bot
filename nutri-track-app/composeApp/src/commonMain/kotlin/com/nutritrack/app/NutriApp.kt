package com.nutritrack.app

import androidx.compose.runtime.Composable
import com.nutritrack.app.ui.navigation.NutriAppShell
import com.nutritrack.app.ui.theme.AppearanceSettings
import com.nutritrack.app.ui.theme.NutriTheme

/**
 * The whole app. Platform entry points (Android `MainActivity`, later iOS) call only this.
 *
 * [appearance] (theme mode, wallpaper colours) and [coachMode] (adds the Students destination) come from the
 * user's settings once the Settings screen stores them; until then the defaults apply.
 */
@Composable
fun NutriApp(
    appearance: AppearanceSettings = AppearanceSettings(),
    coachMode: Boolean = false,
) {
    NutriTheme(appearance) { NutriAppShell(coachMode = coachMode) }
}
