package com.nutritrack.app.ui.onboarding

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FirstRunTest {
    private fun stage(onboarded: Boolean = true, goalPrompted: Boolean = false, hasGoal: Boolean = false, entries: Boolean = false) =
        FirstRun.stage(onboarded, goalPrompted, hasGoal, entries)

    @Test
    fun aNewUserGoesWelcomeFirstLogGoalDone() {
        assertEquals(FirstRunStage.WELCOME, stage(onboarded = false))
        assertEquals(FirstRunStage.FIRST_LOG, stage())
        assertEquals(FirstRunStage.GOAL_OFFER, stage(entries = true))
        assertEquals(FirstRunStage.DONE, stage(entries = true, goalPrompted = true))
    }

    @Test
    fun undoingTheFirstEntryBringsTheFirstLogCardBack() {
        assertEquals(FirstRunStage.FIRST_LOG, stage(entries = false))
    }

    @Test
    fun anEmptyDiaryLaterOnIsNotAFirstRun() {
        assertEquals(FirstRunStage.DONE, stage(entries = false, goalPrompted = true))
        assertEquals(FirstRunStage.DONE, stage(entries = false, hasGoal = true))
    }

    @Test
    fun aGoalSetElsewhereEndsTheOffer() {
        assertEquals(FirstRunStage.DONE, stage(entries = true, hasGoal = true))
    }

    @Test
    fun nothingAsksForAGoalOnADayWhereTheCoachsPlanSetsOne() {
        assertNull(FirstRun.card(FirstRunStage.GOAL_OFFER, goalFromPlan = true))
        assertEquals(FirstRunStage.GOAL_OFFER, FirstRun.card(FirstRunStage.GOAL_OFFER, goalFromPlan = false))
        assertEquals(FirstRunStage.FIRST_LOG, FirstRun.card(FirstRunStage.FIRST_LOG, goalFromPlan = true))
        assertNull(FirstRun.card(FirstRunStage.DONE, goalFromPlan = false))
    }

    @Test
    fun aRestoredDiarySkipsWelcome() {
        assertEquals(FirstRunStage.DONE, stage(onboarded = false, entries = true))
    }

    @Test
    fun theGoalFieldTakesAWholePositiveNumber() {
        assertEquals(2000, GoalInput.parseKcal("2000"))
        assertEquals(1801, GoalInput.parseKcal("1800,6"))
        assertNull(GoalInput.parseKcal(""))
        assertNull(GoalInput.parseKcal("0"))
        assertNull(GoalInput.parseKcal("abc"))
        assertNull(GoalInput.parseKcal("25000"))
        assertEquals("2000", GoalInput.sanitize("2 000 kcal"))
        assertEquals("12345", GoalInput.sanitize("1234567"))
    }
}
