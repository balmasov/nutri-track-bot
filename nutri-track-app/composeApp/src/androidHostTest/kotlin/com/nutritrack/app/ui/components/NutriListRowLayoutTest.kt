package com.nutritrack.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertTouchWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A row's name stays readable at 200 % font size: it wraps between words, never inside one. Found on a Pixel 10
 * (S3-02): "ADIRONDACK PURE MAPLE SYRUP" with "2 servings (120 ml)" broke into "ADIRONDA / CK", because the amount
 * column left the name about 170 dp.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
// Real text measuring (the default legacy mode measures every text as empty).
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NutriListRowLayoutTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun aLongWordInTheNameIsNotBrokenAt200Percent() {
        show(fontScale = 2f) {
            NutriListRow(
                headline = NAME,
                value = "2 servings (120 ml)",
                trailingAction = { Box(Modifier.size(48.dp)) },
                onClick = {},
            )
        }
        assertWrapsBetweenWords(NAME)
    }

    @Test
    fun aNameWithCaloriesAndAmountIsNotBrokenAt200Percent() {
        show(fontScale = 2f) {
            NutriListRow(
                headline = NAME,
                value = "400 kcal",
                valueSupporting = "2 servings (120 ml)",
                trailingAction = { Box(Modifier.size(48.dp)) },
                onClick = {},
            )
        }
        assertWrapsBetweenWords(NAME)
        compose.onNodeWithText("400 kcal", substring = true, useUnmergedTree = true).assertExists()
        compose.onNodeWithText("2 servings (120 ml)", substring = true, useUnmergedTree = true).assertExists()
    }

    @Test
    fun theBinButtonKeeps48DpAndStaysOnTheScreenAt200PercentInRussian() {
        show(fontScale = 2f) {
            NutriListRow(
                headline = RU_NAME,
                supporting = "изменено",
                value = "1 250 ккал",
                valueSupporting = "2 порции (300 г)",
                trailingAction = { RowActionButton(ColorPainter(Color.Black), "Удалить: $RU_NAME", onClick = {}) },
                onClick = {},
            )
        }
        assertWrapsBetweenWords(RU_NAME)
        val bin = compose.onNodeWithContentDescription("Удалить: $RU_NAME").assertHasClickAction()
            .assertTouchWidthIsEqualTo(48.dp).assertTouchHeightIsEqualTo(48.dp)
        val bounds = bin.fetchSemanticsNode().touchBoundsInRoot
        val width = with(compose.density) { 411.dp.toPx() }
        assertTrue(bounds.left >= 0f && bounds.right <= width, "the bin button is inside the row: $bounds of $width")
        // The name and the values are all there, beside or under each other, and none under the button.
        listOf(RU_NAME, "1 250 ккал", "2 порции (300 г)").forEach { text ->
            val textBounds = compose.onNodeWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertTrue(textBounds.right <= bounds.left, "\"$text\" ends before the bin button: $textBounds, $bounds")
        }
    }

    @Test
    fun aRowBeingSelectedKeepsItsNameWholeAt200Percent() {
        show(fontScale = 2f) {
            NutriListRow(
                headline = RU_NAME,
                value = "1 250 ккал",
                valueSupporting = "2 порции (300 г)",
                leading = { Checkbox(checked = true, onCheckedChange = null) },
                onClick = {},
            )
        }
        assertWrapsBetweenWords(RU_NAME)
        compose.onNodeWithText("1 250 ккал", substring = true, useUnmergedTree = true).assertExists()
    }

    @Test
    fun atNormalSizeTheNameTakesOneLineBesideTheAmount() {
        show(fontScale = 1f) {
            NutriListRow(headline = "Oatmeal, dry", value = "228 kcal", valueSupporting = "60 g", onClick = {})
        }
        assertEquals(1, layoutOf("Oatmeal, dry").lineCount)
    }

    private fun show(fontScale: Float, row: @Composable () -> Unit) = compose.setContent {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
            MaterialTheme {
                // A Pixel 10 in portrait: 1080 px at 420 dpi.
                Column(Modifier.width(411.dp)) { row() }
            }
        }
    }

    private fun layoutOf(text: String): TextLayoutResult {
        val node = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        return results.single()
    }

    private fun assertWrapsBetweenWords(text: String) {
        val layout = layoutOf(text)
        for (line in 0 until layout.lineCount - 1) {
            val end = layout.getLineEnd(line)
            val broken = text[end - 1].isLetterOrDigit() && text[end].isLetterOrDigit()
            assertTrue(!broken, "\"$text\" breaks inside a word: \"${text.substring(layout.getLineStart(line), end)}\" / …")
        }
    }

    private companion object {
        const val NAME = "ADIRONDACK PURE MAPLE SYRUP"
        const val RU_NAME = "Макаронные изделия отварные с сыром"
    }
}
