package com.nutritrack.shared.p2

import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.diary.input.ParsedInput
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.p2.envelope.AccessLevel
import com.nutritrack.shared.p2.envelope.SyncedDay
import com.nutritrack.shared.p2.envelope.SyncedItem
import com.nutritrack.shared.p2.identity.MemorySeedVault
import com.nutritrack.shared.support.FakeRelay
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.inMemoryDriver
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/** `day_sync` (§4, UX 3.8–3.9): what the coach's phone gets at each level, and only what changed. */
class P2DaysTest {
    private val relay = FakeRelay()
    private val clock = MutableClock(Instant.parse("2026-12-16T17:00:00Z"))
    private val today = LocalDate(2026, 12, 16)

    private fun phone(): NutriCore =
        NutriCore(createDatabase(inMemoryDriver()), relay.access(), clock, { TimeZone.of("America/New_York") }, seedVault = MemorySeedVault())

    private suspend fun connected(level: AccessLevel): Triple<NutriCore, NutriCore, String> {
        val coach = phone()
        coach.p2.identity.create("Maria", coachMode = false)
        coach.p2.identity.markPhraseConfirmed()
        coach.p2.identity.setCoachMode(true)
        val invite = assertIs<P2Invites.Created.Done>(coach.p2.invites.create()).invite
        val student = phone()
        val read = assertIs<P2Invites.Read.Ok>(student.p2.invites.read(invite.token.link))
        assertEquals(P2Invites.Accepted.Done, student.p2.invites.accept(read, "Anna", level, recipes = false))
        coach.p2.sync.poll()
        return Triple(coach, student, student.p2.identity.state()!!.deviceId)
    }

    private fun NutriCore.eat(kcal: Double, date: LocalDate = today) =
        diary.logQuickAdd(ParsedInput.QuickAdd(kcal, 20.0, 10.0, 30.0), Meal.LUNCH, date)

    private suspend fun exchange(student: NutriCore, coach: NutriCore) {
        student.p2.sync.poll()
        coach.p2.sync.poll()
    }

    private fun messagesTo(deviceId: String) = relay.mailbox.count { it.to == deviceId }

    @Test
    fun totalsSendTheDayWithoutFoodsAndOnlyWhatChanged() = runTest {
        val (coach, student, anna) = connected(AccessLevel.TOTALS)
        student.eat(450.0)
        student.eat(300.0, today.minus(DatePeriod(days = 1)))
        exchange(student, coach)

        val day = assertNotNull(coach.p2.days.day(anna, today))
        assertEquals(450.0, day.kcal)
        assertEquals(1, day.entries)
        assertNull(day.items, "totals carry no list of foods")
        assertEquals(2, coach.p2.days.days(anna).size)
        assertEquals(today, coach.p2.days.lastDayWithEntries(anna))

        // Nothing changed: nothing is sent.
        val coachId = coach.p2.identity.state()!!.deviceId
        val before = relay.mailbox.size
        student.p2.sync.poll()
        assertEquals(before, relay.mailbox.size)

        // One more entry today: one message, and yesterday is not touched.
        val yesterdaySent = coach.p2.days.days(anna).single { it.local_date == today.minus(DatePeriod(days = 1)).toString() }.sent_at
        clock.advance(kotlin.time.Duration.parse("1h"))
        student.eat(100.0)
        student.p2.sync.poll()
        assertEquals(1, messagesTo(coachId))
        coach.p2.sync.poll()
        assertEquals(550.0, coach.p2.days.day(anna, today)!!.kcal)
        assertEquals(yesterdaySent, coach.p2.days.days(anna).single { it.local_date == today.minus(DatePeriod(days = 1)).toString() }.sent_at)
    }

    @Test
    fun theFullDiaryCarriesTheFoodsAndADeletedDayIsDeletedOnTheCoachsPhone() = runTest {
        val (coach, student, anna) = connected(AccessLevel.FULL)
        student.eat(450.0)
        exchange(student, coach)
        val items = assertNotNull(coach.p2.days.day(anna, today)?.items)
        assertEquals(1, items.size)
        assertEquals(450.0, items.single().kcal)
        assertEquals("lunch", items.single().meal)

        student.diary.delete(student.diary.day(today).single().id)
        exchange(student, coach)
        assertNull(coach.p2.days.day(anna, today))
    }

    @Test
    fun plansOnlySendsNoDays() = runTest {
        val (coach, student, anna) = connected(AccessLevel.PLANS_ONLY)
        student.eat(450.0)
        val coachId = coach.p2.identity.state()!!.deviceId
        student.p2.sync.poll()
        assertEquals(0, messagesTo(coachId))
        coach.p2.sync.poll()
        assertTrue(coach.p2.days.days(anna).isEmpty())
    }

    @Test
    fun anAccessChangeSendsEverythingAgainAtTheNewLevel() = runTest {
        val (coach, student, anna) = connected(AccessLevel.FULL)
        student.eat(450.0)
        exchange(student, coach)
        assertNotNull(coach.p2.days.day(anna, today)?.items)

        student.p2.sharing.changeAccess(AccessLevel.TOTALS, recipes = false)
        coach.p2.sync.poll()
        val day = assertNotNull(coach.p2.days.day(anna, today))
        assertNull(day.items)
        assertEquals(450.0, day.kcal)

        student.p2.sharing.stopSharing()
        coach.p2.sync.poll()
        assertTrue(coach.p2.days.days(anna).isEmpty())

        // Share again: the days come back in full.
        student.p2.sharing.changeAccess(AccessLevel.FULL, recipes = false)
        coach.p2.sync.poll()
        assertNotNull(coach.p2.days.day(anna, today)?.items)
    }

    @Test
    fun theCoachKeepsNoMoreThanTheAgreedLevel() = runTest {
        val (coach, student, anna) = connected(AccessLevel.TOTALS)
        // A student phone that claims more than was agreed (a bug or an old message) still gives the coach totals only.
        val coachRow = student.p2.sharing.coach()!!
        student.database.p2Queries.setContactLevel("full", 0, "active", coachRow.stateAt, coachRow.stateSent, coachRow.deviceId, "coach")
        student.eat(450.0)
        exchange(student, coach)
        val day = assertNotNull(coach.p2.days.day(anna, today))
        assertNull(day.items)
    }

    @Test
    fun onlyTheLast30DaysGo() = runTest {
        val (coach, student, anna) = connected(AccessLevel.TOTALS)
        student.eat(100.0, today.minus(DatePeriod(days = 29)))
        student.eat(200.0, today.minus(DatePeriod(days = 30)))
        exchange(student, coach)
        assertEquals(listOf(today.minus(DatePeriod(days = 29)).toString()), coach.p2.days.days(anna).map { it.local_date })
    }

    @Test
    fun bigDiariesGoInSeveralParts() {
        val item = SyncedItem(meal = "lunch", name = "x".repeat(180), grams = 100.0, kcal = 100.0)
        val days = (0 until 30).map { SyncedDay(date = today.minus(DatePeriod(days = it)).toString(), entries = 60, items = List(60) { item }) }
        val parts = P2Days.split(days)
        assertTrue(parts.size > 1)
        assertEquals(days, parts.flatten())
        val json = com.nutritrack.shared.p2.envelope.Envelopes.JSON
        for (part in parts) {
            assertTrue(part.sumOf { json.encodeToString(SyncedDay.serializer(), it).length } <= P2Days.PART_BYTES)
        }
        assertEquals(listOf(emptyList()), P2Days.split(emptyList()))
    }
}
