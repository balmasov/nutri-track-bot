package com.nutritrack.app.ui.diary

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertTouchWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.nutritrack.app.ui.theme.NutriTheme
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The top bar while entries of a day are selected: it says how many, "Delete" says how many it deletes, the other
 * actions are in a menu by their names, and with nothing selected there is nothing to do. In Russian at 200 % font
 * size the count is still whole and every button keeps its 48 dp.
 */
@RunWith(RobolectricTestRunner::class)
// A Pixel 10 in portrait.
@Config(sdk = [34], qualifiers = "w411dp-h914dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SelectionTopBarTest {
    @get:Rule
    val compose = createComposeRule()

    private class Taps {
        val done = ArrayList<String>()
    }

    private fun show(count: Int, coach: Boolean = false, fontScale: Float = 1f): Taps {
        val taps = Taps()
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                NutriTheme {
                    SelectionTopBar(
                        count = count,
                        onClose = { taps.done += "close" },
                        onCopy = { taps.done += "copy" },
                        onMove = { taps.done += "move" },
                        onSaveAsMeal = { taps.done += "meal" },
                        onSaveAsTemplate = { taps.done += "template" },
                        onDelete = { taps.done += "delete" },
                        onToStudents = if (coach) ({ taps.done += "students" }) else null,
                    )
                }
            }
        }
        return taps
    }

    private fun layoutOf(text: String): TextLayoutResult {
        val node = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        return results.single()
    }

    @Test
    fun itSaysHowManyAndDeleteSaysHowManyItDeletes() {
        val taps = show(count = 3)
        // Read out when it changes.
        compose.onNodeWithText("3 selected").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
        compose.onNodeWithContentDescription("Delete 3\u00a0entries").assertIsEnabled().performClick()
        compose.onNodeWithContentDescription("Cancel selection").performClick()
        assertEquals(listOf("delete", "close"), taps.done)
    }

    @Test
    fun oneEntryIsOneEntry() {
        show(count = 1)
        compose.onNodeWithText("1 selected").assertExists()
        compose.onNodeWithContentDescription("Delete 1\u00a0entry").assertIsEnabled()
    }

    @Test
    fun withNothingSelectedItAsksForEntriesAndOnlyTheCrossWorks() {
        val taps = show(count = 0)
        compose.onNodeWithText("Select entries").assertExists()
        compose.onNodeWithContentDescription("Delete").assertIsNotEnabled().performClick()
        compose.onNodeWithContentDescription("More actions for the selection").assertIsNotEnabled().performClick()
        compose.onNodeWithText("Copy to…").assertDoesNotExist()
        assertEquals(emptyList<String>(), taps.done)
        compose.onNodeWithContentDescription("Cancel selection").performClick()
        assertEquals(listOf("close"), taps.done)
    }

    @Test
    fun theOtherActionsAreInTheMenuByTheirNames() {
        val taps = show(count = 2)
        listOf("Copy to…" to "copy", "Move to…" to "move", "Save as meal" to "meal", "Save as template" to "template").forEach { (label, _) ->
            compose.onNodeWithContentDescription("More actions for the selection").performClick()
            compose.onNodeWithText(label).performClick()
            // The menu closes with the choice.
            compose.onNodeWithText(label).assertDoesNotExist()
        }
        assertEquals(listOf("copy", "move", "meal", "template"), taps.done)
        // Only a coach with students sends a selection to them.
        compose.onNodeWithContentDescription("More actions for the selection").performClick()
        compose.onNodeWithText("Copy to students").assertDoesNotExist()
    }

    @Test
    fun aCoachSendsTheSelectionToStudentsFromTheSameMenu() {
        val taps = show(count = 2, coach = true)
        compose.onNodeWithContentDescription("More actions for the selection").performClick()
        compose.onNodeWithText("Copy to students").performClick()
        assertEquals(listOf("students"), taps.done)
    }

    @Test
    @Config(qualifiers = "+ru")
    fun inRussianAtDoubleFontSizeTheCountIsWholeAndTheButtonsKeep48Dp() {
        show(count = 12, coach = true, fontScale = 2f)
        val title = layoutOf("Выбрано: 12")
        assertEquals(1, title.lineCount, "the count is on one line")
        // Smaller letters where it has to be, never "…".
        assertFalse(title.hasVisualOverflow, "and not cut")
        assertFalse(title.isLineEllipsized(0), "and whole")
        val width = with(compose.density) { 411.dp.toPx() }
        listOf("Отменить выбор", "Удалить 12\u00a0записей", "Другие действия с выбранным").forEach { label ->
            val button = compose.onNodeWithContentDescription(label).assertTouchWidthIsEqualTo(48.dp).assertTouchHeightIsEqualTo(48.dp)
            val bounds = button.fetchSemanticsNode().touchBoundsInRoot
            assertTrue(bounds.left >= 0f && bounds.right <= width, "\"$label\" is on the screen: $bounds of $width")
        }
        compose.onNodeWithContentDescription("Другие действия с выбранным").performClick()
        listOf("Скопировать в…", "Перенести в…", "Сохранить приём пищи", "Сохранить как шаблон", "Скопировать ученикам").forEach {
            compose.onNodeWithText(it).assertExists()
        }
    }

    @Test
    @Config(qualifiers = "+ru")
    fun russianCountsItsEntries() {
        show(count = 2)
        compose.onNodeWithText("Выбрано: 2").assertExists()
        compose.onNodeWithContentDescription("Удалить 2\u00a0записи").assertExists()
    }
}
