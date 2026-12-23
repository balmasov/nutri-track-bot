package com.nutritrack.app.ui.devices

import androidx.compose.runtime.Composable

/**
 * The phone's own screen lock (P2-DESIGN.md §7.2): asked before the scanner that links another phone, so that nobody
 * who picks up an unlocked phone can link theirs. Platform code, kept out of `commonMain` (UI conventions).
 */
interface ScreenLock {
    /** The phone has a PIN, a pattern or a password. State: read again when the user comes back from the settings. */
    val isSet: Boolean

    /** Shows the system's screen; the answer comes to `onAnswer` of [rememberScreenLock]. */
    fun ask()

    /** Opens the system's security settings, where a screen lock can be set. */
    fun openSettings()
}

/**
 * @param title    the heading of the system's screen
 * @param text     the line under it
 * @param onAnswer true: unlocked just now; false: cancelled or refused
 */
@Composable
expect fun rememberScreenLock(title: String, text: String, onAnswer: (Boolean) -> Unit): ScreenLock

/** What the user calls this phone in its settings, or its model: a first suggestion for its name in the list. */
@Composable
expect fun rememberPhoneName(): String

/** Runs [onLeave] when this leaves the screen for good: not when the screen is only rebuilt, as after a rotation. */
@Composable
expect fun OnLeave(onLeave: () -> Unit)
