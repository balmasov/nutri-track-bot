package com.nutritrack.app.ui.plans

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.nutritrack.app.ui.components.rememberUndoSnackbar
import com.nutritrack.app.ui.diary.PlannedBlock
import com.nutritrack.app.ui.diary.SummaryCard
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.theme.NutriTheme
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.goals.DailyGoals
import com.nutritrack.shared.goals.DaySummary
import com.nutritrack.shared.goals.GoalSetter
import com.nutritrack.shared.p2.P2Plans
import com.nutritrack.shared.p2.PlanEdits
import com.nutritrack.shared.p2.PlanEdits.addDish
import com.nutritrack.shared.p2.PlanEdits.setMealTargets
import com.nutritrack.shared.p2.PlanEdits.withDayTargets
import com.nutritrack.shared.p2.envelope.Macros
import com.nutritrack.shared.p2.envelope.PlanBody
import com.nutritrack.shared.p2.envelope.PlanDay
import com.nutritrack.shared.p2.envelope.PlanDish
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals

/** The coach's Plan tab and editor (UX 3.10) and the student's planned meal (UX 3.1) say each state and wire their buttons. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlanScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private val oats = PlanDish("Oats", 60.0, Macros(380.0, 13.2, 6.9, 67.7))
    private val banana = PlanDish("Banana", 120.0, Macros(89.0, 1.1, 0.3, 22.8))
    private val start = LocalDate(2026, 12, 16)

    @Test
    fun thePlanTabSaysEachSendState() {
        var new = 0
        var sent = 0
        var plan by mutableStateOf<PlanSummary?>(null)
        var canSend by mutableStateOf(true)
        compose.setContent {
            NutriTheme {
                PlanPart(plan, "Anna", canSend, onNew = { new++ }, onEdit = {}, onSend = { sent++ }, onSaveTemplate = {})
            }
        }
        compose.onNodeWithText("No plan yet. Make one from scratch or from a template, then send it.").assertExists()
        compose.onNodeWithText("New plan").performClick()
        assertEquals(1, new)

        plan = PlanSummary("p", "December", start, LocalDate(2026, 12, 22), P2Plans.Status.Draft)
        compose.onNodeWithText("Draft, not sent yet").assertExists()
        compose.onNodeWithText("Send").performClick()
        assertEquals(1, sent)

        plan = plan!!.copy(status = P2Plans.Status.Sent(SENT_AT, received = false, receivedAt = null, changes = false))
        compose.onNodeWithText("waiting for the student’s phone", substring = true).assertExists()
        compose.onNodeWithText("Send").assertDoesNotExist()

        plan = plan!!.copy(status = P2Plans.Status.Sent(SENT_AT, received = true, receivedAt = SENT_AT, changes = true))
        compose.onNodeWithText("· received", substring = true).assertExists()
        compose.onNodeWithText("Changes not sent yet").assertExists()
        compose.onNodeWithText("Send").assertExists()

        canSend = false
        compose.onNodeWithText("Plans can’t be sent: Anna is not connected.").assertExists()
    }

    @Test
    fun theEditorShowsLiveTotalsAndAsksBeforeDeletingADraft() {
        var body = PlanEdits.empty("p", "December", start, 3)
            .withDayTargets(1, Macros(kcal = 1800.0, protein = 130.0))
            .addDish(1, Meal.BREAKFAST, oats)
            .addDish(1, Meal.BREAKFAST, banana)
            .setMealTargets(1, Meal.LUNCH, Macros(kcal = 600.0))
        var discarded = 0
        var status by mutableStateOf<P2Plans.Status>(P2Plans.Status.Draft)
        compose.setContent {
            NutriTheme {
                PlanEditorScreen(
                    plan = P2Plans.CoachPlan("p", "anna", body, status), studentName = "Anna", canSend = true, day = 1,
                    onDay = {}, onEdit = { body = it(body) }, onSend = {}, onDiscard = { discarded++ }, onSaveTemplate = {},
                    onAddFood = {}, onBack = {},
                )
            }
        }
        compose.onNodeWithText("Day target: 1,800\u00a0kcal · protein 130\u00a0g", substring = true).assertExists()
        // 60 g oats (228 kcal) + 120 g banana (106.8 kcal)
        compose.onNodeWithText("Planned: 335\u00a0kcal", substring = true).assertExists()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Targets: 600\u00a0kcal"))
        compose.onNodeWithText("Targets: 600\u00a0kcal").assertExists()
        compose.onNodeWithText("Send").assertIsEnabled()

        compose.onNodeWithContentDescription("Plan menu").performClick()
        compose.onNodeWithText("Delete draft").performClick()
        compose.onNodeWithText("Delete this draft?").assertExists()
        assertEquals(0, discarded)
        compose.onAllNodesWithText("Delete draft").onLast().performClick()
        assertEquals(1, discarded)

        status = P2Plans.Status.Sent(SENT_AT, received = true, receivedAt = SENT_AT, changes = false)
        compose.onNodeWithText("Send").assertIsNotEnabled()
        status = P2Plans.Status.Sent(SENT_AT, received = true, receivedAt = SENT_AT, changes = true)
        compose.onNodeWithText("Changes not sent yet", substring = true).assertExists()
        compose.onNodeWithText("Send").assertIsEnabled()
    }

    @Test
    fun aTemplateIsDeletedAtOnceAndUndoShowsInsideTheDialog() {
        val body = PlanBody(planId = "", version = 1, name = "Cutting week", startDate = start.toString(), days = listOf(PlanDay(1), PlanDay(2)))
        val template = P2Plans.Template("t", "Cutting week", body)
        var templates by mutableStateOf(listOf(template))
        var created: PlanBody? = null
        compose.setContent {
            NutriTheme {
                val undo = rememberUndoSnackbar()
                val scope = rememberCoroutineScope()
                NewPlanDialog(
                    defaultStart = start,
                    templates = templates,
                    onCreate = { _, _, _, from -> created = from },
                    onDeleteTemplate = {
                        templates = emptyList()
                        scope.launch { if (undo.show("Template deleted")) templates = listOf(template) }
                    },
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("Cutting week").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Delete template Cutting week").performScrollTo().performClick()
        compose.onNodeWithText("Cutting week").assertDoesNotExist()
        compose.onNodeWithText("Template deleted").assertIsDisplayed()
        // The deleted template is no longer what the new plan starts from.
        compose.onNodeWithText("Create").performClick()
        assertEquals(null, created)

        compose.onNodeWithText("Undo").performClick()
        compose.onNodeWithText("Cutting week").performScrollTo().performClick()
        compose.onNodeWithText("Create").performClick()
        assertEquals(body, created)
    }

    @Test
    fun aGoalFromTheCoachsPlanIsSaidAndNothingAsksForOne() {
        var goals by mutableStateOf<DailyGoals?>(DailyGoals(1800.0, typedProtein = 130.0, setBy = GoalSetter.COACH))
        compose.setContent {
            NutriTheme {
                SummaryCard(DaySummary.of(start, emptyList(), goals, lite = false), LocalFormatters.current, onSetGoal = {})
            }
        }
        compose.onNodeWithText("Goal from your coach’s plan").assertExists()
        compose.onNodeWithText("Set a goal").assertDoesNotExist()

        goals = DailyGoals(2200.0)
        compose.onNodeWithText("Goal from your coach’s plan").assertDoesNotExist()
        compose.onNodeWithText("Set a goal").assertDoesNotExist()

        goals = null
        compose.onNodeWithText("Goal from your coach’s plan").assertDoesNotExist()
        compose.onNodeWithText("Set a goal").assertExists()
    }

    @Test
    fun aSentPlanCanBeWithdrawnAfterAQuestionAndSentAgain() {
        var sent = 0
        var withdrawn = 0
        var plan by mutableStateOf(
            PlanSummary("p", "December", start, LocalDate(2026, 12, 22), P2Plans.Status.Sent(SENT_AT, received = true, receivedAt = SENT_AT, changes = false)),
        )
        compose.setContent {
            NutriTheme {
                PlanPart(plan, "Anna", canSend = true, onNew = {}, onEdit = {}, onSend = { sent++ }, onSaveTemplate = {}, onWithdraw = { withdrawn++ })
            }
        }
        compose.onNodeWithText("Withdraw plan").performClick()
        compose.onNodeWithText("Withdraw the plan?").assertExists()
        compose.onNodeWithText("Anna’s diary from today on", substring = true).assertExists()
        assertEquals(0, withdrawn)
        compose.onNodeWithText("Withdraw").performClick()
        assertEquals(1, withdrawn)

        plan = plan.copy(status = P2Plans.Status.Withdrawn(SENT_AT, LocalDate(2026, 12, 18), changes = false))
        compose.onNodeWithText("Withdrawn on", substring = true).assertExists()
        compose.onNodeWithText("Withdraw plan").assertDoesNotExist()
        compose.onNodeWithText("Send again").performClick()
        assertEquals(1, sent)

        // With unsent changes, Send sends them (and ends the withdrawal).
        plan = plan.copy(status = P2Plans.Status.Withdrawn(SENT_AT, LocalDate(2026, 12, 18), changes = true))
        compose.onNodeWithText("Changes not sent yet").assertExists()
        compose.onNodeWithText("Send").performClick()
        assertEquals(2, sent)
    }

    @Test
    fun theEditorMenuWithdrawsASentPlanAndSendsAWithdrawnOneAgain() {
        val body = PlanEdits.empty("p", "December", start, 3).addDish(1, Meal.BREAKFAST, oats)
        var withdrawn = 0
        var status by mutableStateOf<P2Plans.Status>(P2Plans.Status.Sent(SENT_AT, received = true, receivedAt = SENT_AT, changes = false))
        compose.setContent {
            NutriTheme {
                PlanEditorScreen(
                    plan = P2Plans.CoachPlan("p", "anna", body, status), studentName = "Anna", canSend = true, day = 1,
                    onDay = {}, onEdit = {}, onSend = {}, onDiscard = {}, onSaveTemplate = {},
                    onAddFood = {}, onBack = {}, onWithdraw = { withdrawn++ },
                )
            }
        }
        compose.onNodeWithContentDescription("Plan menu").performClick()
        compose.onNodeWithText("Withdraw plan").performClick()
        compose.onNodeWithText("Withdraw").performClick()
        assertEquals(1, withdrawn)

        status = P2Plans.Status.Withdrawn(SENT_AT, LocalDate(2026, 12, 18), changes = false)
        compose.onNodeWithText("Send again").assertIsEnabled()
        compose.onNodeWithText("Withdrawn on", substring = true).assertExists()
    }

    @Test
    fun aMealKeptFromAWithdrawnPlanSaysSo() {
        val planned = P2Plans.PlannedMeal(Meal.BREAKFAST, PlanBody.DISHES, listOf(oats), null, P2Plans.MealState.EATEN, LocalDate(2026, 12, 16))
        compose.setContent {
            NutriTheme { PlannedBlock(planned, enabled = true, onAte = {}, onEdit = {}, onSkip = {}, onUndo = {}) }
        }
        compose.onNodeWithText("Eaten as planned").assertExists()
        compose.onNodeWithText("Withdrawn by the coach on", substring = true).assertExists()
    }

    @Test
    fun aPlannedMealOffersOneActionAndThenUndo() {
        var ate = 0
        var skipped = 0
        var undone = 0
        var planned by mutableStateOf(P2Plans.PlannedMeal(Meal.BREAKFAST, PlanBody.DISHES, listOf(oats), null, P2Plans.MealState.PLANNED))
        compose.setContent {
            NutriTheme {
                PlannedBlock(planned, enabled = true, onAte = { ate++ }, onEdit = {}, onSkip = { skipped++ }, onUndo = { undone++ })
            }
        }
        compose.onNodeWithText("Plan: Oats 60", substring = true).assertExists()
        compose.onNodeWithText("Ate as planned").performClick()
        compose.onNodeWithText("Skip").performClick()
        assertEquals(1 to 1, ate to skipped)

        planned = planned.copy(state = P2Plans.MealState.EATEN)
        compose.onNodeWithText("Eaten as planned").assertExists()
        compose.onNodeWithText("Ate as planned").assertDoesNotExist()
        compose.onNodeWithText("Undo").performClick()
        assertEquals(1, undone)

        planned = P2Plans.PlannedMeal(Meal.LUNCH, PlanBody.TARGETS, emptyList(), Macros(kcal = 600.0, protein = 45.0), P2Plans.MealState.PLANNED)
        compose.onNodeWithText("Plan: 600\u00a0kcal · protein 45\u00a0g").assertExists()
        compose.onNodeWithText("Log what you eat as usual.").assertExists()
        compose.onNodeWithText("Ate as planned").assertDoesNotExist()
    }

    private companion object {
        const val SENT_AT = 1_797_000_000_000L
    }
}
