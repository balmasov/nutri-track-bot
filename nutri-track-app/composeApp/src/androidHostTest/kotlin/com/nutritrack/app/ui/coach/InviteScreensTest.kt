package com.nutritrack.app.ui.coach

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nutritrack.app.ui.students.InviteRow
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

/** The Students list (UX 3.8) and the accept screen (UX 3.11) show each state in words and wire their buttons. */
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
    fun eachStudentRowSaysItsState() {
        students(
            StudentsHomeState(
                students = listOf(
                    row("a", "Anna", StudentStatus.Active(AccessLevel.TOTALS)),
                    row("b", "Boris", StudentStatus.Active(AccessLevel.PLANS_ONLY)),
                    row("c", "Chen", StudentStatus.Stopped("Dec 14")),
                    row("d", "Dana", StudentStatus.Left("Dec 15")),
                    row("e", "Emil", StudentStatus.Gone),
                ),
                invites = listOf(InviteRow("i1", "Dec 16")),
                recheckDue = false,
                offlineOnly = false,
            ),
        )
        compose.onNodeWithText("Students (5)").assertExists()
        compose.onNodeWithText("Daily totals").assertExists()
        compose.onNodeWithText("Plans only · not sharing a diary").assertExists()
        compose.onNodeWithText("Stopped sharing on Dec 14").assertExists()
        compose.onNodeWithText("Left on Dec 15").assertExists()
        compose.onNodeWithText("Can’t be reached any more").assertExists()
        compose.onNodeWithText("Sent Dec 16 · not accepted yet").assertExists()
    }

    @Test
    fun aBrokenConnectionOffersInviteAgainAndAnActiveOneRemove() {
        var again: String? = null
        var removed: String? = null
        students(
            StudentsHomeState(
                students = listOf(row("a", "Anna", StudentStatus.Active(AccessLevel.FULL)), row("b", "Boris", StudentStatus.Broken)),
                invites = emptyList(),
                recheckDue = false,
                offlineOnly = false,
            ),
            onInviteAgain = { again = it },
            onRemove = { removed = it },
        )
        compose.onNodeWithText("Boris").performClick()
        compose.onNodeWithText("Invite again").performClick()
        assertEquals("b", again)

        compose.onNodeWithText("Anna").performClick()
        compose.onNodeWithText("Remove student").performClick()
        compose.onNodeWithText("Remove Anna?").assertExists()
        compose.onNodeWithText("Remove student").performClick()
        assertEquals("a", removed)
    }

    @Test
    fun theAcceptScreenPreselectsTheLeastSharingAndStartsOnlyOnTheButton() {
        var started = 0
        compose.setContent {
            MaterialTheme {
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
            MaterialTheme {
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

    private fun row(id: String, name: String, status: StudentStatus) =
        StudentRow(deviceId = id, name = name, status = status, since = "Dec 1", level = AccessLevel.TOTALS)

    private fun students(
        state: StudentsHomeState,
        onInvite: () -> Unit = {},
        onInviteAgain: (String) -> Unit = {},
        onRemove: (String) -> Unit = {},
    ) = compose.setContent {
        Themed {
            StudentsHomeScreen(
                state = state,
                onInvite = onInvite,
                onOpenInvite = {},
                onInviteAgain = onInviteAgain,
                onRemove = onRemove,
                onRecheck = {},
                onRecheckLater = {},
                onFoodDatabases = {},
            )
        }
    }

    @Composable
    private fun Themed(content: @Composable () -> Unit) = MaterialTheme { content() }
}
