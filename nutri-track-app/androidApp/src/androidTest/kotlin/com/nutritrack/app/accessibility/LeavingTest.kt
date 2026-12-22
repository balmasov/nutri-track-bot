package com.nutritrack.app.accessibility

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import com.nutritrack.app.NutriApp
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * A double tap on Back leaves one screen, not two: the screen fades out and still takes the second tap. Before this was
 * caught (`ui/navigation/Leaving.kt`), it took the tab's first screen away as well and left an empty page.
 */
class LeavingTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun open() {
        val app = DemoApp.open()
        compose.setContent { NutriApp(app) }
    }

    @After
    fun deleteTheDatabase() = DemoApp.delete()

    @Test
    fun aDoubleTapOnBackLeavesOneScreen() {
        tap(hasContentDescription("Add food"))
        doubleTapBack()
        await(hasContentDescription("Day menu"))

        tap(hasText("More"))
        for (row in listOf("Goals", "Reminders", "Backup and export", "Food databases", "Coach and sharing", "Settings", "Privacy", "About")) {
            tap(hasText(row), scroll = true)
            doubleTapBack()
            await(hasText("Food databases") and hasClickAction())
        }

        // Two screens deep: the first one stays.
        tap(hasText("About"), scroll = true)
        tap(hasText("Open-source licences"))
        doubleTapBack()
        await(hasText("Source code"))
    }

    private fun doubleTapBack() {
        await(hasContentDescription("Back"))
        compose.onAllNodes(hasContentDescription("Back"))[0].performTouchInput { doubleClick() }
        compose.waitForIdle()
    }

    private fun tap(what: SemanticsMatcher, scroll: Boolean = false) {
        await(what and hasClickAction())
        val node = compose.onAllNodes(what and hasClickAction())[0]
        if (scroll) node.performScrollTo()
        node.performClick()
        compose.waitForIdle()
    }

    private fun await(what: SemanticsMatcher) = compose.waitUntil("shown: ${what.description}", TIMEOUT_MS) {
        compose.onAllNodes(what).fetchSemanticsNodes().isNotEmpty()
    }

    private companion object {
        const val TIMEOUT_MS = 20_000L
    }
}
