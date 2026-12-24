package com.nutritrack.app.ui.diary

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import com.nutritrack.app.ui.components.NutriListRow
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * A diary row is deleted by one swipe to the left (S5-03 part 1), and by nothing less: a short pull comes back, a
 * swipe to the right is left to the day view (it changes the day), and a tap still opens the row. The row's own
 * "Delete" action for TalkBack stays where it was, so nobody needs the gesture.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SwipeToDeleteTest {
    @get:Rule
    val compose = createComposeRule()

    private var deleted = 0
    private var opened = 0

    /** What the day view around the row gets: sideways drags the row did not take, in pixels. */
    private var dayDrag = 0f
    private var enabled by mutableStateOf(true)

    private fun show() = compose.setContent {
        MaterialTheme {
            Column(
                Modifier.width(400.dp).pointerInput(Unit) {
                    detectHorizontalDragGestures { _, amount -> dayDrag += amount }
                },
            ) {
                SwipeToDelete(enabled = enabled, onDelete = { deleted++ }) {
                    NutriListRow(
                        headline = "Oatmeal, dry",
                        value = "228 kcal",
                        valueSupporting = "60 g",
                        onClick = { opened++ },
                        modifier = Modifier.semantics {
                            customActions = listOf(CustomAccessibilityAction("Delete") { deleted++; true })
                        },
                    )
                }
            }
        }
    }

    private val row get() = compose.onNodeWithText("Oatmeal, dry")

    @Test
    fun aSwipeToTheLeftDeletesOnce() {
        show()
        row.performTouchInput { swipeLeft(startX = right - 10f, endX = left + 10f, durationMillis = 300) }
        compose.waitForIdle()
        assertEquals(1, deleted)
        assertEquals(0, opened)
        assertEquals(0f, dayDrag, "the day must not change as well")
    }

    @Test
    fun aShortSlowPullComesBack() {
        show()
        // A quarter of the row, slowly: neither far enough nor a flick.
        row.performTouchInput { swipeLeft(startX = centerX, endX = centerX - width * 0.25f, durationMillis = 1500) }
        compose.waitForIdle()
        assertEquals(0, deleted)
        // And the row is where it was: a tap opens it.
        row.performClick()
        assertEquals(1, opened)
    }

    @Test
    fun aQuickFlickDeletesFromAShortWay() {
        show()
        row.performTouchInput { swipeLeft(startX = centerX, endX = centerX - width * 0.25f, durationMillis = 60) }
        compose.waitForIdle()
        assertEquals(1, deleted)
    }

    @Test
    fun aSwipeToTheRightIsTheDays() {
        show()
        row.performTouchInput { swipeRight(startX = left + 10f, endX = right - 10f, durationMillis = 300) }
        compose.waitForIdle()
        assertEquals(0, deleted)
        assertTrue(dayDrag > 0f, "the day view gets the swipe to the right: $dayDrag")
    }

    @Test
    fun whileSelectingASwipeDeletesNothing() {
        enabled = false
        show()
        row.performTouchInput { swipeLeft(startX = right - 10f, endX = left + 10f, durationMillis = 300) }
        compose.waitForIdle()
        assertEquals(0, deleted)
        assertTrue(dayDrag < 0f, "then it is the day's swipe: $dayDrag")
    }

    @Test
    fun theRowKeepsItsDeleteActionForTalkBack() {
        show()
        val actions = assertNotNull(row.fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions))
        val delete = actions.single { it.label == "Delete" }
        compose.runOnIdle { delete.action() }
        assertEquals(1, deleted)
    }
}
