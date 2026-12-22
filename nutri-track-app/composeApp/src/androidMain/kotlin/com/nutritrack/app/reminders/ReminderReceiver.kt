package com.nutritrack.app.reminders

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.nutritrack.app.compose.R
import com.nutritrack.app.packs.AppCoreOwner
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.reminder_channel
import com.nutritrack.app.resources.reminder_question_breakfast
import com.nutritrack.app.resources.reminder_question_dinner
import com.nutritrack.app.resources.reminder_question_lunch
import com.nutritrack.app.resources.reminder_question_snack
import com.nutritrack.app.ui.theme.LightColors
import com.nutritrack.shared.diary.model.Meal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString

/**
 * A meal reminder went off ([ACTION_REMIND]): shows "Lunch?" unless the reminder was turned off or the meal is
 * already logged (`ReminderService.shouldNotify`), then sets the next alarms. After a reboot, an app update or a time
 * or zone change it only sets the alarms again. The notification opens the app; it has no other text and no actions.
 */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val owner = context.applicationContext as? AppCoreOwner ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val core = owner.appCore.core
                if (intent.action == ACTION_REMIND) {
                    val meal = Meal.entries.firstOrNull { it.dbValue == intent.getStringExtra(EXTRA_MEAL) }
                    if (meal != null) {
                        AndroidReminderAlarms.markHandled(context, meal, core.clock.now())
                        if (core.reminders.shouldNotify(meal)) show(context, meal)
                    }
                }
                AndroidReminderAlarms(context, core).sync()
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun show(context: Context, meal: Meal) {
        val notifications = NotificationManagerCompat.from(context)
        if (!notifications.areNotificationsEnabled()) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(Res.string.reminder_channel), NotificationManager.IMPORTANCE_DEFAULT),
        )
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val question = getString(
            when (meal) {
                Meal.BREAKFAST -> Res.string.reminder_question_breakfast
                Meal.LUNCH -> Res.string.reminder_question_lunch
                Meal.DINNER -> Res.string.reminder_question_dinner
                Meal.SNACK -> Res.string.reminder_question_snack
            },
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(LightColors.primary.toArgb())
            .setContentTitle(question)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            notifications.notify(NOTIFICATION_BASE + meal.ordinal, notification)
        } catch (_: SecurityException) {
            // The permission was taken back between the check and now: no reminder, nothing else to do.
        }
    }

    companion object {
        const val ACTION_REMIND = "com.nutritrack.app.action.REMIND"
        const val EXTRA_MEAL = "meal"
        const val CHANNEL_ID = "meal_reminders"
        private const val NOTIFICATION_BASE = 1000
    }
}
