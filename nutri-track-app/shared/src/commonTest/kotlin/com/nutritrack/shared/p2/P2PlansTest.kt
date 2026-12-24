package com.nutritrack.shared.p2

import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.goals.GoalSetter
import com.nutritrack.shared.p2.PlanEdits.addDish
import com.nutritrack.shared.p2.PlanEdits.copyDay
import com.nutritrack.shared.p2.PlanEdits.day
import com.nutritrack.shared.p2.PlanEdits.meal
import com.nutritrack.shared.p2.PlanEdits.planned
import com.nutritrack.shared.p2.PlanEdits.setMealTargets
import com.nutritrack.shared.p2.PlanEdits.withDayTargets
import com.nutritrack.shared.p2.PlanEdits.withDays
import com.nutritrack.shared.p2.envelope.AccessLevel
import com.nutritrack.shared.p2.envelope.Macros
import com.nutritrack.shared.p2.envelope.MessageType
import com.nutritrack.shared.p2.envelope.PlanBody
import com.nutritrack.shared.p2.envelope.PlanDay
import com.nutritrack.shared.p2.envelope.PlanDish
import com.nutritrack.shared.p2.envelope.PlanMeal
import com.nutritrack.shared.p2.identity.MemorySeedVault
import com.nutritrack.shared.support.FakeRelay
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.inMemoryDriver
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/** Plans (§4.2, UX 3.10 and 3.1): drafts and sends on the coach's phone, the plan in the student's diary. */
class P2PlansTest {
    private val relay = FakeRelay()
    private val clock = MutableClock(Instant.parse("2026-12-16T17:00:00Z"))
    private val today = LocalDate(2026, 12, 16)
    private val oats = PlanDish("Oatmeal, dry", 60.0, Macros(380.0, 13.2, 6.9, 67.7))
    private val banana = PlanDish("Banana", 120.0, Macros(89.0, 1.1, 0.3, 22.8))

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

    @Test
    fun aDraftIsSentOnceAndTheStudentsPhoneConfirmsIt() = runTest {
        val (coach, student, anna) = connected()
        val plan = coach.p2.plans.newPlan(anna, "December", today, days = 7)
        assertEquals(P2Plans.Status.Draft, plan.status)
        coach.p2.plans.edit(plan.planId) { it.addDish(1, Meal.BREAKFAST, oats).withDayTargets(1, Macros(1800.0, 130.0, 60.0, 185.0)) }

        assertEquals(P2Plans.SendResult.SENT, coach.p2.plans.send(plan.planId))
        val waiting = assertIs<P2Plans.Status.Sent>(coach.p2.plans.currentPlan(anna)!!.status)
        assertEquals(false, waiting.received, "waiting for Anna's phone")
        assertEquals(P2Plans.SendResult.NOTHING_TO_SEND, coach.p2.plans.send(plan.planId))

        exchange(coach, student)
        val sent = assertIs<P2Plans.Status.Sent>(coach.p2.plans.currentPlan(anna)!!.status)
        assertTrue(sent.received)
        assertEquals(false, sent.changes)

        val day = assertNotNull(student.p2.plans.studentDay(today))
        assertEquals("December", day.planName)
        assertEquals("Maria", day.coachName)
        assertEquals(listOf(oats), day.meal(Meal.BREAKFAST)!!.dishes)
        assertNull(student.p2.plans.studentDay(today.plus(DatePeriod(days = 7))), "a 7-day plan ends on day 7")
    }

    @Test
    fun editingASentPlanMakesANewDraftAndTheStudentKeepsTheSentOneUntilTheNextSend() = runTest {
        val (coach, student, anna) = connected()
        val plan = coach.p2.plans.newPlan(anna, "December", today, days = 3)
        coach.p2.plans.edit(plan.planId) { it.addDish(1, Meal.BREAKFAST, oats) }
        coach.p2.plans.send(plan.planId)
        exchange(coach, student)

        coach.p2.plans.edit(plan.planId) { it.addDish(1, Meal.BREAKFAST, banana) }
        val edited = coach.p2.plans.currentPlan(anna)!!
        assertEquals(2, edited.body.version)
        assertTrue(assertIs<P2Plans.Status.Sent>(edited.status).changes)
        exchange(coach, student)
        assertEquals(1, student.p2.plans.studentDay(today)!!.meal(Meal.BREAKFAST)!!.dishes.size, "nothing sent yet")

        // Discarding goes back to the sent version.
        coach.p2.plans.discardDraft(plan.planId)
        assertEquals(1, coach.p2.plans.currentPlan(anna)!!.body.day(1).meal(Meal.BREAKFAST)!!.dishes.size)

        coach.p2.plans.edit(plan.planId) { it.addDish(1, Meal.BREAKFAST, banana) }
        coach.p2.plans.send(plan.planId)
        exchange(coach, student)
        assertEquals(listOf(oats, banana), student.p2.plans.studentDay(today)!!.meal(Meal.BREAKFAST)!!.dishes)
        assertTrue(assertIs<P2Plans.Status.Sent>(coach.p2.plans.currentPlan(anna)!!.status).received)
    }

    @Test
    fun ateAsPlannedLogsTheMealInOneActionAndUndoTakesItBack() = runTest {
        val (coach, student, anna) = connected()
        val plan = coach.p2.plans.newPlan(anna, "December", today, days = 1)
        coach.p2.plans.edit(plan.planId) {
            it.addDish(1, Meal.BREAKFAST, oats).addDish(1, Meal.BREAKFAST, banana).setMealTargets(1, Meal.LUNCH, Macros(600.0, 45.0))
        }
        coach.p2.plans.send(plan.planId)
        exchange(coach, student)

        val logged = assertNotNull(student.p2.plans.ateAsPlanned(today, Meal.BREAKFAST))
        assertEquals(2, logged.entries.size)
        assertEquals(listOf("Oatmeal, dry", "Banana"), student.diary.day(today).map { it.description })
        assertEquals(228.0, student.diary.day(today).first().kcal!!, 0.01)
        assertEquals(P2Plans.MealState.EATEN, student.p2.plans.studentDay(today)!!.meal(Meal.BREAKFAST)!!.state)
        assertNull(student.p2.plans.ateAsPlanned(today, Meal.LUNCH), "a targets meal has nothing to log")

        student.p2.plans.undo(today, Meal.BREAKFAST)
        assertTrue(student.diary.day(today).isEmpty())
        assertEquals(P2Plans.MealState.PLANNED, student.p2.plans.studentDay(today)!!.meal(Meal.BREAKFAST)!!.state)

        // Edit: other amounts, one dish left out.
        student.p2.plans.ateAsPlanned(today, Meal.BREAKFAST, listOf(oats.copy(grams = 80.0)))
        assertEquals(listOf(80.0), student.diary.day(today).map { it.grams })

        student.p2.plans.skip(today, Meal.LUNCH)
        assertEquals(P2Plans.MealState.SKIPPED, student.p2.plans.studentDay(today)!!.meal(Meal.LUNCH)!!.state)
        student.p2.plans.undo(today, Meal.LUNCH)
        assertEquals(P2Plans.MealState.PLANNED, student.p2.plans.studentDay(today)!!.meal(Meal.LUNCH)!!.state)
    }

    @Test
    fun aDaysTargetsAreTheStudentsGoalsForThatDateOnly() = runTest {
        val (coach, student, anna) = connected()
        student.goals.setKcal(2200.0)
        val plan = coach.p2.plans.newPlan(anna, "December", today, days = 2)
        coach.p2.plans.edit(plan.planId) { it.withDayTargets(1, Macros(1800.0, 130.0, null, null)) }
        coach.p2.plans.send(plan.planId)
        exchange(coach, student)

        val goals = assertNotNull(student.goals.forDate(today))
        assertEquals(1800.0, goals.kcal)
        assertEquals(130.0, goals.protein.grams)
        assertEquals(GoalSetter.COACH, goals.setBy)
        assertEquals(1800.0, student.goals.daySummary(today).goals?.kcal)
        // Day 2 sets no targets, and after the plan: the student's own goal.
        assertEquals(2200.0, student.goals.forDate(today.plus(DatePeriod(days = 1)))!!.kcal)
        assertEquals(2200.0, student.goals.forDate(today.plus(DatePeriod(days = 5)))!!.kcal)
    }

    @Test
    fun aLaterPlanTakesOverFromItsStartDate() = runTest {
        val (coach, student, anna) = connected()
        val first = coach.p2.plans.newPlan(anna, "First", today, days = 14)
        coach.p2.plans.edit(first.planId) { it }
        coach.p2.plans.send(first.planId)
        val second = coach.p2.plans.newPlan(anna, "Second", today.plus(DatePeriod(days = 3)), days = 7)
        coach.p2.plans.send(second.planId)
        exchange(coach, student)

        assertEquals("First", student.p2.plans.studentDay(today.plus(DatePeriod(days = 2)))!!.planName)
        assertEquals("Second", student.p2.plans.studentDay(today.plus(DatePeriod(days = 3)))!!.planName)
        assertEquals("Second", student.p2.plans.studentDay(today.plus(DatePeriod(days = 9)))!!.planName)
        assertEquals("First", student.p2.plans.studentDay(today.plus(DatePeriod(days = 10)))!!.planName)
        assertEquals("Second", coach.p2.plans.currentPlan(anna)!!.body.name)
    }

    @Test
    fun templatesAreSnapshots() = runTest {
        val (coach, _, anna) = connected()
        val plan = coach.p2.plans.newPlan(anna, "December", today, days = 2)
        coach.p2.plans.edit(plan.planId) { it.addDish(1, Meal.BREAKFAST, oats) }
        val template = coach.p2.plans.saveTemplate("Cutting week", coach.p2.plans.currentPlan(anna)!!.body)

        coach.p2.plans.edit(plan.planId) { it.addDish(1, Meal.BREAKFAST, banana) }
        assertEquals(1, coach.p2.plans.templates().single().body.day(1).meal(Meal.BREAKFAST)!!.dishes.size)

        val fromTemplate = coach.p2.plans.newPlan(anna, "January", today.plus(DatePeriod(days = 20)), days = 2, from = template.body)
        assertEquals(listOf(oats), fromTemplate.body.day(1).meal(Meal.BREAKFAST)!!.dishes)
        assertEquals("January", fromTemplate.body.name)

        coach.p2.plans.deleteTemplate(template.id)
        assertTrue(coach.p2.plans.templates().isEmpty())
    }

    @Test
    fun undoBringsADeletedTemplateBackAsItWas() = runTest {
        val (coach, _, anna) = connected()
        val plan = coach.p2.plans.newPlan(anna, "December", today, days = 2)
        coach.p2.plans.edit(plan.planId) { it.addDish(1, Meal.BREAKFAST, oats) }
        val template = coach.p2.plans.saveTemplate("Cutting week", coach.p2.plans.currentPlan(anna)!!.body)
        val other = coach.p2.plans.saveTemplate("Maintenance", coach.p2.plans.currentPlan(anna)!!.body)

        val deleted = assertNotNull(coach.p2.plans.deleteTemplate(template.id))
        assertEquals(listOf(other), coach.p2.plans.templates())
        assertNull(coach.p2.plans.deleteTemplate(template.id), "already gone: nothing to undo")

        coach.p2.plans.restoreTemplate(deleted)
        coach.p2.plans.restoreTemplate(deleted)
        assertEquals(listOf(template, other), coach.p2.plans.templates())
    }

    @Test
    fun theDiaryKnowsWhenTheGoalOfADayComesFromThePlan() = runTest {
        val (coach, student, anna) = connected()
        val plan = coach.p2.plans.newPlan(anna, "December", today, days = 2)
        // Protein only: still the coach's goal, so nothing asks for one.
        coach.p2.plans.edit(plan.planId) { it.withDayTargets(1, Macros(null, 130.0, null, null)) }
        coach.p2.plans.send(plan.planId)
        exchange(coach, student)
        val tomorrow = today.plus(DatePeriod(days = 1))

        assertTrue(student.goals.daySummary(today).goalFromPlan)
        assertFalse(student.goals.daySummary(tomorrow).goalFromPlan)
        assertNull(student.goals.daySummary(tomorrow).goals)
        student.goals.setKcal(2200.0)
        assertTrue(student.goals.daySummary(today).goalFromPlan)
        assertFalse(student.goals.daySummary(tomorrow).goalFromPlan)
        assertEquals(2200.0, student.goals.daySummary(tomorrow).goals?.kcal)
    }

    @Test
    fun aPlanGoesOnlyToAConnectedStudentAndRemovingTheStudentDeletesItsPlans() = runTest {
        val (coach, student, anna) = connected()
        val plan = coach.p2.plans.newPlan(anna, "December", today, days = 2)
        student.p2.leaveCoach()
        coach.p2.sync.poll()
        assertEquals(P2Plans.SendResult.NOT_CONNECTED, coach.p2.plans.send(plan.planId))

        coach.p2.sharing.removeStudent(anna)
        assertNull(coach.p2.plans.currentPlan(anna))
    }

    @Test
    fun aPlanOfTheCoachTheStudentLeftStaysInTheDiaryButIsNotTheNewCoachsPlan() = runTest {
        val (maria, student, anna) = connected()
        val plan = maria.p2.plans.newPlan(anna, "From Maria", today, days = 2)
        maria.p2.plans.edit(plan.planId) { it.addDish(1, Meal.BREAKFAST, oats) }
        assertEquals(P2Plans.SendResult.SENT, maria.p2.plans.send(plan.planId))
        exchange(maria, student)
        val mariaId = student.p2.sync.contacts().single { it.name == "Maria" }.deviceId
        assertEquals(listOf("From Maria"), student.p2.plans.studentPlanList(mariaId).map { it.body.name })

        student.p2.leaveCoach()
        val olga = phone()
        olga.p2.identity.create("Olga", coachMode = false)
        olga.p2.identity.markPhraseConfirmed()
        olga.p2.identity.setCoachMode(true)
        val invite = assertIs<P2Invites.Created.Done>(olga.p2.invites.create()).invite
        val read = assertIs<P2Invites.Read.Ok>(student.p2.invites.read(invite.token.link))
        assertEquals(P2Invites.Accepted.Done, student.p2.invites.accept(read, "Anna", AccessLevel.PLANS_ONLY, recipes = false))
        val olgaId = student.p2.sync.contacts().single { it.name == "Olga" }.deviceId

        assertEquals("From Maria", student.p2.plans.studentDay(today)?.planName, "a received plan stays in the diary")
        assertTrue(student.p2.plans.studentPlanList(olgaId).isEmpty(), "Olga has not sent a plan yet")
        assertEquals(1, student.p2.plans.studentPlanList().size)
    }

    @Test
    fun aPlanFromAnotherDeviceOrWithBadValuesIsCleanedOrIgnored() = runTest {
        val (coach, student, anna) = connected()
        val coachContact = student.p2.sync.contacts().single()
        val bad = PlanBody(
            "p1", 1, "x".repeat(500), today.toString(),
            listOf(
                PlanDay(
                    1, Macros(kcal = -5.0, protein = 120.0),
                    listOf(
                        PlanMeal("brunch", PlanBody.DISHES, listOf(oats)),
                        PlanMeal("breakfast", PlanBody.DISHES, listOf(oats.copy(grams = -5.0), oats.copy(name = "y".repeat(300)))),
                    ),
                ),
            ),
        )
        coach.p2.sync.enqueue(coach.p2.sync.connections(anna).singleOrNull()!!, MessageType.PLAN, PlanBody.serializer(), bad)
        exchange(coach, student)
        val day = assertNotNull(student.p2.plans.studentDay(today))
        assertEquals(PlanEdits.MAX_NAME, day.planName.length)
        assertNull(day.day.targets?.kcal)
        assertEquals(120.0, day.day.targets?.protein)
        assertEquals(listOf(Meal.BREAKFAST), day.meals.map { it.meal })
        assertEquals(PlanEdits.MAX_DISH_NAME, day.meals.single().dishes.single().name.length)

        // Too many days: not a plan.
        coach.p2.sync.enqueue(coach.p2.sync.connections(anna).singleOrNull()!!, MessageType.PLAN, PlanBody.serializer(), bad.copy(planId = "p2", days = (1..15).map { PlanDay(it) }))
        exchange(coach, student)
        assertEquals(1, student.p2.plans.studentPlanList().size)
        assertEquals("Maria", coachContact.name)
    }

    /** Refused before S5-03; what accepting it does is in `P2MutualTest`. */
    @Test
    fun aStudentsInviteToItsOwnCoachIsOfferedAsASecondConnection() = runTest {
        val (coach, student, anna) = connected()
        student.p2.identity.markPhraseConfirmed()
        student.p2.identity.setCoachMode(true)
        val invite = assertIs<P2Invites.Created.Done>(student.p2.invites.create()).invite
        val read = assertIs<P2Invites.Read.Ok>(coach.p2.invites.read(invite.token.link))
        assertEquals("Anna", read.alsoStudent, "the screen says that Anna is already this phone's student")
        assertNull(read.replacesCoach)
        // Reading changes nothing.
        assertEquals(ContactRole.STUDENT, coach.p2.sync.connections(anna).single().role)
    }

    @Test
    fun editorRules() {
        val plan = PlanEdits.empty("p", "December", today, days = 3)
            .addDish(1, Meal.BREAKFAST, oats)
            .setMealTargets(1, Meal.LUNCH, Macros(600.0, 45.0))
            .withDayTargets(1, Macros(1800.0))
        assertEquals(228.0 + 0.0, plan.day(1).planned().kcal!!, 0.01)

        // A meal is dishes or targets: setting targets drops the dishes, adding a dish drops the targets.
        val targets = plan.setMealTargets(1, Meal.BREAKFAST, Macros(400.0))
        assertEquals(PlanBody.TARGETS, targets.day(1).meal(Meal.BREAKFAST)!!.kind)
        assertEquals(PlanBody.DISHES, targets.addDish(1, Meal.BREAKFAST, banana).day(1).meal(Meal.BREAKFAST)!!.kind)

        // Copy a day: add to what is there; targets never overwrite.
        val day2 = plan.addDish(2, Meal.BREAKFAST, banana).setMealTargets(2, Meal.LUNCH, Macros(500.0)).copyDay(1, listOf(2, 3))
        assertEquals(listOf(banana, oats), day2.day(2).meal(Meal.BREAKFAST)!!.dishes)
        assertEquals(500.0, day2.day(2).meal(Meal.LUNCH)!!.targets!!.kcal)
        assertEquals(600.0, day2.day(3).meal(Meal.LUNCH)!!.targets!!.kcal)
        assertEquals(1800.0, day2.day(3).targets!!.kcal)

        assertEquals(14, plan.withDays(20).days.size)
        assertEquals(listOf(1), plan.withDays(1).days.map { it.day })
    }
}
