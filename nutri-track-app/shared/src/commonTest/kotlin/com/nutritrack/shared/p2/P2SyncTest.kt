package com.nutritrack.shared.p2

import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.app.FoodMode
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.p2.envelope.MessageType
import com.nutritrack.shared.p2.envelope.PlanReceivedBody
import com.nutritrack.shared.p2.identity.MemorySeedVault
import com.nutritrack.shared.support.FakeRelay
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.inMemoryDriver
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/** The outbox, the poll and the privacy gate of the relay (P2-DESIGN.md §5), with two phones on a [FakeRelay]. */
class P2SyncTest {
    private val relay = FakeRelay()
    private val clock = MutableClock()

    private fun phone(vault: MemorySeedVault = MemorySeedVault()): NutriCore =
        NutriCore(createDatabase(inMemoryDriver()), relay.access(), clock, { TimeZone.of("America/New_York") }, seedVault = vault)

    /** The coach (coach mode on) and the student, each in the other's contacts, as after an accepted invite. */
    private suspend fun connected(): Pair<NutriCore, NutriCore> {
        val coach = phone()
        val student = phone()
        val c = coach.p2.identity.create("Maria", coachMode = true)
        val s = student.p2.identity.create("Anna", coachMode = false)
        val now = clock.now().toEpochMilliseconds()
        coach.database.p2Queries.upsertContact(s.deviceId, "student", "Anna", s.signPublic, s.boxPublic, "totals", 0, "active", now, now, 0, null, null, null)
        student.database.p2Queries.upsertContact(c.deviceId, "coach", "Maria", c.signPublic, c.boxPublic, "totals", 0, "active", now, now, 0, null, null, null)
        // Both are known to the relay (in the app the coach registers when making the invite, the student on accepting).
        coach.p2.sync.poll()
        student.p2.sync.poll()
        relay.seen.clear()
        return coach to student
    }

    @Test
    fun withCoachModeOffAndNoCoachTheRelayIsNeverCalled() = runTest {
        val phone = phone()
        assertEquals(PollReport(skipped = true), phone.p2.sync.poll())
        // An identity alone (coach mode not confirmed yet) is not enough either.
        phone.p2.identity.create(null, coachMode = false)
        assertEquals(PollReport(skipped = true), phone.p2.sync.poll())
        assertTrue(relay.seen.isEmpty(), "requests: ${relay.seen}")
        assertTrue(!phone.p2.sync.wantsPolling())
    }

    @Test
    fun offlineOnlyModeBlocksTheRelayToo() = runTest {
        val (coach, _) = connected()
        coach.setFoodMode(FoodMode.OFFLINE_ONLY)
        coach.p2.sync.forgetSession()
        val report = coach.p2.sync.poll()
        assertEquals("OFFLINE_ONLY", report.failure)
        assertTrue(relay.seen.isEmpty(), "requests: ${relay.seen}")
    }

    @Test
    fun aMessageGoesFromOnePhoneToTheOther() = runTest {
        val (coach, student) = connected()
        val got = mutableListOf<Incoming>()
        coach.p2.sync.register(MessageType.PLAN_RECEIVED) { got.add(it) }
        val coachContact = student.p2.sync.contacts().single()
        // A long marker: two letters turn up by chance in a kilobyte of ciphertext about once in sixty runs.
        val planId = "plan-7c1e5a90-marker"
        assertNotNull(student.p2.sync.enqueue(coachContact, MessageType.PLAN_RECEIVED, PlanReceivedBody.serializer(), PlanReceivedBody(planId, 2)))
        assertEquals(1, student.p2.sync.poll().sent)
        // The server holds only padded ciphertext.
        val stored = relay.mailbox.single()
        assertTrue(!B64.decode(stored.body).decodeToString(throwOnInvalidSequence = false).contains(planId))
        assertEquals(40, B64.decode(stored.body).size % 1024)

        assertEquals(1, coach.p2.sync.poll().received)
        assertEquals(PlanReceivedBody(planId, 2), got.single().body(PlanReceivedBody.serializer()))
        assertEquals("Anna", got.single().contact?.name)
        assertTrue(relay.mailbox.isEmpty(), "acked messages are deleted")
        assertNotNull(coach.p2.sync.contacts().single().lastReceivedAt)
        assertNotNull(student.p2.sync.contacts().single().lastSentAt)
    }

    @Test
    fun aMessageIsProcessedOnce() = runTest {
        val (coach, student) = connected()
        var count = 0
        coach.p2.sync.register(MessageType.PLAN_RECEIVED) { count++ }
        student.p2.sync.enqueue(student.p2.sync.contacts().single(), MessageType.PLAN_RECEIVED, PlanReceivedBody.serializer(), PlanReceivedBody("p", 1))
        student.p2.sync.poll()
        // The relay delivers the same envelope twice (a replay).
        val original = relay.mailbox.single()
        relay.mailbox.add(FakeRelay.Stored(original.id + 100, original.to, original.from, original.body))
        val report = coach.p2.sync.poll()
        assertEquals(1, count)
        assertEquals(1, report.received)
        assertEquals(1, report.dropped)
    }

    @Test
    fun aStrangerCannotSendAndForgedEnvelopesAreDropped() = runTest {
        val (coach, _) = connected()
        val stranger = phone()
        val keys = stranger.p2.identity.create(null, coachMode = true)
        val coachId = coach.p2.identity.state()!!.deviceId
        var handled = 0
        coach.p2.sync.register(MessageType.PLAN_RECEIVED) { handled++ }
        // The stranger knows the coach's keys (they are public) and sends a well-formed envelope.
        val coachKeys = coach.p2.identity.keys()!!.public
        val now = clock.now().toEpochMilliseconds()
        stranger.database.p2Queries.upsertContact(coachId, "coach", "x", coachKeys.signKey, coachKeys.boxKey, "full", 0, "active", now, now, 0, null, null, null)
        stranger.p2.sync.enqueue(stranger.p2.sync.contacts().single(), MessageType.PLAN_RECEIVED, PlanReceivedBody.serializer(), PlanReceivedBody("x", 1))
        stranger.p2.sync.poll()
        relay.mailbox.add(FakeRelay.Stored(999, coachId, keys.deviceId, B64.encode(ByteArray(2048) { 1 })))
        val report = coach.p2.sync.poll()
        assertEquals(0, handled)
        assertEquals(2, report.dropped)
        assertTrue(relay.mailbox.isEmpty())
    }

    @Test
    fun theOutboxRetriesWithBackoffWhenTheServerIsDown() = runTest {
        val (coach, student) = connected()
        var count = 0
        coach.p2.sync.register(MessageType.PLAN_RECEIVED) { count++ }
        student.p2.sync.enqueue(student.p2.sync.contacts().single(), MessageType.PLAN_RECEIVED, PlanReceivedBody.serializer(), PlanReceivedBody("p", 1))
        relay.down = true
        assertEquals("UNREACHABLE", student.p2.sync.poll().failure)
        relay.down = false
        // Not due yet: nothing is sent.
        assertEquals(0, student.p2.sync.poll().sent)
        clock.advance(1.minutes)
        assertEquals(1, student.p2.sync.poll().sent)
        coach.p2.sync.poll()
        assertEquals(1, count)
    }

    @Test
    fun anExpiredTokenIsRenewedOnce() = runTest {
        val (coach, student) = connected()
        student.p2.sync.poll()
        relay.expireTokens()
        student.p2.sync.enqueue(student.p2.sync.contacts().single(), MessageType.PLAN_RECEIVED, PlanReceivedBody.serializer(), PlanReceivedBody("p", 1))
        assertEquals(1, student.p2.sync.poll().sent)
        assertNull(coach.p2.sync.poll().failure)
    }

    @Test
    fun aContactThatTurnedOffIsMarkedGone() = runTest {
        val (coach, student) = connected()
        assertEquals(P2Service.TurnOffResult.DONE, coach.p2.turnOff())
        assertNull(coach.p2.identity.state())
        assertTrue(coach.p2.sync.contacts().isEmpty())
        assertTrue(relay.devices.size == 1, "only the student is left on the server")
        // The student received remove_student; no handler yet in this test, but a later message to the coach fails.
        student.p2.sync.enqueue(student.p2.sync.contacts().single(), MessageType.PLAN_RECEIVED, PlanReceivedBody.serializer(), PlanReceivedBody("p", 1))
        student.p2.sync.poll()
        assertEquals(ContactState.GONE, student.p2.sync.contacts().single().state)
        assertEquals(0, student.database.p2Queries.outboxCount().executeAsOne())
    }

    @Test
    fun turningOffNeedsTheServer() = runTest {
        val (coach, _) = connected()
        coach.p2.sync.poll()
        relay.down = true
        assertEquals(P2Service.TurnOffResult.UNREACHABLE, coach.p2.turnOff())
        assertNotNull(coach.p2.identity.state(), "nothing changes on the phone when the server could not delete the ID")
        relay.down = false
        coach.setFoodMode(FoodMode.OFFLINE_ONLY)
        assertEquals(P2Service.TurnOffResult.OFFLINE_ONLY, coach.p2.turnOff())
    }

    @Test
    fun theSeedStaysInTheVaultAndTheDeviceIdMustMatch() = runTest {
        val vault = MemorySeedVault()
        val phone = phone(vault)
        val keys = phone.p2.identity.create(null, coachMode = true)
        assertEquals(keys.deviceId, phone.p2.identity.keys()!!.deviceId)
        // Another seed in the vault (not this identity's): no keys.
        vault.clear()
        vault.save(ByteArray(16) { 9 })
        val other = phone(vault)
        assertNull(other.p2.identity.keys())
        // The phrase of the identity puts the right seed back.
        other.database.p2Queries.insertIdentity(keys.deviceId, keys.signPublic, keys.boxPublic, 0, 1, null)
        assertEquals(P2Identity.PhraseResult.OTHER_IDENTITY, other.p2.identity.restore(KeyDerivation9.phrase))
        assertEquals(P2Identity.PhraseResult.RESTORED, other.p2.identity.restore(keys.phrase.joinToString(" ")))
        assertEquals(keys.deviceId, other.p2.identity.keys()!!.deviceId)
        assertEquals(P2Identity.PhraseResult.INVALID, other.p2.identity.restore("not a phrase"))
    }

    @Test
    fun confirmingThreeWordsOfThePhrase() = runTest {
        val phone = phone()
        val keys = phone.p2.identity.create(null, coachMode = false)
        val words = keys.phrase
        assertTrue(phone.p2.identity.confirmWords(mapOf(0 to words[0], 5 to words[5].uppercase(), 11 to words[11].take(4))))
        assertTrue(!phone.p2.identity.confirmWords(mapOf(0 to words[1], 5 to words[5], 11 to words[11])))
        assertTrue(!phone.p2.identity.confirmWords(emptyMap()))
        phone.p2.identity.markPhraseConfirmed()
        phone.p2.identity.setCoachMode(true)
        assertTrue(!phone.p2.identity.recheckDue())
        clock.advance(P2Identity.RECHECK_EVERY)
        assertTrue(phone.p2.identity.recheckDue())
        phone.p2.identity.snoozeRecheck()
        assertTrue(!phone.p2.identity.recheckDue())
    }

    private object KeyDerivation9 {
        /** The phrase of the seed 09 09 … 09. */
        val phrase: String get() = com.nutritrack.shared.p2.identity.Bip39.toWords(ByteArray(16) { 9 }).joinToString(" ")
    }
}
