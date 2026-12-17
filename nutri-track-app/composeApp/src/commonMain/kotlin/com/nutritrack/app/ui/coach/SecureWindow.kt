package com.nutritrack.app.ui.coach

import androidx.compose.runtime.Composable

/**
 * While composed, the window cannot be captured: no screenshots, no screen recording, a blank preview in recent
 * apps. Used on the screens that show the recovery phrase.
 */
@Composable
expect fun SecureWindow()
