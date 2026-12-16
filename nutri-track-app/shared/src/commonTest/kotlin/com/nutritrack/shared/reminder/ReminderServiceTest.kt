package com.nutritrack.shared.reminder

import com.nutritrack.shared.diary.input.ParsedInput
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.testCore
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** Meal reminders (UX 5.4): off by default, skip a logged meal, the next time in the diary's zone. */
class ReminderServiceTest {
    // 12:00 in New York (the test device zone) on Wed, Dec 2 2026
    private val clock = MutableClock(Instant.parse("2026-12-02T17:00:00Z"))
    private val core = testCore(clock)
    private val reminders = core.reminders

    @Test
    fun allOffByDefaultAtTheDefaultTimes() {
        val settings = reminders.settings()
        assertFalse(settings.anyEnabled)
        assertTrue(settings.skipLogged)
        assertEquals(LocalTime(13, 0), settings.of(Meal.LUNCH).time)
        assertEquals(Meal.entries, settings.reminders.map { it.meal })
        assertFalse(reminders.shouldNotify(Meal.LUNCH)) // off: never

        reminders.set(MealReminder(Meal.LUNCH, enabled = true, time = LocalTime(12, 45)))
        assertEquals(MealReminder(Meal.LUNCH, true, LocalTime(12, 45)), reminders.settings().of(Meal.LUNCH))
        assertTrue(reminders.settings().anyEnabled)
    }

    @Test
    fun aMealAlreadyLoggedTodayGetsNoReminderUnlessSkippingIsOff() {
        reminders.set(MealReminder(Meal.LUNCH, true, LocalTime(13, 0)))
        reminders.set(MealReminder(Meal.DINNER, true, LocalTime(19, 0)))
        assertTrue(reminders.shouldNotify(Meal.LUNCH))
        core.diary.logQuickAdd(ParsedInput.QuickAdd(500.0, null, null, null), Meal.LUNCH)
        assertFalse(reminders.shouldNotify(Meal.LUNCH))
        assertTrue(reminders.shouldNotify(Meal.DINNER)) // only the meal that has an entry
        reminders.setSkipLogged(false)
        assertTrue(reminders.shouldNotify(Meal.LUNCH))
    }

    @Test
    fun theNextTimeIsTodayOrTomorrowInTheDiarysZone() {
        val lunch = MealReminder(Meal.LUNCH, true, LocalTime(13, 0))
        val breakfast = MealReminder(Meal.BREAKFAST, true, LocalTime(8, 0))
        assertEquals(Instant.parse("2026-12-02T18:00:00Z"), reminders.nextAt(lunch)) // 13:00 New York, today
        assertEquals(Instant.parse("2026-12-03T13:00:00Z"), reminders.nextAt(breakfast)) // 08:00 passed: tomorrow
        core.profiles.setZone("Europe/Moscow") // 20:00 there
        assertEquals(Instant.parse("2026-12-03T10:00:00Z"), reminders.nextAt(lunch))
    }

    @Test
    fun aReminderNotHandledYetStaysDueForItsWindow() {
        // Found on a phone (S3-02): lunch at 22:30, an entry moved at 22:32 set the alarms again, and the reminder,
        // which Android delivers up to 10 minutes late, moved to tomorrow: it never came.
        val lunch = MealReminder(Meal.LUNCH, true, LocalTime(13, 0))
        val window = 10.minutes
        val today = Instant.parse("2026-12-02T18:00:00Z") // 13:00 New York
        val tomorrow = Instant.parse("2026-12-03T18:00:00Z")
        val at1303 = today + 3.minutes
        assertEquals(today, reminders.nextAt(lunch, at1303, handledAt = null, grace = window))
        assertEquals(today, reminders.nextAt(lunch, at1303, handledAt = today - 1.days, grace = window))
        // Handled (shown or skipped) today: tomorrow. After the window: tomorrow. Without a window: as before.
        assertEquals(tomorrow, reminders.nextAt(lunch, at1303, handledAt = today + 1.minutes, grace = window))
        assertEquals(tomorrow, reminders.nextAt(lunch, today + 11.minutes, handledAt = null, grace = window))
        assertEquals(tomorrow, reminders.nextAt(lunch, at1303))
    }

    @Test
    fun aTimeInTheSpringGapMovesForward() {
        core.profiles.setZone("America/New_York")
        // Sun, Mar 8 2026: clocks go from 02:00 to 03:00; 02:30 does not exist that night.
        val night = MealReminder(Meal.SNACK, true, LocalTime(2, 30))
        val saturdayEvening = Instant.parse("2026-03-08T03:00:00Z") // Sat 22:00 EST
        assertEquals(Instant.parse("2026-03-08T07:30:00Z"), reminders.nextAt(night, saturdayEvening)) // 03:30 EDT
    }
}
