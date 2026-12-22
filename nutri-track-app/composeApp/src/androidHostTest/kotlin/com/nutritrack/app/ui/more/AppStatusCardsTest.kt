package com.nutritrack.app.ui.more

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nutritrack.app.ui.theme.NutriTheme
import com.nutritrack.shared.net.AppStatus
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals

/** What More says about the versions the server supports: required, newer, notice, and nothing at all. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppStatusCardsTest {
    @get:Rule
    val compose = createComposeRule()

    private var status by mutableStateOf(AppStatus())
    private var opened = 0
    private var dismissed = 0

    private fun more() = compose.setContent {
        NutriTheme {
            MoreScreen(
                MoreRowsState(null, "", false, "", "0.1", appStatus = status),
                onGoals = {}, onBackup = {}, onFoodDatabases = {}, onAbout = {},
                onOpenStore = { opened++ }, onDismissUpdate = { dismissed++ },
            )
        }
    }

    @Test
    fun aRequiredUpdateLeadsToTheStoreAndCannotBeClosed() {
        more()
        compose.onNodeWithText("Please update the app").assertDoesNotExist()
        status = AppStatus(updateRequired = true)
        compose.onNodeWithText("Please update the app").assertExists()
        compose.onNodeWithText("Everything on this phone keeps working", substring = true).assertExists()
        compose.onNodeWithContentDescription("Hide this line").assertDoesNotExist()
        compose.onNodeWithText("Open the store page").performClick()
        assertEquals(1, opened)
    }

    @Test
    fun aNewVersionIsOneLineThatCanBeClosed() {
        status = AppStatus(updateAvailable = true)
        more()
        compose.onNodeWithText("Please update the app").assertDoesNotExist()
        compose.onNodeWithContentDescription("Hide this line").performClick()
        assertEquals(1 to 0, dismissed to opened)
        compose.onNodeWithText("A new version of the app is available").performClick()
        assertEquals(1 to 1, dismissed to opened)
    }

    @Test
    fun aNoticeIsShownOnlyWhenTheAppKnowsIt() {
        status = AppStatus(noticeKey = "maintenance")
        more()
        compose.onNodeWithText("Maintenance on the NutriTrack server", substring = true).assertExists()
        status = AppStatus(noticeKey = "something_new")
        compose.onNodeWithText("Maintenance on the NutriTrack server", substring = true).assertDoesNotExist()
        compose.onNodeWithText("something_new", substring = true).assertDoesNotExist()
    }
}
