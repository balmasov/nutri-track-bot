package com.nutritrack.app.accessibility

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckResult.AccessibilityCheckResultType
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityViewCheckResult
import com.google.android.apps.common.testing.accessibility.framework.checks.DuplicateSpeakableTextCheck
import com.google.android.apps.common.testing.accessibility.framework.checks.TextContrastCheck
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
    private val found = sortedSetOf<String>()
    private var screen = ""

    init {
        val validator = AccessibilityValidator().setRunChecksFromRootView(true).setCaptureScreenshots(true)
            .setThrowExceptionFor(null)
            .addCheckListener { _, results ->
                results.filter { it.type == AccessibilityCheckResultType.ERROR || (it.type == AccessibilityCheckResultType.WARNING && !harmless(it)) }
                    .forEach { result ->
                        val element: ViewHierarchyElement? = result.element
                        val what = element?.contentDescription ?: element?.text ?: element?.className ?: "?"
                        found += "${result.type} $screen: ${result.sourceCheckClass.simpleName}: ${result.getMessage(Locale.ENGLISH)} [$what]"
                    }
            }
        compose.enableAccessibilityChecks(validator)
    }

    fun check(name: String) {
        screen = name
        compose.waitForIdle()
        val roots = compose.onAllNodes(isRoot())
        roots.fetchSemanticsNodes().indices.forEach { roots[it].tryPerformAccessibilityChecks() }
    }

    fun assertNone() = assertTrue("${found.size} findings:\n" + found.joinToString("\n"), found.isEmpty())

    /**
     * Warnings that are not about the app: a switched-off button may be pale (WCAG 1.4.3); of a text field the
     * framework measures the border, not the text (the border needs only 3:1); and some previews show several states
     * of one thing below each other, so its button is there twice.
     */
    private fun harmless(result: AccessibilityViewCheckResult): Boolean {
        val element: ViewHierarchyElement = result.element ?: return false
        return when (result.sourceCheckClass) {
            TextContrastCheck::class.java ->
                generateSequence(element) { it.parentView }.any { it.isEditable == true || !it.isEnabled }
            DuplicateSpeakableTextCheck::class.java -> SEVERAL_STATES.any { screen.startsWith(it) }
            else -> false
        }
    }

    private companion object {
        val SEVERAL_STATES = setOf("DateNavigationPreview", "ScannerCardsPreview", "TopBarAndFabPreview", "UnfinishedCardPreview")
    }
}
