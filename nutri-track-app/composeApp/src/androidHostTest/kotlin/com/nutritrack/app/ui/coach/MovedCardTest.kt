package com.nutritrack.app.ui.coach

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nutritrack.app.ui.theme.NutriTheme
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals

/** "Your coach connection moved to another phone" (P2-DESIGN.md §3.2): says what happened, and claims back only after a warning. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MovedCardTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun theOldPhoneSaysTheConnectionMovedAndClaimsItBackAfterAWarning() {
        var used = 0
        compose.setContent { NutriTheme { MovedCard(since = "Dec 17", busy = false, onUseHere = { used++ }) } }
        compose.onNodeWithText("Your coach connection moved to another phone").assertExists()
        compose.onNodeWithText("Since Dec 17 another phone uses this coach connection", substring = true).assertExists()

        compose.onNodeWithText("Use it on this phone instead").performClick()
        compose.onNodeWithText("Use it on this phone?").assertExists()
        compose.onNodeWithText("The other phone stops at once", substring = true).assertExists()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(0, used)

        compose.onNodeWithText("Use it on this phone instead").performClick()
        compose.onNodeWithText("Use it here").performClick()
        assertEquals(1, used)
    }

    @Test
    fun theServerListNamesTheInstallationId() {
        compose.setContent { NutriTheme { ServerSeesList() } }
        compose.onNodeWithText("a random ID for this installation of the app", substring = true).assertExists()
    }
}
