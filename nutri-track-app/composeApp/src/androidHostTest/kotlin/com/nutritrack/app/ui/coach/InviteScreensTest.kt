package com.nutritrack.app.ui.coach

import com.nutritrack.app.ui.theme.NutriTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.nutritrack.app.ui.students.DayTab
import com.nutritrack.app.ui.students.InviteRow
import com.nutritrack.app.ui.students.StudentDetailScreen
import com.nutritrack.app.ui.students.StudentDetailState
import com.nutritrack.shared.p2.envelope.SyncedDay
import kotlinx.datetime.LocalDate
import kotlin.test.assertTrue
import com.nutritrack.app.ui.students.StudentRow
import com.nutritrack.app.ui.students.StudentStatus
import com.nutritrack.app.ui.students.StudentsHomeScreen
import com.nutritrack.app.ui.students.StudentsHomeState
import com.nutritrack.shared.p2.envelope.AccessLevel
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Students list (3.8), a student (3.9) and the accept screen (3.11) show each state in words and wire their buttons. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InviteScreensTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun withoutStudentsTheListOffersTheFirstInvite() {
        var invited = 0
        students(StudentsHomeState(emptyList(), emptyList(), recheckDue = false, offlineOnly = false), onInvite = { invited++ })
        compose.onNodeWithText("No students yet. Invite your first student with a QR code or a link.").assertExists()
        compose.onNodeWithText("Invite a student").performClick()
        assertEquals(1, invited)
    }

    @Test
    fun eachStudentRowSaysItsStateAndFlaggedStudentsComeFirst() {
        var opened: String? = null
        students(
            StudentsHomeState(
                students = listOf(
                    row("a", "Anna", StudentStatus.Active(AccessLevel.TOTALS, todayKcal = 1420.0)),
                    row("b", "Boris", StudentStatus.Active(AccessLevel.PLANS_ONLY)),
                    row("c", "Chen", StudentStatus.Stopped("Dec 14")),
                    row("d", "Dana", StudentStatus.Left("Dec 15")),
                    row("e", "Emil", StudentStatus.Gone),
                    row("f", "Felix", StudentStatus.Active(AccessLevel.FULL)),
                    row("z", "Zoe", StudentStatus.Active(AccessLevel.FULL), flagDays = 3),
                ),
                invites = listOf(InviteRow("i1", "Dec 16")),
                recheckDue = false,
                offlineOnly = false,
            ),
            onOpenStudent = { opened = it },
        )
        compose.onNodeWithText("Students (7)").assertExists()
        compose.onNodeWithText("No entries for 2+ days (1)").assertExists()
        compose.onNodeWithText("No entries for 3\u00a0days").assertExists()
        compose.onNodeWithContentDescription("Needs attention").assertExists()
        compose.onNodeWithText("Everyone else").assertExists()
        // The flagged student is above everyone else, whatever the name.
        val zoe = compose.onNodeWithText("Zoe").fetchSemanticsNode().positionInRoot.y
        val anna = compose.onNodeWithText("Anna").fetchSemanticsNode().positionInRoot.y
        assertTrue(zoe < anna)
        compose.onNodeWithText("Daily totals · 1,420", substring = true).assertExists()
        compose.onNodeWithText("Full diary · nothing logged today").assertExists()
        compose.onNodeWithText("Plans only · not sharing a diary").assertExists()
        compose.onNodeWithText("Stopped sharing on Dec 14").assertExists()
        compose.onNodeWithText("Left on Dec 15").assertExists()
        compose.onNodeWithText("Can’t be reached any more").assertExists()
        compose.onNodeWithText("Sent Dec 16 · not accepted yet").assertExists()
        compose.onNodeWithText("Chen").performClick()
        assertEquals("c", opened)
    }

    @Test
    fun searchFiltersByName() {
        students(
            StudentsHomeState(
                students = listOf(row("a", "Anna", StudentStatus.Active(AccessLevel.FULL)), row("b", "Boris", StudentStatus.Active(AccessLevel.FULL))),
                invites = emptyList(),
                recheckDue = false,
                offlineOnly = false,
            ),
        )
        compose.onNodeWithContentDescription("Search students").performClick()
        compose.onNodeWithText("Search students").performTextInput("bor")
        compose.onNodeWithText("Boris").assertExists()
        compose.onNodeWithText("Anna").assertDoesNotExist()
        compose.onNodeWithText("Search students").performTextReplacement("xyz")
        compose.onNodeWithText("No student named “xyz”").assertExists()
    }

    @Test
    fun theDetailExplainsALockedDayAndOffersRemoveAndInviteAgain() {
        var removed = 0
        var again = 0
        val today = LocalDate(2026, 12, 16)
        var state by mutableStateOf(
            StudentDetailState(
                name = "Anna", status = StudentStatus.Active(AccessLevel.TOTALS), level = AccessLevel.TOTALS, since = "Dec 1",
                lastUpdate = "Dec 16, 9:10 AM", date = today, today = today,
                day = DayTab.Shown(SyncedDay(today.toString(), kcal = 450.0, entries = 1), totalsOnly = true), offlineOnly = false,
            ),
        )
        compose.setContent {
            NutriTheme {
                StudentDetailScreen(state, onBack = {}, onDateChange = {}, onRemove = { removed++ }, onInviteAgain = { again++ }, onFoodDatabases = {})
            }
        }
        compose.onNodeWithText("Last update received Dec 16, 9:10 AM").assertExists()
        compose.onNodeWithText("Anna shares daily totals only. Ask for the full diary if you need the list of foods.").assertExists()
        compose.onNodeWithText("Without the list of foods").assertExists()

        state = state.copy(day = DayTab.PlansOnly, level = AccessLevel.PLANS_ONLY, status = StudentStatus.Active(AccessLevel.PLANS_ONLY))
        compose.onNodeWithText("Anna receives plans and doesn’t share a diary.").assertExists()

        compose.onNodeWithText("Access").performClick()
        compose.onNodeWithText("Use Invite again if Anna has a new phone", substring = true).assertExists()
        compose.onNodeWithText("Remove student").performScrollTo().performClick()
        compose.onNodeWithText("Remove Anna?").assertExists()
        compose.onAllNodesWithText("Remove student").onLast().performClick()
        assertEquals(1, removed)

        state = state.copy(status = StudentStatus.Broken, day = DayTab.NoDiary)
        compose.onNodeWithText("Use Invite again", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Invite again").performScrollTo().performClick()
        assertEquals(1, again)
    }

    @Test
    fun theAcceptScreenPreselectsTheLeastSharingAndStartsOnlyOnTheButton() {
        var started = 0
        compose.setContent {
            NutriTheme {
                AcceptInviteScreen(
                    state = AcceptUi.Consent("Maria", "Anna", AccessLevel.PLANS_ONLY, recipes = false),
                    onBack = {}, onName = {}, onLevel = {}, onRecipes = {}, onPreview = {}, onServerDetails = {},
                    onStart = { started++ }, onRetry = {}, onFoodDatabases = {},
                )
            }
        }
        compose.onNodeWithText("Maria wants to be your coach").assertExists()
        compose.onNodeWithText("Nothing. I only receive plans.").assertIsSelected()
        assertEquals(0, started)
        compose.onNodeWithText("Start sharing").performScrollTo().performClick()
        assertEquals(1, started)
    }

    @Test
    fun aUsedInviteSaysSoInsteadOfAskingForConsent() {
        compose.setContent {
            NutriTheme {
                AcceptInviteScreen(
                    state = AcceptUi.Problem(AcceptUi.Problem.Kind.GONE),
                    onBack = {}, onName = {}, onLevel = {}, onRecipes = {}, onPreview = {}, onServerDetails = {},
                    onStart = {}, onRetry = {}, onFoodDatabases = {},
                )
            }
        }
        compose.onNodeWithText("This invite was already used, was cancelled or has expired. Ask your coach for a new one.")
            .assertExists()
        compose.onNodeWithText("Start sharing").assertDoesNotExist()
    }

    private fun row(id: String, name: String, status: StudentStatus, flagDays: Int? = null) =
        StudentRow(deviceId = id, name = name, status = status, flagDays = flagDays)

    private fun students(
        state: StudentsHomeState,
        onInvite: () -> Unit = {},
        onOpenStudent: (String) -> Unit = {},
    ) = compose.setContent {
        Themed {
            StudentsHomeScreen(
                state = state,
                onInvite = onInvite,
                onOpenInvite = {},
                onOpenStudent = onOpenStudent,
                onRecheck = {},
                onRecheckLater = {},
                onFoodDatabases = {},
            )
        }
    }

    @Composable
    private fun Themed(content: @Composable () -> Unit) = NutriTheme { content() }
}
