package com.nutritrack.shared.reminder

import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.diary.profile.ProfileRepository
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

/** One meal's reminder: on or off, and the time it comes around. */
data class MealReminder(val meal: Meal, val enabled: Boolean, val time: LocalTime)

/** [reminders] has one entry per meal, in meal order. */
data class ReminderSettings(val reminders: List<MealReminder>, val skipLogged: Boolean) {
    fun of(meal: Meal): MealReminder = reminders.first { it.meal == meal }
    val anyEnabled: Boolean get() = reminders.any { it.enabled }
}

/**
 * Meal reminders (UX foundation 5.4): off by default, a time per meal, and "skip if I already logged this meal" (on
 * by default). The times are in the diary's time zone, like the diary's days. The platform schedules an inexact
 * alarm at [nextAt] for each enabled meal and, when it goes off, shows the notification only if [shouldNotify] says
 * so. Nothing here nags: no reminder about a gap, no streaks.
 */
class ReminderService(
    private val database: NutriDatabase,
    private val diary: DiaryService,
    private val profiles: ProfileRepository,
    private val clock: Clock,
) {
    private val q get() = database.appQueries

    fun settings(): ReminderSettings {
        val stored = q.mealReminders().executeAsList().associateBy { it.meal }
        val reminders = Meal.entries.map { meal ->
            val row = stored[meal.dbValue]
            if (row == null) {
                MealReminder(meal, enabled = false, time = DEFAULT_TIMES.getValue(meal))
            } else {
                MealReminder(meal, row.enabled != 0L, LocalTime.fromSecondOfDay(row.minute_of_day.toInt() * 60))
            }
        }
        val skipLogged = q.appState().executeAsOneOrNull()?.reminder_skip_logged?.let { it != 0L } ?: true
        return ReminderSettings(reminders, skipLogged)
    }

    fun set(reminder: MealReminder) {
        q.saveMealReminder(
            reminder.meal.dbValue,
            if (reminder.enabled) 1 else 0,
            (reminder.time.hour * 60 + reminder.time.minute).toLong(),
        )
    }

    fun setSkipLogged(skip: Boolean) {
        q.ensureAppState()
        q.setReminderSkipLogged(if (skip) 1 else 0)
    }

    /**
     * The alarm for [meal] went off: show the notification? Not when the reminder was turned off meanwhile, and not
     * when "skip if logged" is on and the meal already has an entry today.
     */
    fun shouldNotify(meal: Meal): Boolean {
        val settings = settings()
        if (!settings.of(meal).enabled) return false
        if (!settings.skipLogged) return true
        return diary.day(diary.today()).none { it.meal == meal }
    }

    /**
     * When [reminder] next comes around after [after]: today at its time in the diary's zone, or tomorrow when that
     * has passed. In a daylight saving gap the time moves forward (02:30 on a night without 02:30 is 03:30).
     *
     * A time that passed less than [grace] ago is still today's when the reminder was not handled since
     * ([handledAt]: shown or skipped): the platform delivers an inexact alarm up to its window after the time, and
     * setting the alarms again inside that window (every change in the diary does) must not move it to tomorrow.
     */
    fun nextAt(
        reminder: MealReminder,
        after: Instant = clock.now(),
        handledAt: Instant? = null,
        grace: Duration = Duration.ZERO,
    ): Instant {
        val zone = profiles.get().zone
        val today = after.toLocalDateTime(zone).date
        val todayAt = LocalDateTime(today, reminder.time).toInstant(zone)
        if (todayAt > after) return todayAt
        if (after < todayAt + grace && (handledAt == null || handledAt < todayAt)) return todayAt
        return LocalDateTime(today.plus(1, DateTimeUnit.DAY), reminder.time).toInstant(zone)
    }

    companion object {
        /** The times offered before the user picks one. */
        val DEFAULT_TIMES: Map<Meal, LocalTime> = mapOf(
            Meal.BREAKFAST to LocalTime(8, 0),
            Meal.LUNCH to LocalTime(13, 0),
            Meal.DINNER to LocalTime(19, 0),
            Meal.SNACK to LocalTime(16, 0),
        )
    }
}
