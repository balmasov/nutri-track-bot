package com.nutritrack.shared.p2

import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.app.FoodMode
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.diary.input.ParsedInput
import com.nutritrack.shared.diary.model.DiaryEntry
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.goals.DailyGoals
import com.nutritrack.shared.p2.envelope.AccessLevel
import com.nutritrack.shared.p2.identity.MemorySeedVault
import com.nutritrack.shared.support.FakeRelay
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.inMemoryDriver
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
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
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Device sync next to coach features (P2-DESIGN.md §7.5): each can be turned off without the other, an identity made
 * for one is not taken for the other, and nothing is left behind. Linking itself is in [P2DevicesTest].
 */
class P2DeviceLifecycleTest {
    private val relay = FakeRelay()
    private val clock = MutableClock(Instant.parse("2026-12-16T17:00:00Z"))
    private val today = LocalDate(2026, 12, 16)

    private fun phone(vault: MemorySeedVault = MemorySeedVault()): NutriCore =
        NutriCore(createDatabase(inMemoryDriver()), relay.access(), clock, { TimeZone.of("America/New_York") }, seedVault = vault)
            .also { Fixtures.seed(it) }

    private val NutriCore.id get() = p2.identity.state()!!.deviceId

    private suspend fun NutriCore.shownCode(): String = assertIs<P2Devices.Code.Ready>(p2.devices.showCode()).text

    private suspend fun link(old: NutriCore, new: NutriCore, name: String = "Tablet", from: LocalDate? = null) {
        val scanned = assertIs<P2Devices.Scanned.Ok>(old.p2.devices.scanned(new.shownCode()))
        assertEquals(P2Devices.Linked.Done, old.p2.devices.link(scanned.code, name, "Phone", from))
        new.p2.sync.poll()
        old.p2.sync.poll()
    }

    private suspend fun syncAll(vararg phones: NutriCore) = repeat(2) {
        clock.advance(1.minutes)
        phones.forEach { it.p2.sync.poll() }
    }

    /** A second later than the last one: two equal entries of the same instant on two phones are one entry (§7.4). */
    private fun NutriCore.eat(kcal: Double, date: LocalDate = today): DiaryEntry {
        this@P2DeviceLifecycleTest.clock.advance(1.seconds)
        return diary.logQuickAdd(ParsedInput.QuickAdd(kcal, 20.0, 10.0, 30.0), Meal.LUNCH, date).entries.single()
    }

    private fun NutriCore.kcal(date: LocalDate = today) = diary.day(date).map { it.kcal }.sortedBy { it }

    private suspend fun NutriCore.coachOn(name: String = "Maria") {
        assertNotNull(p2.identity.ensure(null))
        p2.identity.markPhraseConfirmed()
        p2.identity.setDisplayName(name)
        p2.identity.setCoachMode(true)
    }

    private suspend fun connect(coach: NutriCore, student: NutriCore, name: String = "Anna") {
        val invite = assertIs<P2Invites.Created.Done>(coach.p2.invites.create()).invite
        val read = assertIs<P2Invites.Read.Ok>(student.p2.invites.read(invite.token.link))
        assertEquals(P2Invites.Accepted.Done, student.p2.invites.accept(read, name, AccessLevel.TOTALS, recipes = false))
        coach.p2.sync.poll()
    }

    // linking again ----------------------------------------------------------------------------------------------

    @Test
    fun linkingAgainAfterStoppingDoublesNothing() = runTest {
        val (old, new) = phone() to phone()
        old.eat(100.0)
        link(old, new)
        old.eat(200.0)
        new.eat(300.0)
        syncAll(old, new)
        assertEquals(P2Service.TurnOffResult.DONE, new.p2.stopDeviceSync())
        old.p2.sync.poll()
        assertTrue(old.p2.devices.devices().isEmpty())

        old.eat(400.0)
        new.eat(500.0)
        link(old, new)
        syncAll(old, new)
        for (p in listOf(old, new)) assertEquals(listOf(100.0, 200.0, 300.0, 400.0, 500.0), p.kcal())
    }

    @Test
    fun aRemovedPhoneLinkedAgainFromTheOtherSideDoublesNothing() = runTest {
        val (old, new) = phone() to phone()
        link(old, new)
        old.eat(200.0)
        val gone = new.eat(300.0)
        syncAll(old, new)
        old.p2.removeDevice(new.id)
        new.p2.sync.poll()
        assertNotNull(new.p2.devices.removedAt())
        // Deleted while the phones were apart: that is the later word, on both.
        clock.advance(1.minutes)
        new.diary.delete(gone.id)

        // This time the phone that was removed scans the code of the other one.
        link(new, old)
        syncAll(old, new)
        for (p in listOf(old, new)) assertEquals(listOf(200.0), p.kcal())
        assertNull(new.p2.devices.removedAt())
    }

    @Test
    fun aNewLinkBringsWhatCameFromAPhoneThatIsGone() = runTest {
        val (a, b, c) = Triple(phone(), phone(), phone())
        link(a, b, "B")
        b.eat(200.0)
        syncAll(a, b)
        a.p2.removeDevice(b.id)
        // A shows the code and C scans it: B's entry is on A only and must come over too.
        link(c, a, "A")
        syncAll(a, c)
        assertEquals(listOf(200.0), c.kcal())
    }

    @Test
    fun theGoalSetLastWinsAlsoAfterATimeApart() = runTest {
        val (old, new) = phone() to phone()
        old.goals.save(DailyGoals.grams(2000.0, 140.0, 70.0, 200.0))
        link(old, new)
        syncAll(old, new)
        new.p2.stopDeviceSync()
        old.p2.sync.poll()
        clock.advance(1.days)
        new.goals.save(DailyGoals.grams(1800.0, 140.0, 70.0, 150.0))
        clock.advance(1.days)
        old.goals.save(DailyGoals.grams(2200.0, 140.0, 70.0, 250.0))
        clock.advance(1.days)
        link(old, new)
        syncAll(old, new)
        for (p in listOf(old, new)) assertEquals(2200.0, p.goals.get()?.kcal)
    }

    // coach features and device sync are independent ---------------------------------------------------------------

    @Test
    fun turningCoachFeaturesOffLeavesTheLinkedPhones() = runTest {
        val (coach, tablet, student) = Triple(phone(), phone(), phone())
        coach.coachOn()
        connect(coach, student)
        val open = assertIs<P2Invites.Created.Done>(coach.p2.invites.create()).invite
        link(coach, tablet)
        val id = coach.id
        val name = coach.p2.devices.ownName()

        assertEquals(P2Service.TurnOffResult.DONE, coach.p2.turnOff())
        val left = coach.p2.identity.state()!!
        assertEquals(id, left.deviceId, "the linked phones know this phone by its id")
        assertTrue(left.syncOnly)
        assertFalse(left.coachMode)
        assertFalse(left.phraseConfirmed)
        assertNull(left.displayName)
        assertTrue(coach.p2.sync.contacts().isEmpty())
        assertFalse(open.inviteId in relay.invites, "an open invite is taken back on the server")
        student.p2.sync.poll()
        assertFalse(student.p2.sharing.coach()?.reachable ?: false, "the student was told")

        assertEquals(name, coach.p2.devices.ownName())
        coach.eat(100.0)
        tablet.eat(200.0)
        syncAll(coach, tablet)
        for (p in listOf(coach, tablet)) assertEquals(listOf(100.0, 200.0), p.kcal())

        // And now the sync goes, and with it everything.
        assertEquals(P2Service.TurnOffResult.DONE, coach.p2.stopDeviceSync())
        assertNull(coach.p2.identity.state())
        assertFalse(id in relay.devices)
    }

    @Test
    fun turningCoachFeaturesOffWithoutTheServerChangesNothing() = runTest {
        val (coach, tablet, student) = Triple(phone(), phone(), phone())
        coach.coachOn()
        connect(coach, student)
        link(coach, tablet)
        relay.down = true
        assertEquals(P2Service.TurnOffResult.UNREACHABLE, coach.p2.turnOff())
        relay.down = false
        coach.setFoodMode(FoodMode.OFFLINE_ONLY)
        assertEquals(P2Service.TurnOffResult.OFFLINE_ONLY, coach.p2.turnOff())
        coach.setFoodMode(FoodMode.ONLINE)
        assertTrue(coach.p2.identity.state()!!.coachMode)
        clock.advance(1.days)
        coach.p2.sync.poll()
        student.p2.sync.poll()
        assertEquals(1, coach.p2.sync.contacts().size)
        assertTrue(student.p2.sharing.coach()!!.reachable, "no farewell was left behind to go out later")
    }

    @Test
    fun aFailedTurnOffOfEverythingLeavesNoFarewellBehind() = runTest {
        val (coach, student) = phone() to phone()
        coach.coachOn()
        connect(coach, student)
        relay.down = true
        assertEquals(P2Service.TurnOffResult.UNREACHABLE, coach.p2.turnOff())
        relay.down = false
        clock.advance(1.days)
        coach.p2.sync.poll()
        student.p2.sync.poll()
        assertTrue(student.p2.sharing.coach()!!.reachable)
        assertEquals(1, coach.p2.sync.contacts().size)

        val (a, b) = phone() to phone()
        link(a, b)
        relay.down = true
        assertEquals(P2Service.TurnOffResult.UNREACHABLE, a.p2.stopDeviceSync())
        relay.down = false
        clock.advance(1.days)
        syncAll(a, b)
        assertEquals(1, b.p2.devices.devices().size)
    }

    @Test
    fun stoppingTheSyncLeavesTheCoach() = runTest {
        val (coach, tablet, student) = Triple(phone(), phone(), phone())
        coach.coachOn()
        connect(coach, student)
        link(coach, tablet)
        assertEquals(P2Service.TurnOffResult.DONE, coach.p2.stopDeviceSync())
        val state = coach.p2.identity.state()!!
        assertTrue(state.coachMode)
        assertFalse(state.syncOnly)
        assertEquals(1, coach.p2.sync.contacts().size)
        tablet.p2.sync.poll()
        assertTrue(tablet.p2.devices.devices().isEmpty())
        assertFalse(tablet.p2.devices.linkLost())
        // The tablet's identity was for the sync only: it goes at the next start.
        tablet.p2.cleanUp()
        assertNull(tablet.p2.identity.state())
    }

    @Test
    fun anIdentityMadeForTheSyncIsNotACoachSetup() = runTest {
        val (old, new) = phone() to phone()
        link(old, new)
        for (p in listOf(old, new)) assertTrue(p.p2.identity.state()!!.syncOnly)
        val id = old.id

        // Turning coach features on uses the same identity, from then on for both.
        clock.advance(1.days)
        assertEquals(id, old.p2.identity.ensure(null)?.deviceId)
        val started = old.p2.identity.state()!!
        assertFalse(started.syncOnly)
        assertEquals(clock.now().toEpochMilliseconds(), started.createdAt, "on since today, not since the phones were linked")
        // Stopping the sync in the middle of the setup leaves the setup.
        assertEquals(P2Service.TurnOffResult.DONE, old.p2.stopDeviceSync())
        assertEquals(id, old.id)
    }

    @Test
    fun theCodeScreenLeavesACoachSetupAlone() = runTest {
        val phone = phone()
        phone.p2.identity.ensure(null) // the phrase is not confirmed yet
        val id = phone.id
        phone.shownCode()
        assertFalse(phone.p2.identity.state()!!.syncOnly)
        phone.p2.forgetUnusedIdentity()
        assertEquals(id, phone.id)
    }

    @Test
    fun aStudentWhoLeavesKeepsOnlyTheSync() = runTest {
        val (coach, student, tablet) = Triple(phone(), phone(), phone())
        coach.coachOn()
        link(student, tablet)
        assertTrue(student.p2.identity.state()!!.syncOnly)
        connect(coach, student)
        assertFalse(student.p2.identity.state()!!.syncOnly)
        assertEquals(P2Service.TurnOffResult.DONE, student.p2.leaveCoach())
        assertTrue(student.p2.identity.state()!!.syncOnly)
        assertNull(student.p2.identity.state()!!.displayName)
        assertEquals(1, student.p2.devices.devices().size)
    }

    @Test
    fun anInviteThatFailsLeavesASyncIdentityAsItWas() = runTest {
        val (coach, student, tablet) = Triple(phone(), phone(), phone())
        coach.coachOn()
        link(student, tablet)
        val invite = assertIs<P2Invites.Created.Done>(coach.p2.invites.create()).invite
        val read = assertIs<P2Invites.Read.Ok>(student.p2.invites.read(invite.token.link))
        coach.p2.invites.cancel(invite.inviteId)
        assertEquals(P2Invites.Accepted.Gone, student.p2.invites.accept(read, "Anna", AccessLevel.TOTALS, recipes = false))
        val state = student.p2.identity.state()!!
        assertTrue(state.syncOnly)
        assertNull(state.displayName)
    }

    // nothing is left behind ---------------------------------------------------------------------------------------

    @Test
    fun removingTheLastPhoneTakesTheIdentityWithIt() = runTest {
        val (a, b, c) = Triple(phone(), phone(), phone())
        link(a, b, "B")
        link(a, c, "C")
        syncAll(a, b, c)
        val id = a.id
        a.p2.removeDevice(b.id)
        assertEquals(id, a.id, "C is still linked")
        a.p2.removeDevice(c.id)
        assertNull(a.p2.identity.state())
        assertFalse(id in relay.devices)
        c.p2.sync.poll()
        assertNotNull(c.p2.devices.removedAt(), "it was told before the id went")
        assertFalse(a.p2.devices.linkLost())
    }

    @Test
    fun whenTheLastOtherPhoneStopsTheIdentityGoesToo() = runTest {
        val (a, b) = phone() to phone()
        a.eat(450.0)
        link(a, b)
        syncAll(a, b)
        b.p2.stopDeviceSync()
        a.p2.poll()
        assertFalse(a.p2.devices.linked())
        assertNull(a.p2.identity.state())
        assertTrue(relay.devices.isEmpty(), "the server knows neither phone")
        assertEquals(listOf(450.0), a.kcal())
        // The next time both start from nothing, and nothing doubles.
        link(a, b)
        syncAll(a, b)
        assertEquals(listOf(450.0), b.kcal())
    }

    @Test
    fun aPhoneRemovedWithoutAConnectionIsToldLater() = runTest {
        val (a, b) = phone() to phone()
        link(a, b)
        val id = a.id
        relay.down = true
        a.p2.removeDevice(b.id)
        assertTrue(a.p2.devices.devices().isEmpty())
        relay.down = false
        // The next start: the note goes out first, then the identity that nothing uses any more.
        a.p2.cleanUp()
        assertNull(a.p2.identity.state())
        assertFalse(id in relay.devices)
        b.p2.sync.poll()
        assertNotNull(b.p2.devices.removedAt())
    }

    @Test
    fun aCodeScreenThatWasKilledLeavesNothingAtTheNextStart() = runTest {
        val vault = MemorySeedVault()
        val phone = phone(vault)
        phone.shownCode()
        val id = phone.id
        phone.p2.cleanUp()
        assertEquals(id, phone.id, "the code is on the screen")
        // The process dies; the next one has the database and the seed, not the code.
        val again = NutriCore(phone.database, relay.access(), clock, { TimeZone.of("America/New_York") }, seedVault = vault)
        again.p2.cleanUp()
        assertNull(again.p2.identity.state())
        assertFalse(id in relay.devices)
    }

    @Test
    fun theNoteThatThisPhoneWasRemovedSurvivesAStart() = runTest {
        val (a, b) = phone() to phone()
        link(a, b)
        a.p2.removeDevice(b.id)
        b.p2.sync.poll()
        b.p2.cleanUp()
        assertNotNull(b.p2.devices.removedAt())
        b.p2.dismissRemoved()
        assertNull(b.p2.devices.removedAt())
        assertNull(b.p2.identity.state())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun leavingWhileTheCodeIsStillBeingMadeLeavesNothing() = runTest {
        val phone = phone()
        val making = async { phone.p2.devices.showCode() }
        testScheduler.runCurrent()
        phone.p2.forgetUnusedIdentity()
        making.await()
        assertFalse(phone.p2.devices.codeShown())
        assertNull(phone.p2.identity.state())
        assertTrue(relay.devices.isEmpty())
    }

    @Test
    fun aLinkThatFailsLeavesNoIdOnTheServer() = runTest {
        val (old, new) = phone() to phone()
        val code = LinkCode.read(new.shownCode())!!
        new.p2.forgetUnusedIdentity()
        assertEquals(P2Devices.Linked.Gone, old.p2.devices.link(code, "Tablet", "Phone", null))
        assertNull(old.p2.identity.state())
        assertTrue(relay.devices.isEmpty(), "both ids are gone")
    }

    // backups ------------------------------------------------------------------------------------------------------

    @Test
    fun aBackupOnANewPhoneSaysToLinkAgain() = runTest {
        val (old, tablet) = phone() to phone()
        old.eat(100.0)
        link(old, tablet)
        old.eat(200.0)
        syncAll(old, tablet)
        val json = old.backup.exportJson()

        val fresh = phone()
        fresh.backup.restore(fresh.backup.read(json))
        fresh.p2.checkKeys()
        fresh.p2.cleanUp()
        assertNull(fresh.p2.identity.state(), "the keys were never in the backup")
        assertTrue(fresh.p2.devices.linkLost())

        tablet.p2.removeDevice(old.id)
        link(tablet, fresh, "New phone")
        syncAll(tablet, fresh)
        assertFalse(fresh.p2.devices.linkLost())
        for (p in listOf(tablet, fresh)) assertEquals(listOf(100.0, 200.0), p.kcal())
    }

    @Test
    fun anOldBackupWithoutAnIdentityDoesNotLockTheSyncOut() = runTest {
        val vault = MemorySeedVault()
        val old = phone(vault)
        val before = old.backup.exportJson()
        val tablet = phone()
        link(old, tablet)
        val id = old.id
        old.backup.restore(old.backup.read(before))
        assertNull(old.p2.identity.state())
        assertTrue(vault.exists(), "the seed stays until something new is started")

        // The seed that is still there is used again: no second id for the same phone.
        old.shownCode()
        assertEquals(id, old.id)
        assertTrue(old.p2.identity.state()!!.syncOnly)
        assertEquals(P2Devices.Scanned.AlreadyLinked, tablet.p2.devices.scanned(old.shownCode()))
    }

    @Test
    fun theBackupKnowsThatAnIdentityIsForTheSync() = runTest {
        val vault = MemorySeedVault()
        val old = phone(vault)
        link(old, phone())
        old.backup.restore(old.backup.read(old.backup.exportJson()))
        assertFalse(old.p2.checkKeys())
        assertTrue(old.p2.identity.state()!!.syncOnly)
        assertTrue(old.p2.devices.linked())
    }
}
