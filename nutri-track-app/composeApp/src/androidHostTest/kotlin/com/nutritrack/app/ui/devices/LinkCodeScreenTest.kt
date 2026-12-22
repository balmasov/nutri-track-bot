package com.nutritrack.app.ui.devices

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nutritrack.app.core.LinkCodeUi
import com.nutritrack.app.ui.theme.NutriTheme
import com.nutritrack.shared.p2.RelayProblem
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals

/** The new phone's code: the code, its time, every reason why there is none, and the other phone's name at the end. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LinkCodeScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf<LinkCodeUi?>(LinkCodeUi.Making)
    private val done = mutableListOf<String>()

    private fun show() = compose.setContent {
        NutriTheme {
            state?.let {
                LinkCodeScreen(
                    it, onBack = {}, onNewCode = { done += "new" }, onFoodDatabases = { done += "food" }, onDone = { done += "done" }, now = { 0 },
                )
            }
        }
    }

    private fun set(next: LinkCodeUi?) {
        state = next
        compose.waitForIdle()
    }

    @Test
    fun theCodeIsShownWithItsTimeAndWithoutScreenshots() {
        show()
        compose.onNodeWithText("Making a code…").assertExists()
        set(LinkCodeUi.Ready("nutritrack://link/" + "A".repeat(128), expiresAt = 299_000))
        compose.onNodeWithContentDescription("QR code for linking your other phone").assertExists()
        compose.onNodeWithText("Valid for 4:59 more, for one phone").assertExists()
        compose.onNodeWithText("Waiting for the other phone…").assertExists()
        assertEquals(true, secure())
        set(null)
        assertEquals(false, secure())
    }

    @Test
    fun aMissingConnectionIsSaid() {
        show()
        set(LinkCodeUi.Ready("nutritrack://link/A", 299_000, connected = false))
        compose.onNodeWithText("No connection to our server right now", substring = true).assertExists()
    }

    @Test
    fun anExpiredCodeOffersANewOne() {
        show()
        set(LinkCodeUi.Expired)
        compose.onNodeWithText("The code has expired: it is valid for 5 minutes.").assertExists()
        compose.onNodeWithText("Show a new code").performClick()
        assertEquals(listOf("new"), done)
    }

    @Test
    fun everyReasonForNoCodeHasItsText() {
        show()
        set(LinkCodeUi.Failed(RelayProblem.OFFLINE_ONLY))
        compose.onNodeWithText("Offline-only mode is on", substring = true).assertExists()
        set(LinkCodeUi.Failed(RelayProblem.UPDATE_REQUIRED))
        compose.onNodeWithText("Please update the app").assertExists()
        set(LinkCodeUi.Failed(RelayProblem.UNREACHABLE))
        compose.onNodeWithText("Try again").performClick()
        set(LinkCodeUi.Failed(RelayProblem.REFUSED))
        compose.onNodeWithText("Couldn’t make a code on this phone. Restart the app and try again.").assertExists()
        assertEquals(listOf("new"), done)
    }

    @Test
    fun successShowsTheOtherPhonesName() {
        show()
        set(LinkCodeUi.Linked("Phone"))
        compose.onNodeWithText("Linked with “Phone”").assertExists()
        compose.onNodeWithText("Done").performClick()
        assertEquals(listOf("done"), done)
    }

    @Test
    fun theTimeLeftHasMinutesAndSeconds() {
        assertEquals("5:00", minutesAndSeconds(300_000))
        assertEquals("0:09", minutesAndSeconds(9_999))
        assertEquals("0:00", minutesAndSeconds(-1))
    }

    private fun secure() = compose.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0
}
