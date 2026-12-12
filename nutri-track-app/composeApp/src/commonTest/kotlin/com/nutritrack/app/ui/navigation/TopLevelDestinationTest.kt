package com.nutritrack.app.ui.navigation

import kotlin.test.Test
import kotlin.test.assertEquals

class TopLevelDestinationTest {
    @Test
    fun fourDestinationsWithoutCoachMode() {
        assertEquals(
            listOf(
                TopLevelDestination.DIARY,
                TopLevelDestination.RECIPES,
                TopLevelDestination.REPORT,
                TopLevelDestination.MORE,
            ),
            visibleDestinations(coachMode = false),
        )
    }

    @Test
    fun studentsJoinsBetweenReportAndMoreWithCoachMode() {
        assertEquals(
            listOf(
                TopLevelDestination.DIARY,
                TopLevelDestination.RECIPES,
                TopLevelDestination.REPORT,
                TopLevelDestination.STUDENTS,
                TopLevelDestination.MORE,
            ),
            visibleDestinations(coachMode = true),
        )
    }

    @Test
    fun theBarHoldsThreeToFiveDestinations() {
        for (coachMode in listOf(false, true)) {
            assertEquals(true, visibleDestinations(coachMode).size in 3..5, "coachMode=$coachMode")
        }
    }
}
