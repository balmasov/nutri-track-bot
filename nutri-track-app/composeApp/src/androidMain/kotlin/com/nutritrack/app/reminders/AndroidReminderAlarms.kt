package com.nutritrack.app.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.nutritrack.app.core.ReminderAlarms
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.diary.model.Meal
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

/**
 * One inexact alarm per enabled meal (UX foundation 5.4): `setWindow` with a [WINDOW_MS] window from the chosen time,
 * which needs no exact-alarm permission. That is why the screen says "around 13:00". A disabled meal's alarm is
 * cancelled. [ReminderReceiver] sets them again after a reboot, an app update and a time or zone change, and after
 * each reminder, which it first marks handled ([markHandled]): until then a reminder whose time has just passed keeps
 * its alarm when the alarms are set again (after every change in the diary), instead of moving to tomorrow.
 */
class AndroidReminderAlarms(private val context: Context, private val core: NutriCore) : ReminderAlarms {
    override fun sync() {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        for (reminder in core.reminders.settings().reminders) {
            val pending = pendingIntent(context, reminder.meal)
            alarms.cancel(pending)
            if (reminder.enabled) {
                val at = core.reminders.nextAt(
                    reminder,
                    handledAt = handledAt(context, reminder.meal),
                    grace = WINDOW_MS.milliseconds,
                ).toEpochMilliseconds()
                // A time in the past (a reminder still in its window) goes off right away.
                alarms.setWindow(AlarmManager.RTC_WAKEUP, at, WINDOW_MS, pending)
            }
        }
    }

    companion object {
        /** Android 14 widens a shorter window to 10 minutes anyway. */
        const val WINDOW_MS = 10 * 60 * 1000L

        private const val PREFS = "meal_reminders"

        /** [ReminderReceiver] handled the reminder of [meal] (shown or skipped): the next one is tomorrow's. */
        fun markHandled(context: Context, meal: Meal, at: Instant) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putLong(meal.dbValue, at.toEpochMilliseconds()).apply()
        }

        private fun handledAt(context: Context, meal: Meal): Instant? =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(meal.dbValue, -1L)
                .takeIf { it >= 0 }?.let(Instant::fromEpochMilliseconds)

        internal fun pendingIntent(context: Context, meal: Meal): PendingIntent {
            val intent = Intent(context, ReminderReceiver::class.java)
                .setAction(ReminderReceiver.ACTION_REMIND)
                .putExtra(ReminderReceiver.EXTRA_MEAL, meal.dbValue)
            return PendingIntent.getBroadcast(
                context, meal.ordinal, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
    }
}
