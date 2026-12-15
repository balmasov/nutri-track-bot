package com.nutritrack.app.ui.reminders

import androidx.compose.runtime.Composable

/** iOS comes later: reminders are not scheduled there yet (`ReminderAlarms.None`), so nothing is asked. */
@Composable
actual fun rememberNotificationAccess(): NotificationAccess = object : NotificationAccess {
    override val enabled: Boolean = true
    override fun request() = Unit
    override fun openSettings() = Unit
}
