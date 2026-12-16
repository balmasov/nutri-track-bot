package com.nutritrack.app.reminders

import android.app.AlarmManager
import android.content.Context
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.DriverFactory
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.reminder.MealReminder
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Instant

/** The Android alarms of meal reminders: one inexact alarm per enabled meal, at its next time, none when off. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class AndroidReminderAlarmsTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private var now = Instant.parse("2026-12-02T17:00:00Z") // 12:00 in New York
    private val clock = object : Clock {
        override fun now() = now
    }
    private val core = NutriCore(
        createDatabase(DriverFactory(context).createDriver()),
        clock = clock,
        deviceZone = { TimeZone.of("America/New_York") },
    )
    private val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))
    private val sync = AndroidReminderAlarms(context, core)

    @Test
    fun anEnabledMealGetsAWindowAlarmAtItsNextTimeAndADisabledOneNone() {
        sync.sync()
        assertEquals(0, alarms.scheduledAlarms.size) // all off by default

        core.reminders.set(MealReminder(Meal.LUNCH, true, LocalTime(13, 0)))
        core.reminders.set(MealReminder(Meal.BREAKFAST, true, LocalTime(8, 0)))
        sync.sync()
        val scheduled = alarms.scheduledAlarms.sortedBy { it.triggerAtTime }
        assertEquals(2, scheduled.size)
        assertEquals(Instant.parse("2026-12-02T18:00:00Z").toEpochMilliseconds(), scheduled[0].triggerAtTime) // lunch today
        assertEquals(AndroidReminderAlarms.WINDOW_MS, scheduled[0].windowLengthMs)
        assertEquals(AlarmManager.RTC_WAKEUP, scheduled[0].type)
        assertEquals(Instant.parse("2026-12-03T13:00:00Z").toEpochMilliseconds(), scheduled[1].triggerAtTime) // breakfast tomorrow

        core.reminders.set(MealReminder(Meal.LUNCH, false, LocalTime(13, 0)))
        sync.sync()
        assertEquals(1, alarms.scheduledAlarms.size)
        assertNull(alarms.scheduledAlarms.firstOrNull { it.triggerAtTime == scheduled[0].triggerAtTime })
    }

    @Test
    fun settingTheAlarmsAgainInTheWindowKeepsAReminderThatHasNotComeYet() {
        core.reminders.set(MealReminder(Meal.LUNCH, true, LocalTime(13, 0)))
        val lunchToday = Instant.parse("2026-12-02T18:00:00Z")
        val lunchTomorrow = Instant.parse("2026-12-03T18:00:00Z")
        sync.sync()
        assertEquals(listOf(lunchToday.toEpochMilliseconds()), alarms.scheduledAlarms.map { it.triggerAtTime })

        // 13:03, the alarm not delivered yet; an entry is logged, which sets the alarms again.
        now = Instant.parse("2026-12-02T18:03:00Z")
        sync.sync()
        assertEquals(listOf(lunchToday.toEpochMilliseconds()), alarms.scheduledAlarms.map { it.triggerAtTime })

        // The reminder comes: the receiver marks it handled, then the next one is tomorrow.
        AndroidReminderAlarms.markHandled(context, Meal.LUNCH, now)
        sync.sync()
        assertEquals(listOf(lunchTomorrow.toEpochMilliseconds()), alarms.scheduledAlarms.map { it.triggerAtTime })
    }
}
