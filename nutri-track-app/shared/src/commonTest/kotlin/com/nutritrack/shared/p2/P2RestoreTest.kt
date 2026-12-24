package com.nutritrack.shared.p2

import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.diary.input.ParsedInput
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.p2.PlanEdits.addDish
import com.nutritrack.shared.p2.envelope.AccessLevel
import com.nutritrack.shared.p2.envelope.Macros
import com.nutritrack.shared.p2.envelope.PlanDish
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
 * A phone restored from a backup on a new installation (UX 6.5 "When a phone is lost", P2-DESIGN.md §6): with the
 * recovery phrase every connection resumes and the students re-send; without it every connection is broken and
 * "Invite again" mends each one.
 */
class P2RestoreTest {
    private val relay = FakeRelay()
    private val clock = MutableClock(Instant.parse("2026-12-16T17:00:00Z"))
    private val today = LocalDate(2026, 12, 16)
    private val oats = PlanDish("Oatmeal, dry", 60.0, Macros(380.0, 13.2, 6.9, 67.7))

    private fun phone(): NutriCore =
        NutriCore(createDatabase(inMemoryDriver()), relay.access(), clock, { TimeZone.of("America/New_York") }, seedVault = MemorySeedVault())

    /** Coach Maria and student Anna, who shares daily totals, with one meal and one received plan. */
    private suspend fun connected(): Triple<NutriCore, NutriCore, String> {
        val coach = phone()
        coach.p2.identity.create("Maria", coachMode = false)
        coach.p2.identity.markPhraseConfirmed()
        coach.p2.identity.setCoachMode(true)
        val invite = assertIs<P2Invites.Created.Done>(coach.p2.invites.create()).invite
        val student = phone()
        val read = assertIs<P2Invites.Read.Ok>(student.p2.invites.read(invite.token.link))
        assertEquals(P2Invites.Accepted.Done, student.p2.invites.accept(read, "Anna", AccessLevel.TOTALS, recipes = false))
        val anna = student.p2.identity.state()!!.deviceId
        student.diary.logQuickAdd(ParsedInput.QuickAdd(450.0, 20.0, 10.0, 30.0), Meal.LUNCH, today)
        coach.p2.sync.poll()
        val plan = coach.p2.plans.newPlan(anna, "December", today, days = 7)
        coach.p2.plans.edit(plan.planId) { it.addDish(1, Meal.BREAKFAST, oats) }
        assertEquals(P2Plans.SendResult.SENT, coach.p2.plans.send(plan.planId))
        coach.p2.sync.poll()
        student.p2.sync.poll()
        coach.p2.sync.poll()
        assertEquals(450.0, coach.p2.days.day(anna, today)?.kcal)
        assertNotNull(student.p2.plans.studentDay(today))
        return Triple(coach, student, anna)
    }

    private fun restoredFrom(old: NutriCore): NutriCore {
        val json = old.backup.exportJson()
        return phone().also { it.backup.restore(it.backup.read(json)) }
    }

    @Test
    fun aCoachRestoredWithThePhraseResumesEveryConnectionAndTheStudentsResend() = runTest {
        val (coach, student, anna) = connected()
        val phrase = coach.p2.identity.keys()!!.phrase.joinToString(" ")
        val restored = restoredFrom(coach)

        assertTrue(restored.p2.checkKeys())
        assertTrue(restored.p2.identity.state()!!.keysMissing)
        assertFalse(restored.p2.sync.relayAllowed(), "no keys, no relay")
        assertNull(restored.p2.days.day(anna, today), "the students' days are not in the backup")
        assertFalse(restored.p2.checkKeys(), "asked once")

        val otherPhrase = phone().p2.identity.create(null, coachMode = false).phrase.joinToString(" ")
        assertEquals(P2Identity.PhraseResult.OTHER_IDENTITY, restored.p2.restoreWithPhrase(otherPhrase))
        assertEquals(P2Identity.PhraseResult.INVALID, restored.p2.restoreWithPhrase("not twelve words"))
        assertEquals(P2Identity.PhraseResult.RESTORED, restored.p2.restoreWithPhrase(phrase))
        assertEquals(coach.p2.identity.state()!!.deviceId, restored.p2.identity.state()!!.deviceId)
        assertFalse(restored.p2.identity.state()!!.keysMissing)

        // The student's phone answers resync_request with a complete day sync in the same poll.
        student.p2.sync.poll()
        restored.p2.sync.poll()
        assertEquals(450.0, restored.p2.days.day(anna, today)?.kcal)
        assertNotNull(restored.p2.plans.currentPlan(anna), "the plans came back from the backup")
        assertEquals(ContactState.ACTIVE, restored.p2.sync.connections(anna).singleOrNull()!!.state)
    }

    @Test
    fun aBackupRestoredOnTheSameCoachPhoneBringsTheStudentsDaysBack() = runTest {
        val (coach, student, anna) = connected()
        coach.backup.restore(coach.backup.read(coach.backup.exportJson()))
        assertNull(coach.p2.days.day(anna, today), "the students' days are not in the backup")

        coach.p2.restored()
        assertFalse(coach.p2.identity.state()!!.keysMissing)
        assertNull(coach.p2.sync.poll().failure)
        student.p2.sync.poll()
        coach.p2.sync.poll()
        assertEquals(450.0, coach.p2.days.day(anna, today)?.kcal)
    }

    @Test
    fun anOlderBackupRestoredOnTheSameStudentPhoneGetsTheNewerPlanAgain() = runTest {
        val (coach, student, anna) = connected()
        val before = student.backup.exportJson()
        val newer = coach.p2.plans.newPlan(anna, "January", LocalDate(2026, 12, 23), days = 7)
        coach.p2.plans.edit(newer.planId) { it.addDish(1, Meal.BREAKFAST, oats) }
        assertEquals(P2Plans.SendResult.SENT, coach.p2.plans.send(newer.planId))
        coach.p2.sync.poll()
        student.p2.sync.poll()
        assertNotNull(student.p2.plans.studentDay(LocalDate(2026, 12, 23)))

        student.backup.restore(student.backup.read(before))
        assertNull(student.p2.plans.studentDay(LocalDate(2026, 12, 23)), "the backup is older than the plan")
        student.p2.restored()
        student.p2.sync.poll()
        coach.p2.sync.poll()
        student.p2.sync.poll()
        assertNotNull(student.p2.plans.studentDay(LocalDate(2026, 12, 23)))
        assertNotNull(student.p2.plans.studentDay(today))
    }

    @Test
    fun aStudentRestoredWithoutAPhraseIsBrokenAtOnceAndInviteAgainMendsIt() = runTest {
        val (coach, student, anna) = connected()
        val maria = coach.p2.identity.state()!!.deviceId
        val restored = restoredFrom(student)

        assertTrue(restored.p2.checkKeys())
        assertNull(restored.p2.identity.state(), "a student never confirmed a phrase: nothing to enter")
        assertEquals(ContactState.BROKEN, restored.p2.sync.connections(maria).singleOrNull()!!.state)
        assertNotNull(restored.p2.plans.studentDay(today), "received plans stay")
        assertEquals(1, restored.diary.day(today).size, "the diary came back")

        // The coach invites again; the new installation accepts with a new identity.
        val invite = assertIs<P2Invites.Created.Done>(coach.p2.invites.create(replaces = anna)).invite
        val read = assertIs<P2Invites.Read.Ok>(restored.p2.invites.read(invite.token.link))
        assertNull(read.replacesCoach, "the same coach: no warning")
        assertEquals(P2Invites.Accepted.Done, restored.p2.invites.accept(read, "Anna", AccessLevel.TOTALS, recipes = false))
        coach.p2.sync.poll()
        val newAnna = restored.p2.identity.state()!!.deviceId
        assertTrue(newAnna != anna)
        assertNull(coach.p2.sync.connections(anna).singleOrNull(), "the old row is replaced")
        assertEquals(ContactState.ACTIVE, coach.p2.sync.connections(newAnna).singleOrNull()!!.state)
        assertNotNull(coach.p2.plans.currentPlan(newAnna), "the plan went over to the new connection")
        assertEquals(450.0, coach.p2.days.day(newAnna, today)?.kcal)
        assertEquals(ContactState.ACTIVE, restored.p2.sync.connections(maria).singleOrNull()!!.state)
    }

    @Test
    fun aCoachWithoutThePhraseKeepsItsWorkAndEachStudentAcceptsANewConnectionAfterAWarning() = runTest {
        val (coach, student, anna) = connected()
        val oldMaria = coach.p2.identity.state()!!.deviceId
        coach.p2.plans.saveTemplate("Week 1", coach.p2.plans.currentPlan(anna)!!.body)
        val restored = restoredFrom(coach)

        assertTrue(restored.p2.checkKeys())
        assertNotNull(restored.p2.identity.state(), "a coach may still enter the phrase")
        restored.p2.withoutPhrase()
        assertNull(restored.p2.identity.state())
        assertEquals(ContactState.BROKEN, restored.p2.sync.connections(anna).singleOrNull()!!.state)
        assertNotNull(restored.p2.plans.currentPlan(anna))
        assertEquals(listOf("Week 1"), restored.p2.plans.templates().map { it.name })

        // Coach features on again with a new phrase, then "Invite again".
        restored.p2.identity.create("Maria", coachMode = false)
        restored.p2.identity.markPhraseConfirmed()
        restored.p2.identity.setCoachMode(true)
        val newMaria = restored.p2.identity.state()!!.deviceId
        val invite = assertIs<P2Invites.Created.Done>(restored.p2.invites.create(replaces = anna)).invite

        // Anna's phone still has the old Maria as an active coach: the new invite says it replaces a lost one.
        val read = assertIs<P2Invites.Read.Ok>(student.p2.invites.read(invite.token.link))
        assertEquals("Maria", read.replacesCoach)
        assertEquals(P2Invites.Accepted.Done, student.p2.invites.accept(read, "Anna", AccessLevel.TOTALS, recipes = false))
        assertNull(student.p2.sync.connections(oldMaria).singleOrNull())
        assertEquals(ContactState.ACTIVE, student.p2.sync.connections(newMaria).singleOrNull()!!.state)
        assertTrue(student.database.p2Queries.studentPlans().executeAsList().all { it.contact_id == newMaria }, "received plans stay")
        assertNotNull(student.p2.plans.studentDay(today))

        restored.p2.sync.poll()
        assertEquals(ContactState.ACTIVE, restored.p2.sync.connections(anna).singleOrNull()!!.state)
        assertNotNull(restored.p2.plans.currentPlan(anna))
        assertEquals(450.0, restored.p2.days.day(anna, today)?.kcal)
    }

    @Test
    fun anInviteFromAnotherCoachWithoutRenewStillAsksToLeaveFirst() = runTest {
        val (_, student, _) = connected()
        val other = phone()
        other.p2.identity.create("Boris", coachMode = false)
        other.p2.identity.markPhraseConfirmed()
        other.p2.identity.setCoachMode(true)
        val invite = assertIs<P2Invites.Created.Done>(other.p2.invites.create()).invite
        assertEquals(P2Invites.Read.OtherCoach("Maria"), student.p2.invites.read(invite.token.link))
    }

    @Test
    fun aBrokenCoachConnectionCanBeRemovedWithoutAnIdentity() = runTest {
        val (coach, student, _) = connected()
        val maria = coach.p2.identity.state()!!.deviceId
        val restored = restoredFrom(student)
        restored.p2.checkKeys()
        assertEquals(P2Service.TurnOffResult.DONE, restored.p2.leaveCoach())
        assertNull(restored.p2.sync.connections(maria).singleOrNull())
    }

    @Test
    fun theSameInstallationRestoringItsOwnBackupKeepsItsKeys() = runTest {
        val (coach, _, anna) = connected()
        val json = coach.backup.exportJson()
        coach.backup.restore(coach.backup.read(json))
        assertFalse(coach.p2.checkKeys())
        assertNotNull(coach.p2.identity.keys())
        assertEquals(ContactState.ACTIVE, coach.p2.sync.connections(anna).singleOrNull()!!.state)
    }
}
