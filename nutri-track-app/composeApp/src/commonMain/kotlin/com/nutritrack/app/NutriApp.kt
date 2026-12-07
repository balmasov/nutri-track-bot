package com.nutritrack.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.nutritrack.app.core.AppCore
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.core.LocalNutriCore
import com.nutritrack.app.ui.backup.AutomaticBackupEffect
import com.nutritrack.app.ui.navigation.NutriAppShell
import com.nutritrack.app.ui.onboarding.FirstRunGate
import com.nutritrack.app.ui.theme.AppearanceSettings
import com.nutritrack.app.ui.theme.NutriTheme

/**
 * The whole app. Platform entry points (Android `MainActivity`, later iOS) call only this.
 *
 * [core] is the app's one domain instance (created once per process by the platform). [appearance] (theme mode,
 * wallpaper colours) and [coachMode] (adds the Students destination) come from the user's settings once the
 * Settings screen stores them; until then the defaults apply.
 */
@Composable
fun NutriApp(
    core: AppCore,
    appearance: AppearanceSettings = AppearanceSettings(),
    coachMode: Boolean = false,
) {
    CompositionLocalProvider(LocalAppCore provides core, LocalNutriCore provides core.core) {
        AutomaticBackupEffect(core.backup)
        NutriTheme(appearance) {
            FirstRunGate(core.firstRun, core.backup) { NutriAppShell(coachMode = coachMode) }
        }
    }
}
