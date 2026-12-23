package com.nutritrack.app.ui.devices

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState

/** iOS comes later (LocalAuthentication): until then there is no lock, so the scanner that links a phone stays shut. */
@Composable
actual fun rememberScreenLock(title: String, text: String, onAnswer: (Boolean) -> Unit): ScreenLock = object : ScreenLock {
    override val isSet: Boolean = false
    override fun ask() = Unit
    override fun openSettings() = Unit
}

@Composable
actual fun rememberPhoneName(): String = "iPhone"

/** iOS does not rebuild a screen on a rotation. */
@Composable
actual fun OnLeave(onLeave: () -> Unit) {
    val leave by rememberUpdatedState(onLeave)
    DisposableEffect(Unit) { onDispose { leave() } }
}
