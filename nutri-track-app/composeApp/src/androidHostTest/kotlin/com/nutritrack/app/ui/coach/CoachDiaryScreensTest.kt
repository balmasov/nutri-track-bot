package com.nutritrack.app.ui.coach

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nutritrack.app.ui.students.DayTab
import com.nutritrack.app.ui.students.StudentDetailScreen
import com.nutritrack.app.ui.students.StudentDetailState
import com.nutritrack.app.ui.students.StudentStatus
import com.nutritrack.app.ui.theme.NutriTheme
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.p2.P2Copy
import com.nutritrack.shared.p2.envelope.AccessLevel
import com.nutritrack.shared.p2.envelope.SyncedDay
import com.nutritrack.shared.p2.envelope.SyncedItem
import kotlinx.datetime.LocalDate
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * S5-03 part 3 on screen: a coach who is also a student, the coach's own diary shared with a student, and "Copy to
 * my diary" on an entry, a meal, a day and a week of a day another phone shared. Every copy button says in words
 * what it copies, so a screen reader does not meet a row of nameless icons.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CoachDiaryScreensTest {
    @get:Rule
    val compose = createComposeRule()

    /** A Wednesday. */
    private val today = LocalDate(2026, 12, 23)

    private val fullDay = SyncedDay(
        today.toString(), kcal = 620.0, protein = 31.0, fat = 12.0, carbs = 80.0, entries = 3,
        items = listOf(
            SyncedItem("breakfast", "Oatmeal", grams = 250.0, kcal = 180.0),
            SyncedItem("lunch", "Chicken soup", grams = 400.0, kcal = 240.0),
            SyncedItem("breakfast", "Banana", grams = 120.0, kcal = 200.0),
        ),
    )

    private fun student(day: DayTab, level: AccessLevel = AccessLevel.FULL, sharesMine: AccessLevel = AccessLevel.PLANS_ONLY, canSend: Boolean = true) =
        StudentDetailState(
            name = "Anna", status = StudentStatus.Active(level), level = level, since = "Dec 1", lastUpdate = "Dec 23, 9:10 AM",
            date = today, today = today, day = day, offlineOnly = false, canSend = canSend, sharesMine = sharesMine,
        )

    @Test
    fun aStudentsFullDayOffersACopyOfEachEntryEachMealTheDayAndTheWeek() {
        val asked = mutableListOf<P2Copy.What>()
        compose.setContent {
            NutriTheme {
                StudentDetailScreen(
                    student(DayTab.Shown(fullDay, totalsOnly = false)),
                    onBack = {}, onDateChange = {}, onRemove = {}, onInviteAgain = {}, onFoodDatabases = {}, onCopy = { asked += it },
                )
            }
        }
        // By meal, in the diary's order, with the energy of the meal.
        compose.onNodeWithText("Breakfast").assertExists()
        compose.onNodeWithText("Lunch").assertExists()
        compose.onNodeWithText("Dinner").assertDoesNotExist()
        compose.onNodeWithText("380\u00a0kcal").assertExists()

        compose.onNodeWithContentDescription("Copy Banana to my diary").performScrollTo().performClick()
        // The entry is named by its place in the day as it was sent, not by its place on the screen.
        assertEquals(P2Copy.What.Entry(today, 2), asked.last())
        compose.onNodeWithContentDescription("Copy Lunch to my diary").performScrollTo().performClick()
        assertEquals(P2Copy.What.MealOf(today, Meal.LUNCH), asked.last())
        compose.onNodeWithText("Copy day to my diary").performScrollTo().performClick()
        assertEquals(P2Copy.What.Day(today), asked.last())
        // The week as the calendar shows it: from Sunday the 20th.
        compose.onNodeWithText("Copy week to my diary").performScrollTo().performClick()
        assertEquals(P2Copy.What.Week(LocalDate(2026, 12, 20)), asked.last())
        assertEquals(4, asked.size)
    }

    @Test
    fun aDayOfTotalsOnlyHasNothingToCopyAndAnEmptyDayOffersOnlyTheWeek() {
        var state by mutableStateOf(
            student(DayTab.Shown(SyncedDay(today.toString(), kcal = 450.0, entries = 2), totalsOnly = true), level = AccessLevel.TOTALS),
        )
        compose.setContent {
            NutriTheme {
                StudentDetailScreen(state, onBack = {}, onDateChange = {}, onRemove = {}, onInviteAgain = {}, onFoodDatabases = {})
            }
        }
        compose.onNodeWithText("Without the list of foods").assertExists()
        compose.onNodeWithText("Copy day to my diary").assertDoesNotExist()
        compose.onNodeWithText("Copy week to my diary").assertDoesNotExist()

        // The full diary, and nothing logged on this day: other days of the week may have something.
        state = student(DayTab.Shown(null, totalsOnly = false))
        compose.onNodeWithText("Nothing logged on this day, or it hasn’t arrived yet.").assertExists()
        compose.onNodeWithText("Copy day to my diary").assertDoesNotExist()
        compose.onNodeWithText("Copy week to my diary").assertExists()
    }

    @Test
    fun theCoachChoosesWhatAStudentSeesOfItsOwnDiaryAndItStartsAtNothing() {
        var shared: AccessLevel? = null
        // The student shares daily totals: what the coach shares back is its own choice and its own line.
        var state by mutableStateOf(
            student(DayTab.Shown(SyncedDay(today.toString(), kcal = 450.0, entries = 2), totalsOnly = true), level = AccessLevel.TOTALS),
        )
        compose.setContent {
            NutriTheme {
                StudentDetailScreen(
                    state, onBack = {}, onDateChange = {}, onRemove = {}, onInviteAgain = {}, onFoodDatabases = {},
                    onShareMine = { shared = it },
                )
            }
        }
        compose.onNodeWithText("Access").performClick()
        compose.onNodeWithText("Your diary").performScrollTo().assertExists()
        compose.onNodeWithText("What Anna sees of your diary").assertExists()
        compose.onNodeWithText("Nothing").assertExists()
        compose.onNodeWithText("Anna can see your diary, read-only, and copy from it into their own, if you turn this on. It is off by default.")
            .assertExists()

        compose.onNodeWithText("Change").performScrollTo().performClick()
        // The dialog opens on what is set now; nothing is sent before Save.
        compose.onAllNodesWithText("Nothing").onLast().assertIsSelected()
        compose.onNodeWithText("Full diary: what I ate, how much and when").performClick()
        assertNull(shared)
        compose.onNodeWithText("Save").performClick()
        assertEquals(AccessLevel.FULL, shared)

        state = state.copy(sharesMine = AccessLevel.FULL)
        compose.onNodeWithText("Full diary").assertExists()

        // A student this phone can no longer reach is not offered anything.
        state = state.copy(canSend = false)
        compose.onNodeWithText("What Anna sees of your diary").assertDoesNotExist()
    }

    @Test
    fun theStudentSeesWhatTheCoachSharesAndOpensItOnlyWhenThereIsSomething() {
        var opened = 0
        var state by mutableStateOf(
            StudentPartState(
                coachName = "Maria", since = "Dec 1", level = AccessLevel.TOTALS, recipes = false, stoppedOn = null, goneOn = null,
                lastSent = "Dec 23", offlineOnly = false,
            ),
        )
        compose.setContent {
            NutriTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    StudentPart(state, onChange = {}, onStop = {}, onLeave = {}, onFoodDatabases = {}, onOpenCoachDiary = { opened++ })
                }
            }
        }
        compose.onNodeWithText("Coach’s diary").performScrollTo().assertExists()
        compose.onNodeWithText("Maria doesn’t share it with you").assertExists()
        compose.onNodeWithText("Open").assertDoesNotExist()

        state = state.copy(coachShares = AccessLevel.TOTALS)
        compose.onNodeWithText("Maria shares daily totals with you").assertExists()
        state = state.copy(coachShares = AccessLevel.FULL)
        compose.onNodeWithText("Maria shares the full diary with you").assertExists()
        compose.onNodeWithText("Open").performScrollTo().performClick()
        assertEquals(1, opened)
    }

    @Test
    fun theCoachsDiaryIsReadOnlyWithCopiesWhenTheFoodsAreShared() {
        val asked = mutableListOf<P2Copy.What>()
        var state by mutableStateOf(
            CoachDiaryState(coachName = "Maria", totalsOnly = false, date = today, today = today, day = fullDay, lastUpdate = "Dec 23, 8:00 AM"),
        )
        compose.setContent {
            NutriTheme { CoachDiaryScreen(state, onBack = {}, onDateChange = {}, onCopy = { asked += it }) }
        }
        compose.onNodeWithText("Maria’s diary").assertExists()
        compose.onNodeWithText("Last update received Dec 23, 8:00 AM").assertExists()
        compose.onNodeWithText("Oatmeal").assertExists()
        compose.onNodeWithContentDescription("Copy Oatmeal to my diary").performClick()
        assertEquals(P2Copy.What.Entry(today, 0), asked.last())
        compose.onNodeWithContentDescription("Copy Breakfast to my diary").performClick()
        assertEquals(P2Copy.What.MealOf(today, Meal.BREAKFAST), asked.last())
        compose.onNodeWithText("Copy day to my diary").performScrollTo().performClick()
        assertEquals(P2Copy.What.Day(today), asked.last())
        compose.onNodeWithText("Copy week to my diary").performScrollTo().performClick()
        assertEquals(P2Copy.What.Week(LocalDate(2026, 12, 20)), asked.last())

        // Totals only: the numbers of the day, a line that says why nothing can be copied, and no copy button.
        state = state.copy(totalsOnly = true, day = SyncedDay(today.toString(), kcal = 620.0, entries = 3))
        compose.onNodeWithText("Maria shares daily totals only, so there are no foods to copy.").assertExists()
        compose.onNodeWithText("Copy day to my diary").assertDoesNotExist()
        compose.onNodeWithText("Copy week to my diary").assertDoesNotExist()

        state = state.copy(totalsOnly = false, day = null, lastUpdate = null)
        compose.onNodeWithText("No update received yet").assertExists()
        compose.onNodeWithText("Nothing logged on this day, or it hasn’t arrived yet.").assertExists()
    }

    @Test
    fun acceptingTheInviteOfOnesOwnStudentSaysBothConnectionsStay() {
        var started = 0
        compose.setContent {
            NutriTheme {
                AcceptInviteScreen(
                    state = AcceptUi.Consent("Anna", "Maria", AccessLevel.PLANS_ONLY, recipes = false, alsoStudent = "Anna"),
                    onBack = {}, onName = {}, onLevel = {}, onRecipes = {}, onPreview = {}, onServerDetails = {},
                    onStart = { started++ }, onRetry = {}, onFoodDatabases = {},
                )
            }
        }
        compose.onNodeWithText("Anna wants to be your coach").assertExists()
        compose.onNodeWithText(
            "Anna is your student and stays your student. After this, Anna is also your coach. " +
                "What each of you shares with the other is set separately.",
        ).assertExists()
        // The same consent as with anyone else: the least sharing is preselected.
        compose.onNodeWithText("Nothing. I only receive plans.").assertIsSelected()
        compose.onNodeWithText("Start sharing").performScrollTo().performClick()
        assertEquals(1, started)
    }

    @Test
    fun copyArgumentsSurviveTheRouteAndAStrangeRouteCopiesNothing() {
        for (what in listOf(
            P2Copy.What.Entry(today, 4), P2Copy.What.MealOf(today, Meal.DINNER), P2Copy.What.Day(today), P2Copy.What.Week(LocalDate(2026, 12, 20)),
        )) {
            val route = CopyArgs.fromStudent("anna", what)
            assertEquals(what, CopyArgs.what(route.kind, route.date, route.meal, route.index))
            val other = CopyArgs.fromCoach("maria", what)
            assertEquals(what, CopyArgs.what(other.kind, other.date, other.meal, other.index))
        }
        assertNull(CopyArgs.what("meal", today.toString(), "brunch", 0))
        assertNull(CopyArgs.what("month", today.toString(), null, 0))
        assertNull(CopyArgs.what("day", "yesterday", null, 0))
    }
}
