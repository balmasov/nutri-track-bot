package com.nutritrack.app.ui.text

import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.about_title
import com.nutritrack.app.resources.locale_tag
import com.nutritrack.app.resources.snackbar_logged
import org.junit.After
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.Test

/** The "Pad texts" debug setting reaches the screen, and switching it redraws the texts. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PaddedTextsTest {
    @get:Rule
    val compose = createComposeRule()

    @After
    fun off() {
        PseudoLength.enabled = false
    }

    @Test
    fun textsArePaddedWhileTheSettingIsOn() {
        compose.setContent {
            Text(stringResource(Res.string.about_title))
            Text(stringResource(Res.string.snackbar_logged, "Rice"))
        }
        compose.onNodeWithText("About").assertExists()
        compose.onNodeWithText("Logged: Rice").assertExists()

        PseudoLength.enabled = true
        compose.waitForIdle()
        compose.onNodeWithText("[About щщ]").assertExists()
        compose.onNodeWithText("[Logged: Rice щщщщщ]").assertExists()
    }

    /** The language tag is data: padded, it turned a Russian screen's dates and numbers English. */
    @Test
    fun theLanguageTagIsNeverPadded() {
        PseudoLength.enabled = true
        compose.setContent { Text("tag=" + stringResource(Res.string.locale_tag)) }
        compose.onNodeWithText("tag=en").assertExists()
    }
}
