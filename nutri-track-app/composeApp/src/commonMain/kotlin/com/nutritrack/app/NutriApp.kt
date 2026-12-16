package com.nutritrack.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.nutritrack.app.core.AppCore
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.core.LocalNutriCore
import com.nutritrack.app.ui.backup.AutomaticBackupEffect
import com.nutritrack.app.ui.crash.CrashOffer
import com.nutritrack.app.ui.navigation.NutriAppShell
import com.nutritrack.app.ui.onboarding.FirstRunGate
import com.nutritrack.app.ui.text.PseudoLength
import com.nutritrack.app.ui.theme.AppearanceSettings
import com.nutritrack.app.ui.theme.NutriTheme

/**
 * The whole app. Platform entry points (Android `MainActivity`, later iOS) call only this.
 *
 * [core] is the app's one domain instance (created once per process by the platform). The theme mode and wallpaper
 * colours come from Settings ([AppCore.appearance]); [appearance] overrides them (previews, tests). [coachMode]
 * adds the Students destination.
 */
@Composable
fun NutriApp(
    core: AppCore,
    appearance: AppearanceSettings? = null,
    coachMode: Boolean = false,
) {
    val stored by core.appearance.collectAsState()
    val padTexts = core.debugTools?.padTexts?.collectAsState()?.value ?: false
    // Set before the texts below are read, so the first frame already has them padded.
    if (PseudoLength.enabled != padTexts) PseudoLength.enabled = padTexts
    CompositionLocalProvider(LocalAppCore provides core, LocalNutriCore provides core.core) {
        AutomaticBackupEffect(core.backup)
        NutriTheme(appearance ?: stored ?: AppearanceSettings()) {
            FirstRunGate(core.firstRun, core.backup) { NutriAppShell(coachMode = coachMode) }
            CrashOffer(core)
        }
    }
}
