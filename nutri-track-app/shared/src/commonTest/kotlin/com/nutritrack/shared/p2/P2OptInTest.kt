package com.nutritrack.shared.p2

import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.app.FoodMode
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.p2.identity.MemorySeedVault
import com.nutritrack.shared.support.FakeRelay
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.inMemoryDriver
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days

/**
 * Turning coach features on and off as the Coach and sharing screens do it (UX 6.3–6.5): keys first, the phrase
 * confirmed, then coach mode; nothing reaches the relay before coach mode is on.
 */
class P2OptInTest {
    private val relay = FakeRelay()
    private val clock = MutableClock()
    private val vault = MemorySeedVault()
    private val phone: NutriCore =
        NutriCore(createDatabase(inMemoryDriver()), relay.access(), clock, { TimeZone.of("America/New_York") }, seedVault = vault)
    private val identity get() = phone.p2.identity

    private suspend fun confirmAll() {
        val words = identity.keys()!!.phrase
        assertTrue(identity.confirmWords(mapOf(0 to words[0], 5 to words[5], 11 to words[11])))
        identity.markPhraseConfirmed()
    }

    @Test
    fun noRequestUntilCoachModeIsOnAfterThePhrase() = runTest {
        identity.ensure(null)
        assertFalse(phone.p2.sync.wantsPolling())
        assertEquals(PollReport(skipped = true), phone.p2.sync.poll())

        // Wrong words: not confirmed, still nothing sent.
        assertFalse(identity.confirmWords(mapOf(0 to "zoo", 1 to "zoo", 2 to "zoo")))
        assertFalse(identity.state()!!.phraseConfirmed)
        confirmAll()
        assertEquals(PollReport(skipped = true), phone.p2.sync.poll())
        assertTrue(relay.seen.isEmpty(), "requests: ${relay.seen}")

        identity.setDisplayName("  Maria ")
        identity.setCoachMode(true)
        val state = identity.state()!!
        assertEquals("Maria", state.displayName)
        assertEquals(clock.now().toEpochMilliseconds(), state.createdAt)
        assertEquals(clock.now().toEpochMilliseconds(), state.phraseConfirmedAt)
        assertTrue(phone.p2.sync.wantsPolling())
    }

    @Test
    fun confirmWordsAcceptsPrefixesAndCapitals() = runTest {
        identity.ensure(null)
        val words = identity.keys()!!.phrase
        assertTrue(identity.confirmWords(mapOf(2 to words[2].take(4).uppercase(), 7 to " ${words[7]} ")))
    }

    @Test
    fun turningOffASetupThatNeverReachedTheServerNeedsNoServer() = runTest {
        identity.ensure(null)
        confirmAll()
        identity.setCoachMode(true)
        phone.setFoodMode(FoodMode.OFFLINE_ONLY)
        // Never registered: there is nothing to delete on the server, so offline-only does not block turning off.
        assertEquals(P2Service.TurnOffResult.DONE, phone.p2.turnOff())
        assertNull(identity.state())
        assertNull(vault.load())
        assertTrue(relay.seen.isEmpty(), "requests: ${relay.seen}")
    }

    @Test
    fun turningOffARegisteredCoachInOfflineOnlyChangesNothing() = runTest {
        identity.ensure(null)
        confirmAll()
        identity.setCoachMode(true)
        phone.p2.sync.poll() // registers
        assertTrue(identity.state()!!.registered)
        phone.setFoodMode(FoodMode.OFFLINE_ONLY)
        phone.p2.sync.forgetSession()
        assertEquals(P2Service.TurnOffResult.OFFLINE_ONLY, phone.p2.turnOff())
        assertNotNull(identity.state())
        assertNotNull(vault.load())

        phone.setFoodMode(FoodMode.ONLINE)
        assertEquals(P2Service.TurnOffResult.DONE, phone.p2.turnOff())
        assertNull(identity.state())
        assertTrue(relay.devices.isEmpty())
    }

    @Test
    fun theRecheckIsDueAfter30DaysAndCanBeSnoozedOrSwitchedOff() = runTest {
        identity.ensure(null)
        confirmAll()
        identity.setCoachMode(true)
        assertFalse(identity.recheckDue())
        clock.advance(30.days)
        assertTrue(identity.recheckDue())
        identity.snoozeRecheck()
        assertFalse(identity.recheckDue())
        clock.advance(7.days)
        assertTrue(identity.recheckDue())
        identity.setRecheckOn(false)
        assertFalse(identity.recheckDue())
        identity.setRecheckOn(true)
        confirmAll()
        assertFalse(identity.recheckDue())
    }
}
