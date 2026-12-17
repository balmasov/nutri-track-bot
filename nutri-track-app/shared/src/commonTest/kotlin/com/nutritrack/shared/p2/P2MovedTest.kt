package com.nutritrack.shared.p2

import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.diary.input.ParsedInput
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.p2.envelope.AccessLevel
import com.nutritrack.shared.p2.identity.MemorySeedVault
import com.nutritrack.shared.support.FakeRelay
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.inMemoryDriver
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * One identity on two installations (P2-DESIGN.md §3.2 and §6, open question 38): the coach restores with the phrase
 * on a new phone while the old one still runs. The new one claims the identity; the old one is superseded, stops
 * polling and can claim it back ("Use it on this phone instead").
 */
class P2MovedTest {
    private val relay = FakeRelay()
    private val clock = MutableClock(Instant.parse("2026-12-16T17:00:00Z"))
    private val today = LocalDate(2026, 12, 16)

    private fun phone(): NutriCore =
        NutriCore(createDatabase(inMemoryDriver()), relay.access(), clock, { TimeZone.of("America/New_York") }, seedVault = MemorySeedVault())

    /** Coach Maria (phone A) and student Anna, who shares daily totals. */
    private suspend fun connected(): Triple<NutriCore, NutriCore, String> {
        val coach = phone()
        coach.p2.identity.create("Maria", coachMode = false)
        coach.p2.identity.markPhraseConfirmed()
        coach.p2.identity.setCoachMode(true)
        val invite = assertIs<P2Invites.Created.Done>(coach.p2.invites.create()).invite
        val student = phone()
        val read = assertIs<P2Invites.Read.Ok>(student.p2.invites.read(invite.token.link))
        assertEquals(P2Invites.Accepted.Done, student.p2.invites.accept(read, "Anna", AccessLevel.TOTALS, recipes = false))
        coach.p2.sync.poll()
        return Triple(coach, student, student.p2.identity.state()!!.deviceId)
    }

    /** Phone B: the coach's backup restored on a new installation, then the phrase entered. */
    private suspend fun restoredWithPhrase(old: NutriCore): NutriCore {
        val phrase = old.p2.identity.keys()!!.phrase.joinToString(" ")
        val restored = phone().also { it.backup.restore(it.backup.read(old.backup.exportJson())) }
        assertTrue(restored.p2.checkKeys())
        assertEquals(P2Identity.PhraseResult.RESTORED, restored.p2.restoreWithPhrase(phrase))
        return restored
    }

    @Test
    fun theOldPhoneIsSupersededStopsAndCanClaimTheConnectionBack() = runTest {
        val (a, student, anna) = connected()
        val maria = a.p2.identity.state()!!.deviceId
        assertNotNull(relay.installations[maria], "the first login set A as the active installation")
        assertNull(a.p2.movedAt())

        val b = restoredWithPhrase(a)
        assertEquals(maria, b.p2.identity.state()!!.deviceId)
        assertNull(b.p2.movedAt())
        assertFalse(b.p2.sync.installation.claimPending(), "the claim went with the restore's poll")

        // A still runs: its token is gone, its next login is refused, and it stops.
        val refused = a.p2.sync.poll()
        assertEquals("409 superseded", refused.failure)
        assertNotNull(a.p2.movedAt())
        assertFalse(a.p2.sync.relayAllowed())
        assertTrue(a.p2.sync.poll().skipped, "no more polling on the old phone")
        val seenBefore = relay.seen.size
        a.p2.sync.poll()
        assertEquals(seenBefore, relay.seen.size, "not one request")

        // Anna's days go to the active phone only (B asked for all of them again after the restore).
        student.diary.logQuickAdd(ParsedInput.QuickAdd(450.0, 20.0, 10.0, 30.0), Meal.LUNCH, today)
        student.p2.sync.poll()
        b.p2.sync.poll()
        assertEquals(450.0, b.p2.days.day(anna, today)?.kcal)
        assertNull(a.p2.days.day(anna, today))

        // "Use it on this phone instead" on A: A claims back, asks Anna again, and B is the superseded one now.
        val claimed = a.p2.useOnThisPhone()
        assertNull(claimed.failure)
        assertNull(a.p2.movedAt())
        student.p2.sync.poll()
        a.p2.sync.poll()
        assertEquals(450.0, a.p2.days.day(anna, today)?.kcal, "the student re-sent everything")
        assertEquals("409 superseded", b.p2.sync.poll().failure)
        assertNotNull(b.p2.movedAt())
    }

    @Test
    fun aClaimThatCouldNotBeSentWaitsForTheNextPoll() = runTest {
        val (a, _, _) = connected()
        val b = restoredWithPhrase(a)
        a.p2.sync.poll()
        assertNotNull(a.p2.movedAt())

        relay.down = true
        assertNotNull(a.p2.useOnThisPhone().failure)
        assertNull(a.p2.movedAt(), "the claim is pending: not shown as moved")
        assertTrue(a.p2.sync.relayAllowed())
        relay.down = false
        assertNull(a.p2.sync.poll().failure)
        assertFalse(a.p2.sync.installation.claimPending())
        assertEquals("409 superseded", b.p2.sync.poll().failure)
    }

    @Test
    fun turningOffASupersededPhoneLeavesTheIdentityToTheOtherPhone() = runTest {
        val (a, student, anna) = connected()
        val maria = a.p2.identity.state()!!.deviceId
        val b = restoredWithPhrase(a)
        a.p2.sync.poll()

        assertEquals(P2Service.TurnOffResult.DONE, a.p2.turnOff())
        assertNull(a.p2.identity.state())
        assertNull(a.p2.movedAt())
        assertTrue(maria in relay.devices, "the server keeps the device for B")
        student.p2.sync.poll()
        assertNull(b.p2.sync.poll().failure)
        assertEquals(ContactState.ACTIVE, b.p2.sync.contact(anna)!!.state, "nobody told Anna anything")
        assertEquals(ContactState.ACTIVE, student.p2.sync.contacts().single().state)

        // A new identity on A later is not superseded by the old one's state.
        a.p2.identity.create("Maria", coachMode = true)
        assertNull(a.p2.movedAt())
    }

    @Test
    fun theInstallationIdIsNeverInABackupAndEachInstallationHasItsOwn() = runTest {
        val (a, _, _) = connected()
        val id = a.p2.sync.installation.id()
        val json = a.backup.exportJson()
        assertFalse(B64.encode(id) in json)
        assertFalse(json.contains("installation"), "no p2_installation rows in the backup")
        val restored = phone().also { it.backup.restore(it.backup.read(json)) }
        Sodium.ready()
        assertFalse(restored.p2.sync.installation.id().contentEquals(id))
        assertTrue(a.p2.sync.installation.id().contentEquals(id), "stable on its installation")
    }

    @Test
    fun aStudentPhoneIsSupersededTheSameWay() = runTest {
        val (coach, student, _) = connected()
        // A student normally has no phrase to enter; one who confirmed it (to turn coach features on later) has.
        student.p2.identity.markPhraseConfirmed()
        val phrase = student.p2.identity.keys()!!.phrase.joinToString(" ")
        val copy = phone().also { it.backup.restore(it.backup.read(student.backup.exportJson())) }
        assertTrue(copy.p2.checkKeys())
        assertEquals(P2Identity.PhraseResult.RESTORED, copy.p2.restoreWithPhrase(phrase))
        assertEquals("409 superseded", student.p2.sync.poll().failure)
        assertNotNull(student.p2.movedAt())
        assertNull(coach.p2.sync.poll().failure)
    }
}
