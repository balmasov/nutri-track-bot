package com.nutritrack.shared.p2

import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.diary.input.ParsedInput
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.p2.envelope.AccessLevel
import com.nutritrack.shared.p2.envelope.DaySyncBody
import com.nutritrack.shared.p2.envelope.MessageType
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
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * A coach shares its own diary with a student (S5-03 part 3): off by default, a level for each student, `day_sync`
 * in the other direction, and the student's phone keeps the coach's days apart from its own.
 */
class P2CoachDiaryTest {
    private val relay = FakeRelay()
    private val clock = MutableClock(Instant.parse("2026-12-16T17:00:00Z"))
    private val today = LocalDate(2026, 12, 16)
    private val yesterday = today.minus(DatePeriod(days = 1))

    private fun phone(): NutriCore =
        NutriCore(createDatabase(inMemoryDriver()), relay.access(), clock, { TimeZone.of("America/New_York") }, seedVault = MemorySeedVault())

    private suspend fun coach(): NutriCore = phone().also {
        it.p2.identity.create("Maria", coachMode = false)
        it.p2.identity.markPhraseConfirmed()
        it.p2.identity.setCoachMode(true)
    }

    private suspend fun student(coach: NutriCore, name: String, level: AccessLevel = AccessLevel.PLANS_ONLY): NutriCore {
        val invite = assertIs<P2Invites.Created.Done>(coach.p2.invites.create()).invite
        val student = phone()
        val read = assertIs<P2Invites.Read.Ok>(student.p2.invites.read(invite.token.link))
        assertEquals(P2Invites.Accepted.Done, student.p2.invites.accept(read, name, level, recipes = false))
        coach.p2.sync.poll()
        return student
    }

    private val NutriCore.id: String get() = p2.identity.state()!!.deviceId

    private fun NutriCore.eat(kcal: Double, date: LocalDate = today) =
        diary.logQuickAdd(ParsedInput.QuickAdd(kcal, 20.0, 10.0, 30.0), Meal.LUNCH, date)

    private suspend fun exchange(coach: NutriCore, vararg students: NutriCore) {
        coach.p2.sync.poll()
        students.forEach { it.p2.sync.poll() }
    }

    private fun messagesTo(deviceId: String) = relay.mailbox.count { it.to == deviceId }

    /** The coach's day as the student's phone has it. */
    private fun NutriCore.coachDay(coach: NutriCore, date: LocalDate) = p2.days.day(coach.id, date, ContactRole.COACH)

    @Test
    fun nothingIsSharedUntilTheCoachTurnsItOn() = runTest {
        val coach = coach()
        val anna = student(coach, "Anna", AccessLevel.FULL)
        coach.eat(700.0)
        exchange(coach, anna)

        assertEquals(AccessLevel.PLANS_ONLY, coach.p2.sync.contact(anna.id, ContactRole.STUDENT)!!.coachLevel)
        assertEquals(AccessLevel.PLANS_ONLY, anna.p2.sharing.coach()!!.coachLevel)
        assertEquals(0, messagesTo(anna.id), "nothing of the coach's diary left the phone")
        assertNull(anna.coachDay(coach, today))
    }

    @Test
    fun totalsThenTheFullDiaryThenLessAgain() = runTest {
        val coach = coach()
        val anna = student(coach, "Anna")
        coach.eat(700.0)
        coach.eat(300.0, yesterday)

        assertTrue(coach.p2.sharing.shareWithStudent(anna.id, AccessLevel.TOTALS))
        exchange(coach, anna)
        assertEquals(AccessLevel.TOTALS, anna.p2.sharing.coach()!!.coachLevel)
        val totals = assertNotNull(anna.coachDay(coach, today))
        assertEquals(700.0, totals.kcal)
        assertEquals(1, totals.entries)
        assertNull(totals.items, "totals carry no list of foods")
        assertEquals(2, anna.p2.days.days(coach.id, ContactRole.COACH).size)
        // Never in the student's own diary, and not among "students' days" either.
        assertTrue(anna.diary.day(today).isEmpty())
        assertTrue(anna.p2.days.days(coach.id).isEmpty())

        // The full diary: the foods come too.
        clock.advance(1.minutes)
        assertTrue(coach.p2.sharing.shareWithStudent(anna.id, AccessLevel.FULL))
        exchange(coach, anna)
        val full = assertNotNull(anna.coachDay(coach, today))
        assertEquals(listOf(700.0), full.items?.map { it.kcal })
        assertEquals("lunch", full.items?.single()?.meal)

        // Only what changed goes afterwards.
        clock.advance(1.minutes)
        val before = relay.mailbox.size
        coach.p2.sync.poll()
        assertEquals(before, relay.mailbox.size)
        coach.eat(50.0)
        coach.p2.sync.poll()
        assertEquals(1, messagesTo(anna.id))
        anna.p2.sync.poll()
        assertEquals(750.0, anna.coachDay(coach, today)?.kcal)

        // Back to totals: the foods are deleted on the student's phone when the message arrives.
        clock.advance(1.minutes)
        assertTrue(coach.p2.sharing.shareWithStudent(anna.id, AccessLevel.TOTALS))
        exchange(coach, anna)
        assertNull(anna.coachDay(coach, today)?.items)
        assertEquals(750.0, anna.coachDay(coach, today)?.kcal)

        // Off: everything of the coach's diary goes.
        clock.advance(1.minutes)
        assertTrue(coach.p2.sharing.shareWithStudent(anna.id, AccessLevel.PLANS_ONLY))
        exchange(coach, anna)
        assertEquals(AccessLevel.PLANS_ONLY, anna.p2.sharing.coach()!!.coachLevel)
        assertTrue(anna.p2.days.days(coach.id, ContactRole.COACH).isEmpty())
        coach.eat(10.0)
        val sent = relay.mailbox.size
        coach.p2.sync.poll()
        assertEquals(sent, relay.mailbox.size, "nothing more is sent")
    }

    @Test
    fun everyStudentHasItsOwnLevel() = runTest {
        val coach = coach()
        val anna = student(coach, "Anna")
        val boris = student(coach, "Boris")
        val vera = student(coach, "Vera")
        coach.eat(700.0)
        coach.p2.sharing.shareWithStudent(anna.id, AccessLevel.FULL)
        coach.p2.sharing.shareWithStudent(boris.id, AccessLevel.TOTALS)
        exchange(coach, anna, boris, vera)

        assertEquals(1, anna.coachDay(coach, today)?.items?.size)
        assertEquals(700.0, boris.coachDay(coach, today)?.kcal)
        assertNull(boris.coachDay(coach, today)?.items)
        assertNull(vera.coachDay(coach, today))
        assertEquals(0, messagesTo(vera.id))
    }

    @Test
    fun theStudentsOwnSharingIsAnotherMatter() = runTest {
        val coach = coach()
        val anna = student(coach, "Anna", AccessLevel.TOTALS)
        anna.eat(450.0)
        coach.eat(700.0)
        coach.p2.sharing.shareWithStudent(anna.id, AccessLevel.FULL)
        exchange(coach, anna)
        coach.p2.sync.poll()

        // Each has the other's day, at the level its owner chose, and neither is mixed with the other.
        assertEquals(450.0, coach.p2.days.day(anna.id, today)?.kcal)
        assertNull(coach.p2.days.day(anna.id, today)?.items)
        assertEquals(1, anna.coachDay(coach, today)?.items?.size)

        // The student stops sharing its own diary: the coach's days still come.
        clock.advance(1.minutes)
        assertTrue(anna.p2.sharing.stopSharing())
        coach.eat(100.0)
        exchange(coach, anna)
        assertNull(coach.p2.days.day(anna.id, today))
        assertEquals(800.0, anna.coachDay(coach, today)?.kcal)
    }

    @Test
    fun whatWasSentBeforeTheLevelWentDownIsNotKept() = runTest {
        val coach = coach()
        val anna = student(coach, "Anna")
        coach.eat(700.0)
        coach.p2.sharing.shareWithStudent(anna.id, AccessLevel.FULL)
        anna.p2.sync.poll()
        assertEquals(1, anna.coachDay(coach, today)?.items?.size)

        // The coach's phone sends a day at "full" and then turns sharing off; the relay hands them over the other
        // way round (a replayed or late envelope).
        clock.advance(1.minutes)
        coach.eat(50.0)
        coach.p2.sync.poll()
        val late = relay.mailbox.filter { it.to == anna.id }
        assertEquals(1, late.size)
        relay.mailbox.removeAll(late)
        clock.advance(1.minutes)
        coach.p2.sharing.shareWithStudent(anna.id, AccessLevel.PLANS_ONLY)
        anna.p2.sync.poll()
        assertTrue(anna.p2.days.days(coach.id, ContactRole.COACH).isEmpty())
        relay.mailbox.addAll(late)
        assertEquals(1, anna.p2.sync.poll().received)
        assertTrue(anna.p2.days.days(coach.id, ContactRole.COACH).isEmpty(), "a day sent before sharing was turned off is not stored")
    }

    @Test
    fun aCoachAppThatSendsMoreThanItSaidIsCutToTheLevel() = runTest {
        val coach = coach()
        val anna = student(coach, "Anna")
        coach.p2.sharing.shareWithStudent(anna.id, AccessLevel.TOTALS)
        anna.p2.sync.poll()
        // A day with its foods, though the level the student's phone was told is "totals".
        clock.advance(1.minutes)
        val day = SyncedDay(today.toString(), kcal = 500.0, entries = 1, items = listOf(SyncedItem("lunch", "Soup", 300.0, 500.0)))
        coach.p2.sync.enqueue(
            coach.p2.sync.contact(anna.id, ContactRole.STUDENT)!!, MessageType.DAY_SYNC, DaySyncBody.serializer(),
            DaySyncBody("full", complete = false, syncId = "x", days = listOf(day), role = "coach"),
        )
        exchange(coach, anna)
        val kept = assertNotNull(anna.coachDay(coach, today))
        assertEquals(500.0, kept.kcal)
        assertNull(kept.items)
    }

    @Test
    fun aCoachsDaysWithoutTheirRoleAreNotTakenForAStudents() = runTest {
        val coach = coach()
        val anna = student(coach, "Anna")
        // As an app from before S5-03 would read it: a day_sync from the coach means nothing.
        val day = SyncedDay(today.toString(), kcal = 500.0, entries = 1)
        coach.p2.sync.enqueue(
            coach.p2.sync.contact(anna.id, ContactRole.STUDENT)!!, MessageType.DAY_SYNC, DaySyncBody.serializer(),
            DaySyncBody("totals", complete = true, syncId = "x", days = listOf(day)),
        )
        coach.p2.sync.poll()
        assertEquals(1, anna.p2.sync.poll().dropped)
        assertNull(anna.coachDay(coach, today))
        assertTrue(anna.p2.days.days(coach.id).isEmpty())
    }

    @Test
    fun whenTheConnectionEndsTheCoachsDaysGo() = runTest {
        val coach = coach()
        val anna = student(coach, "Anna")
        val boris = student(coach, "Boris")
        coach.eat(700.0)
        coach.p2.sharing.shareWithStudent(anna.id, AccessLevel.FULL)
        coach.p2.sharing.shareWithStudent(boris.id, AccessLevel.FULL)
        exchange(coach, anna, boris)
        assertNotNull(anna.coachDay(coach, today))
        assertNotNull(boris.coachDay(coach, today))

        // The coach removes Anna: her phone deletes what the coach shared.
        clock.advance(1.minutes)
        assertTrue(coach.p2.sharing.removeStudent(anna.id))
        anna.p2.sync.poll()
        assertEquals(ContactState.GONE, anna.p2.sharing.coach()!!.state)
        assertTrue(anna.p2.days.days(coach.id, ContactRole.COACH).isEmpty())

        // Boris leaves: the coach's phone sends him nothing more, and sharing is off if he comes back.
        // (A student without coach features of its own gives up its identity when it leaves.)
        clock.advance(1.minutes)
        val borisId = boris.id
        boris.p2.leaveCoach()
        coach.p2.sync.poll()
        val row = coach.p2.sync.contact(borisId, ContactRole.STUDENT)!!
        assertEquals(ContactState.LEFT, row.state)
        assertEquals(AccessLevel.PLANS_ONLY, row.coachLevel)
        coach.eat(10.0)
        val before = relay.mailbox.size
        coach.p2.sync.poll()
        assertEquals(before, relay.mailbox.size)
    }

    @Test
    fun aRestoredStudentPhoneAsksForTheCoachsDaysAgain() = runTest {
        val coach = coach()
        val anna = student(coach, "Anna")
        coach.eat(700.0)
        coach.eat(300.0, yesterday)
        coach.p2.sharing.shareWithStudent(anna.id, AccessLevel.FULL)
        exchange(coach, anna)
        assertEquals(2, anna.p2.days.days(coach.id, ContactRole.COACH).size)

        // The student's phone lost what it had of the coach's diary (it is not in a backup) and has an old level.
        val q = anna.database.p2Queries
        q.deleteStudentItems(coach.id, "coach")
        q.deleteStudentDays(coach.id, "coach")
        q.setCoachLevel("plans_only", 0, coach.id, "coach")
        clock.advance(1.minutes)
        anna.p2.sync.enqueue(
            anna.p2.sharing.coach()!!, MessageType.RESYNC_REQUEST, com.nutritrack.shared.p2.envelope.ResyncRequestBody.serializer(),
            com.nutritrack.shared.p2.envelope.ResyncRequestBody("student"),
        )
        anna.p2.sync.poll()
        coach.p2.sync.poll()
        anna.p2.sync.poll()
        assertEquals(AccessLevel.FULL, anna.p2.sharing.coach()!!.coachLevel)
        assertEquals(2, anna.p2.days.days(coach.id, ContactRole.COACH).size)
        assertEquals(1, anna.coachDay(coach, today)?.items?.size)
    }

    @Test
    fun aNewAcceptOfTheSameStudentStartsWithSharingOff() = runTest {
        val coach = coach()
        val anna = student(coach, "Anna")
        coach.p2.sharing.shareWithStudent(anna.id, AccessLevel.FULL)
        exchange(coach, anna)
        // "Invite again" for the same phone: a new connection.
        clock.advance(1.minutes)
        val again = assertIs<P2Invites.Created.Done>(coach.p2.invites.create(replaces = anna.id)).invite
        val read = assertIs<P2Invites.Read.Ok>(anna.p2.invites.read(again.token.link))
        assertEquals(P2Invites.Accepted.Done, anna.p2.invites.accept(read, "Anna", AccessLevel.PLANS_ONLY, recipes = false))
        coach.p2.sync.poll()
        assertEquals(AccessLevel.PLANS_ONLY, coach.p2.sync.contact(anna.id, ContactRole.STUDENT)!!.coachLevel)
        assertEquals(AccessLevel.PLANS_ONLY, anna.p2.sharing.coach()!!.coachLevel)
        assertTrue(anna.p2.days.days(coach.id, ContactRole.COACH).isEmpty())
    }
}
