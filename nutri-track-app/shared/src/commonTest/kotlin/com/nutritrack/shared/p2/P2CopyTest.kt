package com.nutritrack.shared.p2

import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.diary.input.ParsedInput
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.diary.model.NewEntry
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.p2.envelope.AccessLevel
import com.nutritrack.shared.p2.envelope.SyncedItem
import com.nutritrack.shared.p2.identity.MemorySeedVault
import com.nutritrack.shared.support.FakeRelay
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.inMemoryDriver
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * "Copy to my diary" (S5-03 part 3): an entry, a meal, a day or a week of what the other phone shared, written
 * into this phone's diary on any days, added or replacing, with one Undo. Copies are snapshots.
 */
class P2CopyTest {
    private val relay = FakeRelay()
    private val clock = MutableClock(Instant.parse("2026-12-16T17:00:00Z"))

    /** A Wednesday; its week starts on Monday the 14th. */
    private val today = LocalDate(2026, 12, 16)
    private val monday = LocalDate(2026, 12, 14)

    private fun phone(): NutriCore =
        NutriCore(createDatabase(inMemoryDriver()), relay.access(), clock, { TimeZone.of("America/New_York") }, seedVault = MemorySeedVault())

    private class Two(val coach: NutriCore, val student: NutriCore) {
        val coachId: String = coach.p2.identity.state()!!.deviceId
        val studentId: String = student.p2.identity.state()!!.deviceId
    }

    private suspend fun connected(level: AccessLevel = AccessLevel.FULL): Two {
        val coach = phone()
        coach.p2.identity.create("Maria", coachMode = false)
        coach.p2.identity.markPhraseConfirmed()
        coach.p2.identity.setCoachMode(true)
        val invite = assertIs<P2Invites.Created.Done>(coach.p2.invites.create()).invite
        val student = phone()
        val read = assertIs<P2Invites.Read.Ok>(student.p2.invites.read(invite.token.link))
        assertEquals(P2Invites.Accepted.Done, student.p2.invites.accept(read, "Anna", level, recipes = false))
        coach.p2.sync.poll()
        return Two(coach, student)
    }

    private fun NutriCore.food(name: String, meal: Meal, grams: Double, kcal: Double, date: LocalDate) =
        diary.logEntries(listOf(NewEntry(meal, null, null, null, name, grams, Nutrients(kcal, 10.0, 5.0, 20.0), FoodSource.USER.dbValue)), date)

    private fun NutriCore.quick(kcal: Double, meal: Meal, date: LocalDate) =
        diary.logQuickAdd(ParsedInput.QuickAdd(kcal, null, null, null), meal, date)

    private suspend fun exchange(t: Two) {
        t.student.p2.sync.poll()
        t.coach.p2.sync.poll()
        t.student.p2.sync.poll()
    }

    /** The student logs a day: porridge and coffee for breakfast, soup for lunch. */
    private fun NutriCore.aDay(date: LocalDate) {
        food("Porridge", Meal.BREAKFAST, 250.0, 300.0, date)
        this@P2CopyTest.clock.advance(1.minutes)
        quick(40.0, Meal.BREAKFAST, date)
        this@P2CopyTest.clock.advance(1.minutes)
        food("Soup", Meal.LUNCH, 400.0, 350.0, date)
        this@P2CopyTest.clock.advance(1.minutes)
    }

    private fun NutriCore.names(date: LocalDate) = diary.day(date).map { it.description }

    @Test
    fun theCoachCopiesAnEntryAMealAndADayOfItsStudent() = runTest {
        val t = connected()
        t.student.aDay(today)
        exchange(t)
        val copies = t.coach.p2.copies
        val tomorrow = today.plus(1, DateTimeUnit.DAY)

        // One entry, onto two days.
        val soup = assertNotNull(copies.source(t.studentId, ContactRole.STUDENT, P2Copy.What.Entry(today, 2)))
        assertEquals("Soup", soup.onlyName)
        assertEquals(P2Copy.Preview(days = 2, entries = 2, kcalPerDay = 350.0, daysWithEntries = 0, tooMany = false), copies.preview(soup, listOf(today, tomorrow)))
        val written = assertNotNull(copies.copy(soup, listOf(today, tomorrow), replace = false))
        assertEquals(2, written.entries)
        val copy = t.coach.diary.day(today).single()
        assertEquals("Soup", copy.description)
        assertEquals(Meal.LUNCH, copy.meal)
        assertEquals(400.0, copy.grams)
        assertEquals(listOf(350.0, 10.0, 5.0, 20.0), listOf(copy.kcal, copy.protein, copy.fat, copy.carbs))
        assertNull(copy.foodId, "a snapshot: no link to a food")
        assertNull(copy.author, "the coach's own entry")
        assertEquals(written.batchUid, copy.batchUid)
        assertEquals(listOf("Soup"), t.coach.names(tomorrow))

        // A meal: both breakfast entries, the quick add too.
        val breakfast = assertNotNull(copies.source(t.studentId, ContactRole.STUDENT, P2Copy.What.MealOf(today, Meal.BREAKFAST)))
        assertEquals(2, breakfast.entries)
        assertEquals(340.0, breakfast.kcal)
        assertNull(breakfast.onlyName)
        assertNotNull(copies.copy(breakfast, listOf(today), replace = false))
        assertEquals(listOf("Porridge", DiaryService.QUICK_ADD_DESCRIPTION, "Soup"), t.coach.names(today).sorted())
        val quick = t.coach.diary.day(today).single { it.description == DiaryService.QUICK_ADD_DESCRIPTION }
        assertNull(quick.grams)
        assertEquals(40.0, quick.kcal)
        assertNull(quick.protein, "a value the other diary did not have stays unknown")

        // The whole day replaces what the coach has on that day, and one Undo brings it back.
        val day = assertNotNull(copies.source(t.studentId, ContactRole.STUDENT, P2Copy.What.Day(today)))
        assertEquals(3, day.entries)
        assertEquals(1, copies.preview(day, listOf(tomorrow)).daysWithEntries)
        val replaced = assertNotNull(copies.copy(day, listOf(tomorrow), replace = true))
        assertEquals(3, t.coach.diary.day(tomorrow).size)
        assertEquals(690.0, t.coach.diary.day(tomorrow).sumOf { it.kcal ?: 0.0 })
        copies.undo(replaced)
        assertEquals(listOf("Soup"), t.coach.names(tomorrow))

        // Nothing went to the student, and the student's own diary is what it was.
        assertEquals(0, relay.mailbox.count { it.to == t.studentId })
        assertEquals(3, t.student.diary.day(today).size)
    }

    @Test
    fun aCopyIsASnapshot() = runTest {
        val t = connected()
        t.student.aDay(today)
        exchange(t)
        val copies = t.coach.p2.copies
        val day = assertNotNull(copies.source(t.studentId, ContactRole.STUDENT, P2Copy.What.Day(today)))
        assertNotNull(copies.copy(day, listOf(today), replace = false))

        // The student changes and deletes afterwards; the connection ends: the coach's copies stay as they were.
        clock.advance(1.minutes)
        t.student.diary.day(today).forEach { t.student.diary.delete(it.id) }
        exchange(t)
        assertNull(t.coach.p2.days.day(t.studentId, today))
        assertEquals(3, t.coach.diary.day(today).size)
        t.coach.p2.sharing.removeStudent(t.studentId)
        assertEquals(690.0, t.coach.diary.day(today).sumOf { it.kcal ?: 0.0 })
        // And they are ordinary entries: edited and deleted like any other.
        val soup = t.coach.diary.day(today).single { it.description == "Soup" }
        t.coach.diary.delete(soup.id)
        assertEquals(2, t.coach.diary.day(today).size)
    }

    @Test
    fun aWeekLandsOnTheSameWeekdaysOfOtherWeeks() = runTest {
        val t = connected()
        // Monday and Wednesday have entries, the other days of the week none.
        t.student.food("Monday dish", Meal.DINNER, 300.0, 500.0, monday)
        t.student.aDay(today)
        exchange(t)
        val copies = t.coach.p2.copies
        val week = assertNotNull(copies.source(t.studentId, ContactRole.STUDENT, P2Copy.What.Week(monday)))
        assertTrue(week.isWeek)
        assertEquals(4, week.entries)

        val next = monday.plus(7, DateTimeUnit.DAY)
        val later = monday.plus(21, DateTimeUnit.DAY)
        // The coach already has something on next week's Tuesday and Wednesday.
        t.coach.quick(111.0, Meal.SNACK, next.plus(1, DateTimeUnit.DAY))
        t.coach.quick(222.0, Meal.SNACK, next.plus(2, DateTimeUnit.DAY))
        val preview = copies.preview(week, listOf(next, later))
        assertEquals(4, preview.days)
        assertEquals(8, preview.entries)
        assertNull(preview.kcalPerDay, "the days of a week differ")
        assertEquals(1, preview.daysWithEntries, "only next Wednesday gets something and has something")

        val written = assertNotNull(copies.copy(week, listOf(next, later), replace = true))
        assertEquals(listOf(next, next.plus(2, DateTimeUnit.DAY), later, later.plus(2, DateTimeUnit.DAY)), written.dates)
        assertEquals(listOf("Monday dish"), t.coach.names(next))
        assertEquals(3, t.coach.diary.day(next.plus(2, DateTimeUnit.DAY)).size, "Wednesday is replaced")
        assertEquals(listOf(111.0), t.coach.diary.day(next.plus(1, DateTimeUnit.DAY)).map { it.kcal }, "a day the week has nothing for is left alone")
        assertEquals(listOf("Monday dish"), t.coach.names(later))

        // One Undo for both weeks.
        copies.undo(written)
        assertTrue(t.coach.diary.day(next).isEmpty())
        assertEquals(listOf(222.0), t.coach.diary.day(next.plus(2, DateTimeUnit.DAY)).map { it.kcal })
        assertTrue(t.coach.diary.day(later).isEmpty())
    }

    @Test
    fun theStudentCopiesFromTheCoachsDiary() = runTest {
        val t = connected(AccessLevel.PLANS_ONLY)
        t.coach.aDay(today)
        t.coach.p2.sharing.shareWithStudent(t.studentId, AccessLevel.FULL)
        t.student.p2.sync.poll()
        val copies = t.student.p2.copies
        val friday = today.plus(2, DateTimeUnit.DAY)
        t.student.quick(99.0, Meal.SNACK, friday)

        val lunch = assertNotNull(copies.source(t.coachId, ContactRole.COACH, P2Copy.What.MealOf(today, Meal.LUNCH)))
        val added = assertNotNull(copies.copy(lunch, listOf(friday), replace = false))
        assertEquals(listOf(DiaryService.QUICK_ADD_DESCRIPTION, "Soup"), t.student.names(friday).sorted())
        copies.undo(added)
        assertEquals(listOf(99.0), t.student.diary.day(friday).map { it.kcal })

        // What the student shares with the coach is its own diary, the copies in it included, and nothing else.
        assertNull(copies.source(t.coachId, ContactRole.STUDENT, P2Copy.What.Day(today)), "the coach is not this phone's student")
    }

    @Test
    fun nothingToCopy() = runTest {
        val t = connected(AccessLevel.TOTALS)
        t.student.aDay(today)
        exchange(t)
        val copies = t.coach.p2.copies
        // Totals only: the day is there, its foods are not.
        assertNotNull(t.coach.p2.days.day(t.studentId, today))
        assertNull(copies.source(t.studentId, ContactRole.STUDENT, P2Copy.What.Day(today)))
        assertNull(copies.source(t.studentId, ContactRole.STUDENT, P2Copy.What.Week(monday)))
        // A day nothing came for, an entry that is not there, a meal without entries.
        assertNull(copies.source(t.studentId, ContactRole.STUDENT, P2Copy.What.Day(today.minus(DatePeriod(days = 3)))))
        assertNull(copies.source(t.studentId, ContactRole.STUDENT, P2Copy.What.Entry(today, 7)))
        assertNull(copies.source(t.studentId, ContactRole.STUDENT, P2Copy.What.MealOf(today, Meal.DINNER)))
    }

    @Test
    fun tooManyDaysAndNoDaysAreRefused() = runTest {
        val t = connected()
        t.student.aDay(today)
        exchange(t)
        val copies = t.coach.p2.copies
        val day = assertNotNull(copies.source(t.studentId, ContactRole.STUDENT, P2Copy.What.Day(today)))
        val many = (0..DiaryService.MAX_DAYS).map { today.plus(it, DateTimeUnit.DAY) }
        assertTrue(copies.preview(day, many).tooMany)
        assertNull(copies.copy(day, many, replace = false))
        assertNull(copies.copy(day, emptyList(), replace = false))
        assertTrue(t.coach.diary.day(today).isEmpty())
        // Exactly the most that is allowed is written.
        assertEquals(DiaryService.MAX_DAYS * 3, copies.copy(day, many.dropLast(1), replace = false)?.entries)
    }

    @Test
    fun whatAnotherAppSendsIsCleanedBeforeItIsCopied() {
        // A meal this app does not know is not copied; odd numbers become "unknown".
        assertNull(P2Copy.entry(SyncedItem("brunch", "Eggs", 100.0, 150.0)))
        assertNull(P2Copy.entry(SyncedItem("lunch", "   ", 100.0, 150.0)))
        val entry = assertNotNull(P2Copy.entry(SyncedItem("lunch", "  Eggs  ", -5.0, Double.NaN, -1.0, 7.0, null)))
        assertEquals("Eggs", entry.description)
        assertNull(entry.grams)
        assertEquals(Nutrients(null, null, 7.0, null), entry.nutrients)
        assertEquals(200, P2Copy.entry(SyncedItem("lunch", "x".repeat(500)))!!.description.length)
    }
}
