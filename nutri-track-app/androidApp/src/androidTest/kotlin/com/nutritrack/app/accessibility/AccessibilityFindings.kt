package com.nutritrack.app.accessibility

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.compose.ui.unit.toSize
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckResult.AccessibilityCheckResultType
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityViewCheckResult
import com.google.android.apps.common.testing.accessibility.framework.checks.DuplicateSpeakableTextCheck
import com.google.android.apps.common.testing.accessibility.framework.checks.TextContrastCheck
import com.google.android.apps.common.testing.accessibility.framework.checks.TouchTargetSizeCheck
import com.google.android.apps.common.testing.accessibility.framework.integrations.espresso.AccessibilityValidator
import com.google.android.apps.common.testing.accessibility.framework.uielement.ViewHierarchyElement
import org.junit.Assert.assertTrue
import java.util.Locale

/** How each screen is looked at. */
internal enum class Look(val dark: Boolean, val font: Float) { LIGHT(false, 1f), DARK(true, 1f), LARGE(false, 2f) }

/**
 * Runs Android's accessibility test framework on what is on the screen and collects what it finds, errors and
 * warnings, so that one run names every problem and not only the first.
 */
internal class AccessibilityFindings(private val compose: AndroidComposeTestRule<*, out ComponentActivity>) {
    private class Finding(val text: String, val bounds: Rect?, val size: Boolean)

    private val found = sortedSetOf<String>()
    private val onThisScreen = mutableListOf<Finding>()
    private var screen: String? = null

    init {
        val validator = AccessibilityValidator().setRunChecksFromRootView(true).setCaptureScreenshots(true)
            .setThrowExceptionFor(null)
            .addCheckListener { _, results ->
                // The framework also looks at every tap, in the middle of scrolling: only [check] counts.
                val name = screen ?: return@addCheckListener
                results.filter { it.type == AccessibilityCheckResultType.ERROR || (it.type == AccessibilityCheckResultType.WARNING && !harmless(name, it)) }
                    .forEach { result ->
                        val element: ViewHierarchyElement? = result.element
                        val what = element?.contentDescription ?: element?.text ?: element?.className ?: "?"
                        val bounds = element?.boundsInScreen?.let { Rect(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat()) }
                        onThisScreen += Finding(
                            "${result.type} $name: ${result.sourceCheckClass.simpleName}: ${result.getMessage(Locale.ENGLISH)} [$what]",
                            bounds,
                            size = result.sourceCheckClass == TouchTargetSizeCheck::class.java,
                        )
                    }
            }
        compose.enableAccessibilityChecks(validator)
    }

    fun check(name: String) {
        compose.waitForIdle()
        val roots = compose.onAllNodes(isRoot())
        screen = name
        roots.fetchSemanticsNodes().indices.forEach { roots[it].tryPerformAccessibilityChecks() }
        screen = null
        onThisScreen.filterNot { it.size && it.bounds != null && isLargeEnough(it.bounds) }.mapTo(found) { it.text }
        onThisScreen.clear()
    }

    /**
     * The framework measures what can be seen of a button. One that a list has half scrolled away, or that lies partly
     * under the floating button or the title bar, is not small: its whole size counts.
     */
    private fun isLargeEnough(visible: Rect): Boolean {
        val least = 48 * compose.density.density - 1
        return compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().any { node ->
            // With the space a small button keeps around itself (minimumInteractiveComponentSize).
            val size = Size(node.layoutInfo.width.toFloat(), node.layoutInfo.height.toFloat())
            val middle = Rect(node.positionOnScreen, node.size.toSize()).center
            val whole = Rect(middle - Offset(size.width / 2, size.height / 2), size).inflate(1f)
            whole.contains(visible.topLeft) && whole.contains(visible.bottomRight) && whole.width - visible.width < 4 &&
                size.width >= least && size.height >= least
        }
    }

    fun assertNone() = assertTrue("${found.size} findings:\n" + found.joinToString("\n"), found.isEmpty())

    /**
     * Warnings that are not about the app: a switched-off button may be pale (WCAG 1.4.3); of a text field the
     * framework measures the border, not the text (the border needs only 3:1); and some previews show several states
     * of one thing below each other, so its button is there twice. The tabs of "Add food" and of the app both have a
     * "Recipes"; TalkBack adds which of how many tabs it is.
     */
    private fun harmless(screen: String, result: AccessibilityViewCheckResult): Boolean {
        val element: ViewHierarchyElement = result.element ?: return false
        return when (result.sourceCheckClass) {
            TextContrastCheck::class.java ->
                generateSequence(element) { it.parentView }.any { it.isEditable == true || !it.isEnabled }
            DuplicateSpeakableTextCheck::class.java -> SEVERAL_STATES.any { screen.startsWith(it) } ||
                (screen.startsWith("Add food") || screen.startsWith("Amount sheet")) && result.getMessage(Locale.ENGLISH).contains("\"Recipes\"")
            else -> false
        }
    }

    private companion object {
        val SEVERAL_STATES = setOf("DateNavigationPreview", "ScannerCardsPreview", "TopBarAndFabPreview", "UnfinishedCardPreview")
    }
}
