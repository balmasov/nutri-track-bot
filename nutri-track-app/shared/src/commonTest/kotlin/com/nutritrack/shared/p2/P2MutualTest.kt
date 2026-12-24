package com.nutritrack.shared.p2

import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.diary.input.ParsedInput
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.p2.envelope.AccessLevel
import com.nutritrack.shared.p2.envelope.MessageType
import com.nutritrack.shared.p2.identity.MemorySeedVault
import com.nutritrack.shared.support.FakeRelay
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.inMemoryDriver
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * Two phones that are coach and student of each other (S5-03 part 3): two connections between the same two phones,
 * each with its own access, its own state and its own messages. Maria coaches Anna; then Anna coaches Maria too.
 */
class P2MutualTest {
    private val relay = FakeRelay()
    private val clock = MutableClock(Instant.parse("2026-12-16T17:00:00Z"))
    private val today = LocalDate(2026, 12, 16)

    private fun phone(): NutriCore =
        NutriCore(createDatabase(inMemoryDriver()), relay.access(), clock, { TimeZone.of("America/New_York") }, seedVault = MemorySeedVault())

    private class Pair(val maria: NutriCore, val anna: NutriCore) {
        val mariaId: String = maria.p2.identity.state()!!.deviceId
        val annaId: String = anna.p2.identity.state()!!.deviceId
    }

    /** Maria invites Anna, who shares [annaShares]; then Anna invites Maria, who shares [mariaShares]. */
    private suspend fun mutual(annaShares: AccessLevel = AccessLevel.FULL, mariaShares: AccessLevel = AccessLevel.TOTALS): Pair {
        val maria = phone()
        maria.p2.identity.create("Maria", coachMode = false)
        maria.p2.identity.markPhraseConfirmed()
        maria.p2.identity.setCoachMode(true)
        val anna = phone()
        val first = assertIs<P2Invites.Created.Done>(maria.p2.invites.create()).invite
        val readFirst = assertIs<P2Invites.Read.Ok>(anna.p2.invites.read(first.token.link))
        assertNull(readFirst.alsoStudent)
        assertEquals(P2Invites.Accepted.Done, anna.p2.invites.accept(readFirst, "Anna", annaShares, recipes = false))
        maria.p2.sync.poll()

        // Later: Anna becomes a coach too, and invites her own coach.
        clock.advance(10.minutes)
        anna.p2.identity.markPhraseConfirmed()
        anna.p2.identity.setCoachMode(true)
        val second = assertIs<P2Invites.Created.Done>(anna.p2.invites.create()).invite
        val readSecond = assertIs<P2Invites.Read.Ok>(maria.p2.invites.read(second.token.link))
        assertEquals("Anna", readSecond.alsoStudent, "Maria is told that Anna is already her student")
        assertEquals(P2Invites.Accepted.Done, maria.p2.invites.accept(readSecond, "Maria", mariaShares, recipes = false))
        anna.p2.sync.poll()
        return Pair(maria, anna)
    }

    private fun NutriCore.eat(kcal: Double, date: LocalDate = today) =
        diary.logQuickAdd(ParsedInput.QuickAdd(kcal, 20.0, 10.0, 30.0), Meal.LUNCH, date)

    private suspend fun exchange(p: Pair) {
        repeat(2) {
            p.maria.p2.sync.poll()
            p.anna.p2.sync.poll()
        }
    }

    private fun NutriCore.connection(id: String, role: ContactRole) = p2.sync.contact(id, role)

    @Test
    fun theSameTwoPhonesAreCoachAndStudentOfEachOther() = runTest {
        val p = mutual()
        // Each phone has the other twice: as its student and as its coach.
        assertEquals(listOf(ContactRole.STUDENT, ContactRole.COACH), p.maria.p2.sync.connections(p.annaId).map { it.role }.sorted())
        assertEquals(listOf(ContactRole.STUDENT, ContactRole.COACH), p.anna.p2.sync.connections(p.mariaId).map { it.role }.sorted())
        // Each connection has its own access: what the student of that connection chose.
        assertEquals(AccessLevel.FULL, p.maria.connection(p.annaId, ContactRole.STUDENT)!!.level)
        assertEquals(AccessLevel.FULL, p.anna.connection(p.mariaId, ContactRole.COACH)!!.level)
        assertEquals(AccessLevel.TOTALS, p.anna.connection(p.mariaId, ContactRole.STUDENT)!!.level)
        assertEquals(AccessLevel.TOTALS, p.maria.connection(p.annaId, ContactRole.COACH)!!.level)
        assertTrue(p.maria.p2.sync.contacts().all { it.state == ContactState.ACTIVE })
        assertTrue(p.anna.p2.sync.contacts().all { it.state == ContactState.ACTIVE })
        // Both are each other's coach in "Coach and sharing".
        assertEquals("Anna", p.maria.p2.sharing.coach()?.name)
        assertEquals("Maria", p.anna.p2.sharing.coach()?.name)
    }

    @Test
    fun eachSeesTheOthersDaysAtTheLevelOfItsOwnConnection() = runTest {
        val p = mutual(annaShares = AccessLevel.FULL, mariaShares = AccessLevel.TOTALS)
        p.anna.eat(450.0)
        p.maria.eat(900.0)
        exchange(p)

        // Maria, Anna's coach, sees Anna's full day.
        val annasDay = assertNotNull(p.maria.p2.days.day(p.annaId, today))
        assertEquals(450.0, annasDay.kcal)
        assertEquals(1, annasDay.items?.size)
        // Anna, Maria's coach, sees Maria's totals only.
        val mariasDay = assertNotNull(p.anna.p2.days.day(p.mariaId, today))
        assertEquals(900.0, mariasDay.kcal)
        assertNull(mariasDay.items)
        // Nobody shares a diary as a coach here, so nothing came over the other connection.
        assertTrue(p.maria.p2.days.days(p.annaId, ContactRole.COACH).isEmpty())
        assertTrue(p.anna.p2.days.days(p.mariaId, ContactRole.COACH).isEmpty())
        // And the own diaries are what they were.
        assertEquals(listOf(900.0), p.maria.diary.day(today).map { it.kcal })
        assertEquals(listOf(450.0), p.anna.diary.day(today).map { it.kcal })
    }

    @Test
    fun anAccessChangeOfOneConnectionLeavesTheOtherAlone() = runTest {
        val p = mutual(annaShares = AccessLevel.FULL, mariaShares = AccessLevel.FULL)
        p.anna.eat(450.0)
        p.maria.eat(900.0)
        exchange(p)
        assertNotNull(p.anna.p2.days.day(p.mariaId, today)?.items)

        // Maria, as Anna's student, narrows what Anna sees. What Maria sees of Anna stays.
        clock.advance(1.minutes)
        assertTrue(p.maria.p2.sharing.changeAccess(AccessLevel.TOTALS, recipes = false))
        exchange(p)
        assertEquals(AccessLevel.TOTALS, p.anna.connection(p.mariaId, ContactRole.STUDENT)!!.level)
        assertNull(p.anna.p2.days.day(p.mariaId, today)?.items, "the foods are deleted on Anna's phone")
        assertEquals(900.0, p.anna.p2.days.day(p.mariaId, today)?.kcal)
        assertEquals(AccessLevel.FULL, p.maria.connection(p.annaId, ContactRole.STUDENT)!!.level)
        assertEquals(AccessLevel.FULL, p.anna.connection(p.mariaId, ContactRole.COACH)!!.level)
        assertEquals(1, p.maria.p2.days.day(p.annaId, today)?.items?.size)

        // Maria stops sharing altogether: Anna's days still reach Maria.
        clock.advance(1.minutes)
        assertTrue(p.maria.p2.sharing.stopSharing())
        p.anna.eat(100.0)
        exchange(p)
        assertEquals(ContactState.STOPPED, p.anna.connection(p.mariaId, ContactRole.STUDENT)!!.state)
        assertNull(p.anna.p2.days.day(p.mariaId, today))
        assertEquals(ContactState.ACTIVE, p.maria.connection(p.annaId, ContactRole.STUDENT)!!.state)
        assertEquals(550.0, p.maria.p2.days.day(p.annaId, today)?.kcal)
    }

    @Test
    fun plansGoBothWaysAndEachIsConfirmedToItsOwnConnection() = runTest {
        val p = mutual()
        val forAnna = p.maria.p2.plans.newPlan(p.annaId, "For Anna", today, days = 3)
        assertEquals(P2Plans.SendResult.SENT, p.maria.p2.plans.send(forAnna.planId))
        val forMaria = p.anna.p2.plans.newPlan(p.mariaId, "For Maria", today, days = 2)
        assertEquals(P2Plans.SendResult.SENT, p.anna.p2.plans.send(forMaria.planId))
        exchange(p)

        assertEquals(listOf("For Anna"), p.anna.p2.plans.studentPlanList().map { it.body.name })
        assertEquals(listOf("For Maria"), p.maria.p2.plans.studentPlanList().map { it.body.name })
        // Each coach knows that its plan arrived, and only its own.
        assertEquals(1L, p.maria.database.p2Queries.plan(forAnna.planId).executeAsOne().received_version)
        assertEquals(1L, p.anna.database.p2Queries.plan(forMaria.planId).executeAsOne().received_version)
        assertEquals(listOf(forAnna.planId), p.maria.database.p2Queries.coachPlans(p.annaId).executeAsList().map { it.plan_id })
    }

    @Test
    fun leavingAsAStudentKeepsTheConnectionAsACoach() = runTest {
        val p = mutual()
        p.anna.eat(450.0)
        p.maria.eat(900.0)
        exchange(p)

        // Maria leaves her coach Anna. She stays Anna's coach.
        clock.advance(1.minutes)
        assertEquals(P2Service.TurnOffResult.DONE, p.maria.p2.leaveCoach())
        exchange(p)
        assertNull(p.maria.connection(p.annaId, ContactRole.COACH))
        assertEquals(ContactState.ACTIVE, p.maria.connection(p.annaId, ContactRole.STUDENT)!!.state)
        assertNotNull(p.maria.p2.identity.state(), "the identity stays: Maria is still a coach")
        assertEquals(ContactState.LEFT, p.anna.connection(p.mariaId, ContactRole.STUDENT)!!.state)
        assertNull(p.anna.p2.days.day(p.mariaId, today), "what Maria shared is deleted on Anna's phone")
        assertEquals(ContactState.ACTIVE, p.anna.connection(p.mariaId, ContactRole.COACH)!!.state)

        // Anna's days still reach Maria, and Maria's plan still reaches Anna.
        clock.advance(1.minutes)
        p.anna.eat(50.0)
        val plan = p.maria.p2.plans.newPlan(p.annaId, "Still coached", today, days = 1)
        assertEquals(P2Plans.SendResult.SENT, p.maria.p2.plans.send(plan.planId))
        exchange(p)
        assertEquals(500.0, p.maria.p2.days.day(p.annaId, today)?.kcal)
        assertEquals(listOf("Still coached"), p.anna.p2.plans.studentPlanList().map { it.body.name })
    }

    @Test
    fun removingTheStudentKeepsTheConnectionAsItsStudentWithWhatWaitsForIt() = runTest {
        val p = mutual()
        p.anna.eat(450.0)
        exchange(p)

        // Anna has something waiting for Maria as Maria's coach (a plan), and Maria removes Anna as her student
        // before it goes out.
        clock.advance(1.minutes)
        val plan = p.anna.p2.plans.newPlan(p.mariaId, "From Anna", today, days = 1)
        assertEquals(P2Plans.SendResult.SENT, p.anna.p2.plans.send(plan.planId))
        assertTrue(p.anna.database.p2Queries.outboxOf(p.mariaId).executeAsList().contains(MessageType.PLAN))
        assertTrue(p.maria.p2.sharing.removeStudent(p.annaId))
        // Anna's phone hears that it was removed first, with the plan still waiting.
        p.anna.p2.sync.poll()
        exchange(p)

        // On Anna's phone: Maria is gone as a coach, and still there as a student, with the plan delivered.
        assertEquals(ContactState.GONE, p.anna.connection(p.mariaId, ContactRole.COACH)!!.state)
        assertEquals(ContactState.ACTIVE, p.anna.connection(p.mariaId, ContactRole.STUDENT)!!.state)
        assertEquals(listOf("From Anna"), p.maria.p2.plans.studentPlanList().map { it.body.name })
        // On Maria's phone: Anna is no student any more, and still her coach.
        assertNull(p.maria.connection(p.annaId, ContactRole.STUDENT))
        assertNull(p.maria.p2.days.day(p.annaId, today))
        assertEquals(ContactState.ACTIVE, p.maria.connection(p.annaId, ContactRole.COACH)!!.state)
    }

    @Test
    fun aMessageForAConnectionThatIsNotThereIsDropped() = runTest {
        // One way only: Maria coaches Anna.
        val maria = phone()
        maria.p2.identity.create("Maria", coachMode = false)
        maria.p2.identity.markPhraseConfirmed()
        maria.p2.identity.setCoachMode(true)
        val anna = phone()
        val invite = assertIs<P2Invites.Created.Done>(maria.p2.invites.create()).invite
        val read = assertIs<P2Invites.Read.Ok>(anna.p2.invites.read(invite.token.link))
        anna.p2.invites.accept(read, "Anna", AccessLevel.FULL, recipes = false)
        maria.p2.sync.poll()
        val annaId = anna.p2.identity.state()!!.deviceId
        val mariaId = maria.p2.identity.state()!!.deviceId

        // Anna's app pretends to be Maria's coach: a plan, and "her own days as a coach". Maria has no such coach.
        var plans = 0
        maria.p2.sync.register(MessageType.PLAN) { plans++ }
        val mariaOnAnnasPhone = anna.p2.sync.contact(mariaId, ContactRole.COACH)!!
        anna.p2.sync.enqueue(mariaOnAnnasPhone, MessageType.PLAN, kotlinx.serialization.json.JsonObject(emptyMap()))
        anna.p2.sync.enqueue(
            mariaOnAnnasPhone, MessageType.DAY_SYNC, com.nutritrack.shared.p2.envelope.DaySyncBody.serializer(),
            com.nutritrack.shared.p2.envelope.DaySyncBody(
                "full", complete = true, syncId = "s", days = listOf(com.nutritrack.shared.p2.envelope.SyncedDay(today.toString(), kcal = 1.0, entries = 1)),
                role = "coach",
            ),
        )
        anna.p2.sync.poll()
        val report = maria.p2.sync.poll()
        assertEquals(2, report.dropped)
        assertEquals(0, plans)
        assertTrue(maria.p2.days.days(annaId, ContactRole.COACH).isEmpty())
        assertEquals(listOf(ContactRole.STUDENT), maria.p2.sync.connections(annaId).map { it.role })
    }

    @Test
    fun turningCoachFeaturesOffEndsBothConnectionsOnTheOtherPhone() = runTest {
        val p = mutual()
        assertEquals(P2Service.TurnOffResult.DONE, p.maria.p2.turnOff())
        p.anna.p2.sync.poll()
        // Anna was told both: her student left, and her coach removed her.
        assertEquals(ContactState.LEFT, p.anna.connection(p.mariaId, ContactRole.STUDENT)!!.state)
        assertEquals(ContactState.GONE, p.anna.connection(p.mariaId, ContactRole.COACH)!!.state)
        assertTrue(p.maria.p2.sync.contacts().isEmpty())
    }
}
