package com.nutritrack.app.ui.coach

import androidx.compose.runtime.Composable

/**
 * While composed, the window cannot be captured: no screenshots, no screen recording, a blank preview in recent
 * apps. Used on the screens that show the recovery phrase.
 */
@Composable
expect fun SecureWindow()

/**
 * Text fields inside [content] ask the keyboard not to learn what is typed (Android:
 * `IME_FLAG_NO_PERSONALIZED_LEARNING`, the keyboard's incognito mode). Used on the recovery phrase inputs.
 */
@Composable
expect fun NoImeLearning(content: @Composable () -> Unit)
