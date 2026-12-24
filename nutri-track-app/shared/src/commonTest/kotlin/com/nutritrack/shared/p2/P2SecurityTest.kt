package com.nutritrack.shared.p2

import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.diary.input.ParsedInput
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.p2.envelope.AccessLevel
import com.nutritrack.shared.p2.envelope.InvitePayload
import com.nutritrack.shared.p2.envelope.MessageType
import com.nutritrack.shared.p2.envelope.PlanReceivedBody
import com.nutritrack.shared.p2.envelope.PlanWithdrawBody
import com.nutritrack.shared.p2.identity.KeyDerivation
import com.nutritrack.shared.p2.identity.MemorySeedVault
import com.nutritrack.shared.p2.invite.InviteToken
import com.nutritrack.shared.support.FakeRelay
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.inMemoryDriver
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** The fixes of the security review of the app's P2 core (#53): one test or more per finding. */
class P2SecurityTest {
    private val relay = FakeRelay()
    private val clock = MutableClock(Instant.parse("2026-12-17T17:00:00Z"))
    private val today = LocalDate(2026, 12, 17)
    private val zone = TimeZone.of("America/New_York")

    private fun phone(vault: MemorySeedVault = MemorySeedVault()): NutriCore =
        NutriCore(createDatabase(inMemoryDriver()), relay.access(), clock, { zone }, seedVault = vault)

    /** The same installation started again (same database and vault), as after the app was closed. */
    private fun NutriCore.restarted(vault: MemorySeedVault): NutriCore = NutriCore(database, relay.access(), clock, { zone }, seedVault = vault)

    private suspend fun coach(): NutriCore = phone().also {
        it.p2.identity.create("Maria", coachMode = false)
        it.p2.identity.markPhraseConfirmed()
        it.p2.identity.setCoachMode(true)
    }

    /** Coach Maria and student Anna, connected through a real invite. */
    private suspend fun connected(studentVault: MemorySeedVault = MemorySeedVault()): Triple<NutriCore, NutriCore, String> {
        val coach = coach()
        val invite = assertIs<P2Invites.Created.Done>(coach.p2.invites.create()).invite
        val student = phone(studentVault)
        val read = assertIs<P2Invites.Read.Ok>(student.p2.invites.read(invite.token.link))
        assertEquals(P2Invites.Accepted.Done, student.p2.invites.accept(read, "Anna", AccessLevel.TOTALS, recipes = false))
        coach.p2.sync.poll()
        return Triple(coach, student, student.p2.identity.state()!!.deviceId)
    }

    private suspend fun NutriCore.confirm(planId: String): String? =
        p2.sync.enqueue(p2.sync.contacts().single(), MessageType.PLAN_RECEIVED, PlanReceivedBody.serializer(), PlanReceivedBody(planId, 1))

    // 5: Keystore --------------------------------------------------------------------------------------------------

    @Test
    fun aSeedThatCannotBeReadStopsEverythingButIsNeverReplaced() = runTest {
        val vault = MemorySeedVault()
        val (_, student, anna) = connected(vault)
        // The Keystore fails at the next start: the file is there, it does not decrypt.
        vault.unreadable = true
        val phone = student.restarted(vault)
        assertNull(phone.p2.identity.keys())
        assertTrue(phone.p2.checkKeys())
        val state = phone.p2.identity.state()!!
        assertTrue(state.keysMissing)
        assertEquals(anna, state.deviceId, "the identity is the same")
        assertTrue(vault.exists(), "the seed is kept")
        assertEquals(ContactState.ACTIVE, phone.p2.sync.contacts().single().state, "a student without a phrase is not broken by a read error")
        assertFalse(phone.p2.sync.relayAllowed())
        assertTrue(phone.p2.sync.poll().skipped)
        // Nothing makes a new identity over it.
        assertFailsWith<P2Identity.IdentityExistsException> { phone.p2.identity.create("Anna", coachMode = true) }
        assertNull(phone.p2.identity.ensure("Anna"))
        assertEquals(anna, phone.p2.identity.state()!!.deviceId)

        // The Keystore works again at the next start: the same keys, and the connection goes on.
        vault.unreadable = false
        val again = student.restarted(vault)
        assertFalse(again.p2.checkKeys())
        assertFalse(again.p2.identity.state()!!.keysMissing)
        assertEquals(anna, again.p2.identity.keys()!!.deviceId)
        assertNull(again.p2.sync.poll().failure)
    }

    @Test
    fun noIdentityIsMadeOverAnExistingRowOrSeed() = runTest {
        val vault = MemorySeedVault()
        val phone = phone(vault)
        val keys = phone.p2.identity.create(null, coachMode = true)
        assertFailsWith<P2Identity.IdentityExistsException> { phone.p2.identity.create(null, coachMode = true) }
        assertEquals(keys.deviceId, phone.p2.identity.ensure(null)!!.deviceId)
        // A seed without a row (left by a crash): no new identity over it either.
        phone.database.p2Queries.deleteIdentity()
        assertFailsWith<P2Identity.IdentityExistsException> { phone.p2.identity.create(null, coachMode = true) }
        // Starting over is the user's choice: turning off forgets both, and then a new identity can be made.
        phone.database.p2Queries.insertIdentity(keys.deviceId, keys.signPublic, keys.boxPublic, 0, 1, null)
        assertEquals(P2Service.TurnOffResult.DONE, phone.p2.turnOff())
        assertFalse(vault.exists())
        assertNotNull(phone.p2.identity.create(null, coachMode = true))
    }

    // 6: processed in the handler's transaction; a failing handler drops only its message ----------------------------

    @Test
    fun aMessageWithAnInvalidBodyIsDroppedAndAckedAndTheRestGoOn() = runTest {
        val (coach, student, _) = connected()
        val applied = mutableListOf<String>()
        coach.p2.sync.register(MessageType.PLAN_RECEIVED) { m ->
            val body = m.body(PlanReceivedBody.serializer())
            coach.database.p2Queries.insertTemplate("t-${body.planId}", body.planId, "{}", 0, 0)
            require(body.planId != "bad") { "does not validate" }
            applied.add(body.planId)
        }
        val bad = student.confirm("bad")!!
        // A body that does not decode at all, from the same (signed) sender.
        student.p2.sync.enqueue(student.p2.sync.contacts().single(), MessageType.PLAN_RECEIVED,
            kotlinx.serialization.json.JsonObject(mapOf("planId" to kotlinx.serialization.json.JsonPrimitive(7))))
        student.confirm("good")
        student.p2.sync.poll()

        val report = coach.p2.sync.poll()
        assertNull(report.failure, "the poll goes on")
        assertEquals(1, report.received)
        assertEquals(2, report.dropped)
        assertEquals(0, report.held)
        assertEquals(listOf("good"), applied)
        assertTrue(relay.mailbox.isEmpty(), "all are acked")
        assertNull(coach.database.p2Queries.template("t-bad").executeAsOneOrNull(), "the handler's writes are rolled back")
        assertNotNull(coach.database.p2Queries.template("t-good").executeAsOneOrNull())
        assertFalse(coach.database.p2Queries.isProcessed(bad).executeAsOne(), "marked processed only together with the handler")
    }

    @Test
    fun aMessageWhoseHandlerFailsOtherwiseIsNotAckedAndComesAgain() = runTest {
        val (coach, student, _) = connected()
        val applied = mutableListOf<String>()
        var databaseDown = true
        coach.p2.sync.register(MessageType.PLAN_RECEIVED) { m ->
            val planId = m.body(PlanReceivedBody.serializer()).planId
            coach.database.p2Queries.insertTemplate("t-$planId", planId, "{}", 0, 0)
            if (databaseDown) error("disk I/O error") // as a database error would
            applied.add(planId)
        }
        val first = student.confirm("first")!!
        student.confirm("second")
        student.p2.sync.poll()

        val report = coach.p2.sync.poll()
        assertNull(report.failure)
        assertEquals(0, report.received)
        assertEquals(0, report.dropped)
        assertEquals(1, report.held, "the page stops at the failed message")
        assertEquals(2, relay.mailbox.size, "neither is acked")
        val failedId = relay.mailbox.first().id
        assertEquals(1, coach.database.p2Queries.failures(failedId).executeAsOne())
        assertNull(coach.database.p2Queries.template("t-first").executeAsOneOrNull(), "rolled back")
        assertFalse(coach.database.p2Queries.isProcessed(first).executeAsOne())
        assertTrue(applied.isEmpty())

        databaseDown = false
        val next = coach.p2.sync.poll()
        assertEquals(2, next.received)
        assertEquals(0, next.held)
        assertEquals(listOf("first", "second"), applied, "in order, at the next poll")
        assertTrue(relay.mailbox.isEmpty())
        assertNull(coach.database.p2Queries.failures(failedId).executeAsOneOrNull(), "its failure count is gone")
    }

    @Test
    fun aMessageThatFailsFivePollsInARowIsDroppedAndCounted() = runTest {
        val (coach, student, _) = connected()
        val applied = mutableListOf<String>()
        coach.p2.sync.register(MessageType.PLAN_RECEIVED) { m ->
            val planId = m.body(PlanReceivedBody.serializer()).planId
            if (planId == "poison") error("a handler bug")
            applied.add(planId)
        }
        student.confirm("poison")
        student.confirm("good")
        student.p2.sync.poll()

        repeat(P2Sync.MAX_FAILURES.toInt() - 1) {
            val report = coach.p2.sync.poll()
            assertEquals(1, report.held, "poll ${it + 1}")
            assertEquals(2, relay.mailbox.size)
        }
        val fifth = coach.p2.sync.poll()
        assertEquals(0, fifth.held)
        assertEquals(1, fifth.dropped, "dropped after the fifth failed poll")
        assertEquals(1, fifth.received, "and the rest of the page goes on")
        assertEquals(listOf("good"), applied)
        assertTrue(relay.mailbox.isEmpty())
    }

    // 7: one state gate --------------------------------------------------------------------------------------------

    @Test
    fun aContactThatEndedTheConnectionCanOnlyAcceptANewInvite() = runTest {
        val (coach, student, anna) = connected()
        var handled = 0
        coach.p2.sync.register(MessageType.PLAN_RECEIVED) { handled++ }
        // On the coach's phone Anna left (as after her `leave_coach`); her old phone keeps sending.
        coach.database.p2Queries.setContactState(ContactState.LEFT.wire, clock.now().toEpochMilliseconds(), 0, anna, "student")
        student.diary.logQuickAdd(ParsedInput.QuickAdd(450.0, 20.0, 10.0, 30.0), Meal.LUNCH, today)
        student.confirm("p")
        student.p2.sync.poll()
        val report = coach.p2.sync.poll()
        assertEquals(0, report.received)
        assertTrue(report.dropped >= 2, "day_sync and plan_received are dropped")
        assertEquals(0, handled)
        assertNull(coach.p2.days.day(anna, today))

        // A new invite from the coach is the way back: its accept is let through.
        val invite = assertIs<P2Invites.Created.Done>(coach.p2.invites.create()).invite
        val read = assertIs<P2Invites.Read.Ok>(student.p2.invites.read(invite.token.link))
        assertEquals(P2Invites.Accepted.Done, student.p2.invites.accept(read, "Anna", AccessLevel.TOTALS, recipes = false))
        coach.p2.sync.poll()
        assertEquals(ContactState.ACTIVE, coach.p2.sync.connections(anna).singleOrNull()!!.state)
    }

    // 8: replay ----------------------------------------------------------------------------------------------------

    @Test
    fun aMessageOlderThanTheConnectionIsDropped() = runTest {
        val (coach, student, _) = connected()
        var handled = 0
        // A type that a coach sends its student (one that only a student sends is dropped before the handler).
        student.p2.sync.register(MessageType.PLAN_WITHDRAW) { handled++ }
        val anna = coach.p2.sync.contacts().single()
        // Stamped two hours before the student accepted (a replayed envelope of an earlier connection).
        clock.instant -= 2.hours
        coach.p2.sync.enqueue(anna, MessageType.PLAN_WITHDRAW, PlanWithdrawBody.serializer(), PlanWithdrawBody("old", 1))
        clock.instant += 2.hours
        // Within the clock allowance: a phone whose clock is a few minutes behind.
        clock.instant -= 10.minutes
        coach.p2.sync.enqueue(anna, MessageType.PLAN_WITHDRAW, PlanWithdrawBody.serializer(), PlanWithdrawBody("skewed", 1))
        clock.instant += 10.minutes
        coach.p2.sync.poll()
        val report = student.p2.sync.poll()
        assertEquals(1, report.received)
        assertEquals(1, report.dropped)
        assertEquals(1, handled)
    }

    @Test
    fun aMessageOlderThanTheRememberedIdsIsDropped() = runTest {
        val (coach, student, _) = connected()
        var handled = 0
        coach.p2.sync.register(MessageType.PLAN_RECEIVED) { handled++ }
        student.confirm("a")
        student.p2.sync.poll()
        clock.advance(P2Sync.REPLAY_WINDOW - 1.minutes)
        student.confirm("b")
        student.p2.sync.poll()
        clock.advance(2.minutes)
        // "a" is older than the window of processed ids now (minus a day): it could be a replay that dedupe forgot.
        val report = coach.p2.sync.poll()
        assertEquals(1, report.received)
        assertEquals(1, report.dropped)
        assertEquals(1, handled)
        assertEquals(P2Sync.PROCESSED_KEPT - 1.days, P2Sync.REPLAY_WINDOW)
    }

    @Test
    fun aMessageFromTheFutureIsDroppedAndAnIdIsKeptAsLongAsItsMessageCouldBeAccepted() = runTest {
        val (coach, student, _) = connected()
        var handled = 0
        coach.p2.sync.register(MessageType.PLAN_RECEIVED) { handled++ }
        val start = clock.instant
        // The student's clock runs ahead: 11 minutes is too far, 9 minutes is let through.
        clock.instant = start + 11.minutes
        student.confirm("too-early")
        student.p2.sync.poll()
        clock.instant = start + 9.minutes
        val soon = student.confirm("soon")!!
        student.p2.sync.poll()
        clock.instant = start
        val report = coach.p2.sync.poll()
        assertEquals(1, report.received)
        assertEquals(1, report.dropped)
        assertEquals(1, handled)

        // Its id is kept until PROCESSED_KEPT after its `sent`, not after it was processed: while a replay of it
        // could still pass the replay window.
        clock.instant = start + P2Sync.PROCESSED_KEPT + 5.minutes
        coach.p2.sync.poll()
        assertTrue(coach.database.p2Queries.isProcessed(soon).executeAsOne())
        clock.instant = start + P2Sync.PROCESSED_KEPT + 10.minutes
        coach.p2.sync.poll()
        assertFalse(coach.database.p2Queries.isProcessed(soon).executeAsOne())
        assertEquals(10.minutes, P2Sync.FUTURE_SLACK)
    }

    // 9: the invite's coach id belongs to its key ------------------------------------------------------------------

    @Test
    fun anInviteWhoseCoachIdIsNotItsKeysIsRefused() = runTest {
        Sodium.ready()
        val a = KeyDerivation.fromSeed(ByteArray(16) { 1 })
        val b = KeyDerivation.fromSeed(ByteArray(16) { 2 })
        val token = InviteToken.random()
        val good = InvitePayload(coach = a.deviceId, signKey = B64.encode(a.signPublic), boxKey = B64.encode(a.boxPublic), name = "Maria", created = 0)
        assertEquals(a.deviceId, token.openPayload(token.sealPayload(good))?.coach)
        assertNull(token.openPayload(token.sealPayload(good.copy(coach = b.deviceId))))
        assertNull(token.openPayload(token.sealPayload(good.copy(signKey = B64.encode(b.signPublic)))))
        assertNull(token.openPayload(token.sealPayload(good.copy(signKey = "not a key"))))
    }

    // 10: no invite tokens in the backup ---------------------------------------------------------------------------

    @Test
    fun openInvitesAreNotInTheBackupAndARestoreCancelsThem() = runTest {
        val coach = coach()
        val phrase = coach.p2.identity.keys()!!.phrase.joinToString(" ")
        val invite = assertIs<P2Invites.Created.Done>(coach.p2.invites.create()).invite
        val json = coach.backup.exportJson()
        assertFalse(invite.token.text in json, "the token is not in the file")
        assertTrue(invite.inviteId in json, "the invite itself is")

        val restored = phone().also { it.backup.restore(it.backup.read(json)) }
        assertTrue(restored.p2.invites.pending().isEmpty(), "it shows as expired")
        assertNull(restored.p2.invites.pending(invite.inviteId))
        assertTrue(invite.inviteId in relay.invites, "still open on the server until the restored phone can reach it")
        assertTrue(restored.p2.checkKeys())
        assertEquals(P2Identity.PhraseResult.RESTORED, restored.p2.restoreWithPhrase(phrase))
        assertFalse(invite.inviteId in relay.invites, "cancelled on the server by the restore's poll")
        assertEquals(P2Invites.STATE_CANCELLED, restored.database.p2Queries.invite(invite.inviteId).executeAsOne().state)
        // Nobody can use the link any more.
        val student = phone()
        assertEquals(P2Invites.Read.Gone, student.p2.invites.read(invite.token.link))
    }

    @Test
    fun aRestoredInviteThatCouldNotBeCancelledIsCancelledAtTheNextPoll() = runTest {
        val coach = coach()
        val phrase = coach.p2.identity.keys()!!.phrase.joinToString(" ")
        val invite = assertIs<P2Invites.Created.Done>(coach.p2.invites.create()).invite
        val restored = phone().also { it.backup.restore(it.backup.read(coach.backup.exportJson())) }
        restored.p2.checkKeys()
        relay.down = true
        assertEquals(P2Identity.PhraseResult.RESTORED, restored.p2.restoreWithPhrase(phrase))
        assertTrue(invite.inviteId in relay.invites)
        relay.down = false
        assertNull(restored.p2.sync.poll().failure)
        assertFalse(invite.inviteId in relay.invites)
    }
}
