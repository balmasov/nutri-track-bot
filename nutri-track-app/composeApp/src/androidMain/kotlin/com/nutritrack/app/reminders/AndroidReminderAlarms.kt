package com.nutritrack.app.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.nutritrack.app.core.ReminderAlarms
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.diary.model.Meal

/**
 * One inexact alarm per enabled meal (UX foundation 5.4): `setWindow` with a [WINDOW_MS] window from the chosen time,
 * which needs no exact-alarm permission. That is why the screen says "around 13:00". A disabled meal's alarm is
 * cancelled. [ReminderReceiver] sets them again after a reboot, an app update and a time or zone change, and after
 * each reminder.
 */
class AndroidReminderAlarms(private val context: Context, private val core: NutriCore) : ReminderAlarms {
    override fun sync() {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        for (reminder in core.reminders.settings().reminders) {
            val pending = pendingIntent(context, reminder.meal)
            alarms.cancel(pending)
            if (reminder.enabled) {
                val at = core.reminders.nextAt(reminder).toEpochMilliseconds()
                alarms.setWindow(AlarmManager.RTC_WAKEUP, at, WINDOW_MS, pending)
            }
        }
    }

    companion object {
        /** Android 14 widens a shorter window to 10 minutes anyway. */
        const val WINDOW_MS = 10 * 60 * 1000L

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
