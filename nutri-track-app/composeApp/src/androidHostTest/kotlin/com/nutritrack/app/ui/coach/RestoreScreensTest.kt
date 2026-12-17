package com.nutritrack.app.ui.coach

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nutritrack.app.ui.theme.NutriTheme
import com.nutritrack.shared.p2.P2Identity
import com.nutritrack.shared.p2.envelope.AccessLevel
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals

/** After a restore (UX 6.5): the phrase or "without", a broken connection, a new connection that replaces one. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RestoreScreensTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun keysMissingOffersThePhraseOrGoingOnWithoutAfterAQuestion() {
        var entered = 0
        var without = 0
        compose.setContent {
            NutriTheme {
                CoachSettingsScreen(
                    state = CoachSettingsState(
                        coachActive = false, setupPending = false, name = "Maria", since = null, confirmedOn = null,
                        recheckOn = true, offlineOnly = false, keysMissing = true,
                    ),
                    onBack = {}, onTurnOn = {}, onContinueSetup = {}, onName = {}, onSeePhrase = {}, onRecheck = {},
                    onTurnOff = {}, onFoodDatabases = {}, onEnterPhrase = { entered++ }, onWithoutPhrase = { without++ },
                )
            }
        }
        compose.onNodeWithText("Recovery phrase needed").assertExists()
        compose.onNodeWithText("Turn on coach features", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Enter recovery phrase").performClick()
        assertEquals(1, entered)
        compose.onNodeWithText("I don’t have it").performClick()
        compose.onNodeWithText("Continue without the phrase?").assertExists()
        assertEquals(0, without)
        compose.onNodeWithText("Continue without").performClick()
        assertEquals(1, without)
    }

    @Test
    fun aWrongPhraseSaysWhy() {
        val error = P2Identity.PhraseResult.OTHER_IDENTITY
        compose.setContent { NutriTheme { RestorePhraseScreen(error, busy = false, onBack = {}, onRestore = {}) } }
        compose.onNodeWithText("This phrase belongs to another identity, not to the one in this backup.").assertExists()
        compose.onNodeWithText("Restore").assertExists()
    }

    @Test
    fun aBrokenConnectionAsksForANewInviteAndCanBeRemoved() {
        var left = 0
        compose.setContent {
            NutriTheme {
                StudentPart(
                    StudentPartState(
                        coachName = "Maria", since = "Dec 1", level = AccessLevel.TOTALS, recipes = false, stoppedOn = null,
                        goneOn = "Dec 17", lastSent = null, offlineOnly = false, broken = true,
                    ),
                    onChange = {}, onStop = {}, onLeave = { left++ }, onFoodDatabases = {},
                )
            }
        }
        compose.onNodeWithText("The connection with Maria can’t continue on this phone", substring = true).assertExists()
        compose.onNodeWithText("ended the connection", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Remove the connection").performClick()
        assertEquals(1, left)
    }

    @Test
    fun aNewConnectionForALostPhoneWarnsBeforeAccepting() {
        compose.setContent {
            NutriTheme {
                AcceptInviteScreen(
                    AcceptUi.Consent("Maria", "Anna", AccessLevel.PLANS_ONLY, recipes = false, replacesCoach = "Maria"),
                    onBack = {}, onName = {}, onLevel = {}, onRecipes = {}, onPreview = {}, onServerDetails = {}, onStart = {},
                    onRetry = {}, onFoodDatabases = {},
                )
            }
        }
        compose.onNodeWithText("check with Maria outside the app before you accept", substring = true).assertExists()
    }
}
