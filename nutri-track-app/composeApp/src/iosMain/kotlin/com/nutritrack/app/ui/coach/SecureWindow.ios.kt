package com.nutritrack.app.ui.coach

import androidx.compose.runtime.Composable

/** iOS comes later: there is no window flag; hiding the phrase on capture needs a secure text field overlay. */
@Composable
actual fun SecureWindow() = Unit

/** iOS: the phrase fields already use the secure (password) keyboard, which does not learn. */
@Composable
actual fun NoImeLearning(content: @Composable () -> Unit) = content()
