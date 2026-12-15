package com.nutritrack.app.core

/**
 * Schedules the platform's alarms for the enabled meal reminders (`NutriCore.reminders`), replacing the ones set
 * before. Called from a background thread after every change of the reminders, the diary's zone or the data.
 * Android: inexact `AlarmManager` alarms, set again after a reboot (`reminders/AndroidReminderAlarms`).
 */
fun interface ReminderAlarms {
    fun sync()

    companion object {
        /** A platform without reminders yet (iOS). */
        val None = ReminderAlarms {}
    }
}
