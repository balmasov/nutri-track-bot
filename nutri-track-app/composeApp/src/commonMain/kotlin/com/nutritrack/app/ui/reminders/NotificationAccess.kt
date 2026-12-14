package com.nutritrack.app.ui.reminders

import androidx.compose.runtime.Composable

/**
 * Whether the app may show notifications, read again when the app comes back to the front. Android 13 and later
 * ask for it; the app asks when the user turns on a reminder (UX foundation 5.5), never at start.
 */
interface NotificationAccess {
    val enabled: Boolean

    /** Asks for the permission where the system still shows its dialog; otherwise does nothing. */
    fun request()

    /** The app's notification settings in the system. */
    fun openSettings()
}

@Composable
expect fun rememberNotificationAccess(): NotificationAccess
