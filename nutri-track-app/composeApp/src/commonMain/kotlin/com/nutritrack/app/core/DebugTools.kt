package com.nutritrack.app.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Settings for testing the app, in a debug build only: the platform passes them to [AppCore] in a debug build and
 * null in a release one, so a release build has no way to switch them on.
 *
 * [padTexts]: every text in brackets and at a translation's length ([com.nutritrack.app.ui.text.PseudoLength]), to
 * check layouts for long languages without switching the language. [store] keeps the choice across restarts.
 */
class DebugTools(padTexts: Boolean = false, private val store: (padTexts: Boolean) -> Unit = {}) {
    private val _padTexts = MutableStateFlow(padTexts)
    val padTexts: StateFlow<Boolean> = _padTexts.asStateFlow()

    fun setPadTexts(on: Boolean) {
        _padTexts.value = on
        store(on)
    }
}
