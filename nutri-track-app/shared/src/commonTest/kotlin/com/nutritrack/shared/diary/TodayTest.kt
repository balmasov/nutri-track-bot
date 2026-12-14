package com.nutritrack.shared.diary

import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.inMemoryDriver
import com.nutritrack.shared.support.testCore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** "Today" of the diary when the day changes while the app is open, and when the time zone changes. */
@OptIn(ExperimentalCoroutinesApi::class)
class TodayTest {
    private val dec2 = LocalDate(2026, 12, 2)
    private val dec3 = LocalDate(2026, 12, 3)

    @Test
    fun theNextDayStartsAtLocalMidnight() {
        val clock = MutableClock(Instant.parse("2026-12-03T04:59:30Z")) // 23:59:30 in New York
        val core = testCore(clock)
        assertEquals(dec2, core.diary.today())
        assertEquals(30.seconds, core.diary.untilNextDay())
        clock.advance(30.seconds) // midnight
        assertEquals(dec3, core.diary.today())
        assertEquals(24.hours, core.diary.untilNextDay())
    }

    @Test
    fun aTimeZoneChangeMovesTodayAndTheNextMidnight() {
        var deviceZone = TimeZone.of("America/New_York")
        val clock = MutableClock(Instant.parse("2026-12-03T04:30:00Z")) // 23:30 in New York, 07:30 in Moscow
        val core = NutriCore(createDatabase(inMemoryDriver()), null, clock, { deviceZone })
        assertEquals(dec2, core.diary.today())
        assertEquals(30.minutes, core.diary.untilNextDay())

        deviceZone = TimeZone.of("Europe/Moscow") // the phone travelled
        assertEquals(dec3, core.diary.today())
        assertEquals(16.hours + 30.minutes, core.diary.untilNextDay())

        core.profiles.setZone("America/Los_Angeles") // the user's own zone wins over the device's
        assertEquals(dec2, core.diary.today()) // 20:30 on Dec 2
        assertEquals(3.hours + 30.minutes, core.diary.untilNextDay())
    }

    @Test
    fun aDaylightSavingDayIsShorter() {
        // 2026-03-08: clocks in New York go from 02:00 to 03:00.
        val core = testCore(MutableClock(Instant.parse("2026-03-08T05:00:00Z"))) // 00:00 EST
        assertEquals(23.hours, core.diary.untilNextDay())
    }

    @Test
    fun todayIsSentAgainAtLocalMidnightWhileItIsWatched() = runTest {
        val start = Instant.parse("2026-12-03T04:59:00Z") // 23:59 in New York
        val clock = schedulerClock(start)
        val core = NutriCore(createDatabase(inMemoryDriver()), null, clock, { TimeZone.of("America/New_York") })
        val seen = mutableListOf<LocalDate>()
        val watching = launch { core.diary.todays().collect { seen.add(it) } }
        runCurrent()
        assertEquals(listOf(dec2), seen)
        advanceTimeBy(59.seconds)
        runCurrent()
        assertEquals(listOf(dec2), seen) // 23:59:59
        advanceTimeBy(1.seconds)
        runCurrent()
        assertEquals(listOf(dec2, dec3), seen) // midnight
        advanceTimeBy(24.hours)
        runCurrent()
        assertEquals(listOf(dec2, dec3, LocalDate(2026, 12, 4)), seen)
        watching.cancel()
    }

    /** A clock that moves with the test's virtual time. */
    private fun TestScope.schedulerClock(start: Instant) = object : Clock {
        override fun now(): Instant = start + currentTime.milliseconds
    }
}
