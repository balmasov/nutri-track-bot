package com.nutritrack.shared.p2

import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.p2.PlanEdits.addDish
import com.nutritrack.shared.p2.PlanEdits.withDayTargets
import com.nutritrack.shared.p2.envelope.AccessLevel
import com.nutritrack.shared.p2.envelope.Macros
import com.nutritrack.shared.p2.envelope.MessageType
import com.nutritrack.shared.p2.envelope.PlanWithdrawBody
import com.nutritrack.shared.p2.envelope.PlanDish
import com.nutritrack.shared.p2.identity.MemorySeedVault
import com.nutritrack.shared.support.FakeRelay
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.inMemoryDriver
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * `plan_withdraw` (§4.2, open question 24): the coach takes a sent plan back; the student's phone drops what was
 * still to come from its today on, keeps the past and what was eaten or skipped, and a later send undoes it.
 */
class P2WithdrawTest {
    private val relay = FakeRelay()
    private val clock = MutableClock(Instant.parse("2026-12-16T17:00:00Z"))
    private val today = LocalDate(2026, 12, 16)
    private val yesterday = today.minus(DatePeriod(days = 1))
    private val tomorrow = today.plus(DatePeriod(days = 1))
    private val oats = PlanDish("Oatmeal, dry", 60.0, Macros(380.0, 13.2, 6.9, 67.7))
    private val rice = PlanDish("Rice, cooked", 200.0, Macros(130.0, 2.7, 0.3, 28.2))

    private fun phone(): NutriCore =
        NutriCore(createDatabase(inMemoryDriver()), relay.access(), clock, { TimeZone.of("America/New_York") }, seedVault = MemorySeedVault())

    private suspend fun connected(): Triple<NutriCore, NutriCore, String> {
        val coach = phone()
        coach.p2.identity.create("Maria", coachMode = false)
        coach.p2.identity.markPhraseConfirmed()
        coach.p2.identity.setCoachMode(true)
        val invite = assertIs<P2Invites.Created.Done>(coach.p2.invites.create()).invite
        val student = phone()
        val read = assertIs<P2Invites.Read.Ok>(student.p2.invites.read(invite.token.link))
        assertEquals(P2Invites.Accepted.Done, student.p2.invites.accept(read, "Anna", AccessLevel.PLANS_ONLY, recipes = false))
        coach.p2.sync.poll()
        return Triple(coach, student, student.p2.identity.state()!!.deviceId)
    }

    private suspend fun exchange(coach: NutriCore, student: NutriCore) {
        coach.p2.sync.poll()
        student.p2.sync.poll()
        coach.p2.sync.poll()
    }

    /** A three-day plan from yesterday: breakfast and lunch every day, 1 800 kcal targets on each day. */
    private suspend fun sentPlan(coach: NutriCore, student: NutriCore, anna: String): String {
        val plan = coach.p2.plans.newPlan(anna, "December", yesterday, days = 3)
        coach.p2.plans.edit(plan.planId) { body ->
            (1..3).fold(body) { b, day ->
                b.addDish(day, Meal.BREAKFAST, oats).addDish(day, Meal.LUNCH, rice).withDayTargets(day, Macros(1800.0, 130.0, null, null))
            }
        }
        assertEquals(P2Plans.SendResult.SENT, coach.p2.plans.send(plan.planId))
        exchange(coach, student)
        return plan.planId
    }

    @Test
    fun theStudentKeepsThePastAndWhatWasDoneAndLosesTheRest() = runTest {
        val (coach, student, anna) = connected()
        val planId = sentPlan(coach, student, anna)
        assertNotNull(student.p2.plans.ateAsPlanned(yesterday, Meal.BREAKFAST))
        assertNotNull(student.p2.plans.ateAsPlanned(today, Meal.BREAKFAST))
        student.p2.plans.skip(tomorrow, Meal.LUNCH)
        assertEquals(1800.0, student.goals.forDate(today)!!.kcal)

        assertEquals(P2Plans.WithdrawResult.WITHDRAWN, coach.p2.plans.withdraw(planId))
        assertEquals(P2Plans.WithdrawResult.NOTHING_TO_WITHDRAW, coach.p2.plans.withdraw(planId), "once")
        val status = assertIs<P2Plans.Status.Withdrawn>(coach.p2.plans.currentPlan(anna)!!.status)
        assertEquals(today, status.on)
        assertFalse(status.hasChanges)
        exchange(coach, student)

        // Yesterday is the past: all of it stays, the meal not eaten too.
        val past = assertNotNull(student.p2.plans.studentDay(yesterday))
        assertNull(past.withdrawnOn)
        assertEquals(listOf(P2Plans.MealState.EATEN, P2Plans.MealState.PLANNED), past.meals.map { it.state })
        // Today: only the breakfast eaten stays; the lunch and the plan's targets go.
        val now = assertNotNull(student.p2.plans.studentDay(today))
        assertEquals(today, now.withdrawnOn)
        assertEquals(listOf(Meal.BREAKFAST), now.meals.map { it.meal })
        assertEquals(P2Plans.MealState.EATEN, now.meals.single().state)
        assertNull(student.p2.plans.goalsFor(today), "no read-only goals from a withdrawn plan")
        // Tomorrow: only the skip stays.
        assertEquals(listOf(P2Plans.MealState.SKIPPED), student.p2.plans.studentDay(tomorrow)!!.meals.map { it.state })
        assertEquals(2, student.diary.day(yesterday).size + student.diary.day(today).size, "what was eaten stays in the diary")
        assertEquals(today, student.p2.plans.studentPlanList().single().withdrawnOn)

        // Undoing the skip of tomorrow leaves nothing of the plan on that day.
        student.p2.plans.undo(tomorrow, Meal.LUNCH)
        assertNull(student.p2.plans.studentDay(tomorrow))
    }

    @Test
    fun sendingAgainUndoesTheWithdrawal() = runTest {
        val (coach, student, anna) = connected()
        val planId = sentPlan(coach, student, anna)
        coach.p2.plans.withdraw(planId)
        exchange(coach, student)
        assertNull(student.p2.plans.studentDay(tomorrow))

        assertEquals(P2Plans.SendResult.SENT, coach.p2.plans.send(planId))
        val sent = assertIs<P2Plans.Status.Sent>(coach.p2.plans.currentPlan(anna)!!.status)
        assertFalse(sent.received)
        exchange(coach, student)
        assertTrue(assertIs<P2Plans.Status.Sent>(coach.p2.plans.currentPlan(anna)!!.status).received)
        val back = assertNotNull(student.p2.plans.studentDay(tomorrow))
        assertNull(back.withdrawnOn)
        assertEquals(2, back.meals.size)
        assertEquals(2, back.version, "sent again as a new version")
        assertNull(student.p2.plans.studentPlanList().single().withdrawnOn)
        assertEquals(1800.0, student.p2.plans.goalsFor(today)!!.kcal)
    }

    @Test
    fun aDraftStaysADraftAndGoesWithTheNextSend() = runTest {
        val (coach, student, anna) = connected()
        val planId = sentPlan(coach, student, anna)
        coach.p2.plans.edit(planId) { it.addDish(3, Meal.DINNER, rice) }
        coach.p2.plans.withdraw(planId)
        val withdrawn = assertIs<P2Plans.Status.Withdrawn>(coach.p2.plans.currentPlan(anna)!!.status)
        assertTrue(withdrawn.hasChanges)
        assertTrue(withdrawn.unsent)
        exchange(coach, student)
        assertNull(student.p2.plans.studentDay(tomorrow))

        coach.p2.plans.send(planId)
        exchange(coach, student)
        assertEquals(3, student.p2.plans.studentDay(tomorrow)!!.meals.size, "the draft with the dinner went")
    }

    @Test
    fun aSendQueuedAfterAWithdrawalWins() = runTest {
        val (coach, student, anna) = connected()
        val planId = sentPlan(coach, student, anna)
        coach.p2.plans.withdraw(planId) // version 1, queued
        coach.p2.plans.send(planId) // version 2, queued after it
        exchange(coach, student)
        val received = student.p2.plans.studentPlanList().single()
        assertEquals(2, received.body.version)
        assertNull(received.withdrawnOn)
        assertNotNull(student.p2.plans.studentDay(tomorrow))

        // A withdrawal of an older version than the one on the student's phone is ignored.
        coach.p2.sync.enqueue(coach.p2.sync.connections(anna).singleOrNull()!!, MessageType.PLAN_WITHDRAW, PlanWithdrawBody.serializer(), PlanWithdrawBody(planId, 1))
        exchange(coach, student)
        assertNull(student.p2.plans.studentPlanList().single().withdrawnOn)
        assertNotNull(student.p2.plans.studentDay(tomorrow))
    }

    @Test
    fun onlyASentPlanOfAConnectedStudentCanBeWithdrawn() = runTest {
        val (coach, student, anna) = connected()
        val draft = coach.p2.plans.newPlan(anna, "Draft", today, days = 1)
        assertEquals(P2Plans.WithdrawResult.NOTHING_TO_WITHDRAW, coach.p2.plans.withdraw(draft.planId))
        val planId = sentPlan(coach, student, anna)
        student.p2.leaveCoach()
        coach.p2.sync.poll()
        assertEquals(P2Plans.WithdrawResult.NOT_CONNECTED, coach.p2.plans.withdraw(planId))
    }
}
