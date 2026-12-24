package com.nutritrack.shared.p2

import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.app.FoodMode
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.p2.envelope.AccessLevel
import com.nutritrack.shared.p2.envelope.InviteAcceptBody
import com.nutritrack.shared.p2.envelope.MessageType
import com.nutritrack.shared.p2.identity.MemorySeedVault
import com.nutritrack.shared.p2.invite.InviteToken
import com.nutritrack.shared.support.FakeRelay
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.inMemoryDriver
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days

/** Invites and the connection after them (§2.3, §4; UX 3.11), two phones on one relay. */
class P2InvitesTest {
    private val relay = FakeRelay()
    private val clock = MutableClock()

    private fun phone(): NutriCore =
        NutriCore(createDatabase(inMemoryDriver()), relay.access(), clock, { TimeZone.of("America/New_York") }, seedVault = MemorySeedVault())

    /** A coach as after the opt-in screens. */
    private suspend fun coach(name: String = "Maria"): NutriCore {
        val phone = phone()
        phone.p2.identity.create(name, coachMode = false)
        phone.p2.identity.markPhraseConfirmed()
        phone.p2.identity.setCoachMode(true)
        return phone
    }

    private suspend fun invite(coach: NutriCore): P2Invites.Pending =
        assertIs<P2Invites.Created.Done>(coach.p2.invites.create()).invite

    private suspend fun connected(level: AccessLevel = AccessLevel.TOTALS): Pair<NutriCore, NutriCore> {
        val coach = coach()
        val student = phone()
        val read = assertIs<P2Invites.Read.Ok>(student.p2.invites.read(invite(coach).token.link))
        assertEquals(P2Invites.Accepted.Done, student.p2.invites.accept(read, "Anna", level, recipes = false))
        coach.p2.sync.poll()
        return coach to student
    }

    @Test
    fun anAcceptedInviteConnectsBothPhones() = runTest {
        val coach = coach()
        val pending = invite(coach)
        assertEquals(listOf(pending.inviteId), coach.p2.invites.pending().map { it.inviteId })
        // The server has the token's hash and an encrypted payload, nothing readable.
        val stored = relay.invites.getValue(pending.inviteId)
        assertTrue("Maria" !in stored.payload!!)

        val student = phone()
        val read = assertIs<P2Invites.Read.Ok>(student.p2.invites.read(pending.token.link))
        assertEquals("Maria", read.coachName)
        // Reading registers nothing and makes no identity.
        assertNull(student.p2.identity.state())
        assertEquals(1, relay.devices.size)

        assertEquals(P2Invites.Accepted.Done, student.p2.invites.accept(read, " Anna ", AccessLevel.TOTALS, recipes = true))
        val coachRow = student.p2.sharing.coach()!!
        assertEquals("Maria", coachRow.name)
        assertEquals(AccessLevel.TOTALS, coachRow.level)
        assertEquals("Anna", student.p2.identity.state()!!.displayName)
        // A student has no recovery phrase to confirm and no coach mode.
        assertTrue(!student.p2.identity.state()!!.coachMode)

        coach.p2.sync.poll()
        val anna = coach.p2.sync.contacts().single()
        assertEquals(ContactRole.STUDENT, anna.role)
        assertEquals("Anna", anna.name)
        assertEquals(AccessLevel.TOTALS, anna.level)
        assertTrue(anna.recipes)
        assertEquals(student.p2.identity.state()!!.deviceId, anna.deviceId)
        assertTrue(coach.p2.invites.pending().isEmpty())

        // Used once: a second phone with the same link gets nothing.
        assertEquals(P2Invites.Read.Gone, phone().p2.invites.read(pending.token.link))
    }

    @Test
    fun anAcceptWithAProofForOtherKeysIsDropped() = runTest {
        val coach = coach()
        val pending = invite(coach)
        // An attacker who learned the invite id (the server) but not the token sends its own keys.
        val attacker = phone()
        val keys = attacker.p2.identity.create("Mallory", coachMode = false)
        val read = assertIs<P2Invites.Read.Ok>(phone().p2.invites.read(pending.token.link))
        val now = clock.now().toEpochMilliseconds()
        attacker.database.p2Queries.upsertContact(read.payload.coach, "coach", "Maria", B64.decode(read.payload.signKey),
            B64.decode(read.payload.boxKey), "full", 0, "active", now, now, 0, null, null, null)
        val wrongToken = InviteToken.random()
        val body = InviteAcceptBody(pending.inviteId, wrongToken.proof(keys.public), "Mallory", B64.encode(keys.signPublic),
            B64.encode(keys.boxPublic), "full")
        attacker.p2.sync.enqueue(attacker.p2.sync.contacts().single(), MessageType.INVITE_ACCEPT, InviteAcceptBody.serializer(), body)
        attacker.p2.sync.poll()

        val report = coach.p2.sync.poll()
        assertEquals(1, report.received)
        assertTrue(coach.p2.sync.contacts().isEmpty())
        assertEquals(1, coach.p2.invites.pending().size)
    }

    @Test
    fun aCancelledOrExpiredInviteCannotBeUsed() = runTest {
        val coach = coach()
        val pending = invite(coach)
        assertEquals(P2Invites.Cancelled.DONE, coach.p2.invites.cancel(pending.inviteId))
        assertTrue(coach.p2.invites.pending().isEmpty())
        assertEquals(P2Invites.Read.Gone, phone().p2.invites.read(pending.token.link))

        val second = invite(coach)
        clock.advance(8.days)
        assertTrue(coach.p2.invites.pending().isEmpty())
        assertNotNull(second)
    }

    @Test
    fun ownInviteOtherCoachAndNotALink() = runTest {
        val maria = coach()
        assertEquals(P2Invites.Read.Own, maria.p2.invites.read(invite(maria).token.link))
        val (_, student) = connected()
        val boris = coach("Boris")
        assertEquals(P2Invites.Read.OtherCoach("Maria"), student.p2.invites.read(invite(boris).token.link))
        assertEquals(P2Invites.Read.NotALink, student.p2.invites.read("https://example.com/whatever"))
    }

    @Test
    fun readingAnInviteInOfflineOnlyModeSendsNothing() = runTest {
        val coach = coach()
        val link = invite(coach).token.link
        relay.seen.clear()
        val student = phone()
        student.setFoodMode(FoodMode.OFFLINE_ONLY)
        assertEquals(P2Invites.Read.Failed(RelayProblem.OFFLINE_ONLY), student.p2.invites.read(link))
        assertTrue(relay.seen.isEmpty(), "requests: ${relay.seen}")
    }

    @Test
    fun aFailedAcceptLeavesNothingBehind() = runTest {
        val coach = coach()
        val student = phone()
        val read = assertIs<P2Invites.Read.Ok>(student.p2.invites.read(invite(coach).token.link))
        relay.down = true
        assertEquals(P2Invites.Accepted.Failed(RelayProblem.UNREACHABLE), student.p2.invites.accept(read, "Anna", AccessLevel.FULL, false))
        assertNull(student.p2.identity.state())
        assertTrue(student.p2.sync.contacts().isEmpty())
        relay.down = false

        // Someone else used it in the meantime.
        val other = phone()
        assertEquals(P2Invites.Accepted.Done, other.p2.invites.accept(read, "Boris", AccessLevel.FULL, false))
        assertEquals(P2Invites.Accepted.Gone, student.p2.invites.accept(read, "Anna", AccessLevel.FULL, false))
        assertNull(student.p2.identity.state())
    }

    @Test
    fun aNarrowerLevelDeletesWhatIsAboveItOnTheCoachsPhone() = runTest {
        val (coach, student) = connected(AccessLevel.FULL)
        val anna = coach.p2.sync.contacts().single().deviceId
        val q = coach.database.p2Queries
        q.upsertStudentDay(anna, "student", "2026-12-15", 1500.0, 90.0, 50.0, 160.0, 0, 3, 1, 0, 0)
        q.insertStudentItem(anna, "student", "2026-12-15", 0, "breakfast", "Oatmeal", 60.0, 228.0, 8.0, 4.0, 40.0, 0, null)

        clock.advance(1.days)
        student.p2.sharing.changeAccess(AccessLevel.TOTALS, recipes = false)
        coach.p2.sync.poll()
        assertEquals(AccessLevel.TOTALS, coach.p2.sync.connections(anna).singleOrNull()!!.level)
        assertTrue(q.studentItems(anna, "student", "2026-12-15").executeAsList().isEmpty())
        assertEquals(1, q.studentDays(anna, "student").executeAsList().size)

        clock.advance(1.days)
        student.p2.sharing.stopSharing()
        coach.p2.sync.poll()
        val stopped = coach.p2.sync.connections(anna).singleOrNull()!!
        assertEquals(ContactState.STOPPED, stopped.state)
        assertEquals(AccessLevel.PLANS_ONLY, stopped.level)
        assertTrue(q.studentDays(anna, "student").executeAsList().isEmpty())
        assertEquals(ContactState.STOPPED, student.p2.sharing.coach()!!.state)
    }

    @Test
    fun anOlderStateMessageDoesNotUndoANewerOne() = runTest {
        val (coach, student) = connected(AccessLevel.FULL)
        val anna = coach.p2.sync.contacts().single().deviceId
        clock.advance(1.days)
        // The stop is sent first but arrives after the later change.
        val coachRow = student.p2.sharing.coach()!!
        student.p2.sync.enqueue(coachRow, MessageType.STOP_SHARING, kotlinx.serialization.json.JsonObject(emptyMap()))
        val stopId = student.database.p2Queries.dueOutbox(Long.MAX_VALUE, 10).executeAsList().single().id
        student.database.p2Queries.retryLater(Long.MAX_VALUE / 2, null, stopId)
        clock.advance(1.days)
        student.p2.sharing.changeAccess(AccessLevel.TOTALS, false)
        coach.p2.sync.poll()
        student.database.p2Queries.retryLater(0, null, stopId)
        student.p2.sync.poll()
        coach.p2.sync.poll()
        assertEquals(AccessLevel.TOTALS, coach.p2.sync.connections(anna).singleOrNull()!!.level)
        assertEquals(ContactState.ACTIVE, coach.p2.sync.connections(anna).singleOrNull()!!.state)
    }

    @Test
    fun leavingTurnsTheStudentOffAndTheCoachSeesLeft() = runTest {
        val (coach, student) = connected()
        val anna = coach.p2.sync.contacts().single().deviceId
        assertEquals(P2Service.TurnOffResult.DONE, student.p2.leaveCoach())
        assertNull(student.p2.identity.state())
        assertTrue(student.p2.sync.contacts().isEmpty())
        assertTrue(anna !in relay.devices)
        coach.p2.sync.poll()
        assertEquals(ContactState.LEFT, coach.p2.sync.connections(anna).singleOrNull()!!.state)
    }

    @Test
    fun removingAStudentMarksTheCoachGoneOnTheStudentsPhone() = runTest {
        val (coach, student) = connected()
        val anna = coach.p2.sync.contacts().single().deviceId
        assertTrue(coach.p2.sharing.removeStudent(anna))
        assertTrue(coach.p2.sync.contacts().isEmpty())
        student.p2.sync.poll()
        val maria = student.p2.sharing.coach()!!
        assertEquals(ContactState.GONE, maria.state)
        // Nothing more to poll for.
        assertTrue(!student.p2.sync.wantsPolling())
        assertEquals(P2Service.TurnOffResult.DONE, student.p2.leaveCoach())
        assertNull(student.p2.identity.state())
    }

    @Test
    fun inviteAgainReplacesTheOldRow() = runTest {
        val (coach, _) = connected()
        val old = coach.p2.sync.contacts().single().deviceId
        coach.database.p2Queries.setContactState(ContactState.BROKEN.wire, 0, 0, old, "student")
        val again = assertIs<P2Invites.Created.Done>(coach.p2.invites.create(replaces = old)).invite
        val newPhone = phone()
        val read = assertIs<P2Invites.Read.Ok>(newPhone.p2.invites.read(again.token.link))
        newPhone.p2.invites.accept(read, "Anna", AccessLevel.TOTALS, false)
        coach.p2.sync.poll()
        val rows = coach.p2.sync.contacts()
        assertEquals(1, rows.size)
        assertEquals(newPhone.p2.identity.state()!!.deviceId, rows.single().deviceId)
    }
}
