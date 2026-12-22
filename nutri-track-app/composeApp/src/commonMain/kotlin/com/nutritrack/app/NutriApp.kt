package com.nutritrack.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.delay
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.LaunchedEffect

/**
 * The whole app. Platform entry points (Android `MainActivity`, later iOS) call only this.
 *
 * [core] is the app's one domain instance (created once per process by the platform). The theme mode and wallpaper
 * colours come from Settings ([AppCore.appearance]); [appearance] overrides them (previews, tests). The Students
 * destination shows with coach mode on ([AppCore.p2]); [coachMode] forces it (previews, tests). Each time the app
 * comes to the foreground it asks the relay for new messages, if coach features or a coach connection are on.
 */
@Composable
fun NutriApp(
    core: AppCore,
    appearance: AppearanceSettings? = null,
    coachMode: Boolean = false,
) {
    val stored by core.appearance.collectAsState()
    val p2 by core.p2.collectAsState()
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, core) {
        // Coming forward: what arrived meanwhile. Going to the background: what was just logged goes to the coach now,
        // not at the next periodic poll.
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START || event == Lifecycle.Event.ON_STOP) core.pollRelay()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    // While in the foreground, every 15 minutes as well (P2-DESIGN.md §5); the poll itself does nothing when P2 is off.
    LaunchedEffect(owner, core) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(FOREGROUND_POLL)
                core.pollRelay()
            }
        }
    }
    val padTexts = core.debugTools?.padTexts?.collectAsState()?.value ?: false
    // Set before the texts below are read, so the first frame already has them padded.
    if (PseudoLength.enabled != padTexts) PseudoLength.enabled = padTexts
    CompositionLocalProvider(LocalAppCore provides core, LocalNutriCore provides core.core) {
        AutomaticBackupEffect(core.backup)
        NutriTheme(appearance ?: stored ?: AppearanceSettings()) {
            FirstRunGate(core.firstRun, core.backup) { NutriAppShell(coachMode = coachMode || p2.coachActive) }
            CrashOffer(core)
        }
    }
}

/** How often the app asks the relay while it is in the foreground (P2-DESIGN.md §5). */
private val FOREGROUND_POLL = 15.minutes
