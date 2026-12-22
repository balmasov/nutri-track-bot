package com.nutritrack.app.accessibility

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.currentComposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.reflect.ComposableMethod
import androidx.compose.runtime.reflect.asComposableMethod
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.DarkMode
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckResult.AccessibilityCheckResultType
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityViewCheckResult
import com.google.android.apps.common.testing.accessibility.framework.checks.DuplicateSpeakableTextCheck
import com.google.android.apps.common.testing.accessibility.framework.checks.TextContrastCheck
import com.google.android.apps.common.testing.accessibility.framework.uielement.ViewHierarchyElement
import com.google.android.apps.common.testing.accessibility.framework.integrations.espresso.AccessibilityValidator
import com.nutritrack.app.ui.coach.AcceptInviteScreen
import com.nutritrack.app.ui.coach.AcceptUi
import com.nutritrack.app.ui.coach.CoachNameScreen
import com.nutritrack.app.ui.coach.CoachSettingsScreen
import com.nutritrack.app.ui.coach.CoachSettingsState
import com.nutritrack.app.ui.coach.TurnOnCoachScreen
import com.nutritrack.app.ui.students.InviteRow
import com.nutritrack.app.ui.students.StudentRow
import com.nutritrack.app.ui.students.StudentStatus
import com.nutritrack.app.ui.students.StudentsHomeScreen
import com.nutritrack.app.ui.students.StudentsHomeState
import com.nutritrack.app.ui.theme.NutriTheme
import com.nutritrack.shared.p2.envelope.AccessLevel
import dalvik.system.DexFile
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.Locale

/**
 * Android's accessibility test framework on every screen that has a preview (each screen and state in `composeApp` has
 * one, with sample data) and on the coach screens: labels a screen reader can say, touch targets of 48 dp, contrast
 * of text and icons, no two things with the same label in one place. Light, dark, and 200 % font.
 *
 * A new screen is checked as soon as it has a function that ends in `Preview`.
 */
class AccessibilityTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private class Screen(val name: String, val content: @Composable () -> Unit)

    private var screen by mutableStateOf(Screen("start") {})
    private var look by mutableStateOf(Look.LIGHT)
    private val found = sortedSetOf<String>()

    private enum class Look(val dark: Boolean, val font: Float) { LIGHT(false, 1f), DARK(true, 1f), LARGE(false, 2f) }

    @Test
    fun everyPreviewPasses() {
        val previews = previews()
        assertTrue("only ${previews.size} previews found", previews.size >= 40)
        check(previews)
    }

    @Test
    fun theCoachScreensPass() = check(coachScreens())

    private fun check(screens: List<Screen>) {
        val validator = AccessibilityValidator().setRunChecksFromRootView(true).setCaptureScreenshots(true)
            // Collected here for all screens instead of stopping at the first one.
            .setThrowExceptionFor(null)
            .addCheckListener { _, results ->
                results.filter { it.type == AccessibilityCheckResultType.ERROR || (it.type == AccessibilityCheckResultType.WARNING && !harmless(it)) }
                    .forEach { result ->
                        val element: ViewHierarchyElement? = result.element
                        val what = element?.contentDescription ?: element?.text ?: element?.className ?: "?"
                        found += "${result.type} ${screen.name}: ${result.sourceCheckClass.simpleName}: ${result.getMessage(Locale.ENGLISH)} [$what]"
                    }
            }
        compose.enableAccessibilityChecks(validator)
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.DarkMode(look.dark)) {
                DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(look.font)) {
                    key(screen, look) { screen.content() }
                }
            }
        }
        for (each in Look.entries) for (s in screens) {
            look = each
            screen = Screen("${s.name} ($each)", s.content)
            compose.waitForIdle()
            compose.onAllNodes(isRoot()).fetchSemanticsNodes().indices.forEach { compose.onAllNodes(isRoot())[it].tryPerformAccessibilityChecks() }
        }
        assertTrue("${found.size} findings:\n" + found.joinToString("\n"), found.isEmpty())
    }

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
            DuplicateSpeakableTextCheck::class.java -> SEVERAL_STATES.any { screen.name.startsWith(it) }
            else -> false
        }
    }

    /** Every function named `…Preview` in the app's UI, called the way Android Studio calls it. */
    @Suppress("DEPRECATION")
    private fun previews(): List<Screen> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val classes = DexFile(context.packageCodePath).entries().asSequence()
            .filter { it.startsWith("com.nutritrack.app.ui.") && it.endsWith("Kt") }.toList()
        return classes.flatMap { name ->
            Class.forName(name, false, context.classLoader).declaredMethods
                .filter { it.name.endsWith("Preview") }
                .mapNotNull { method -> method.also { it.isAccessible = true }.asComposableMethod()?.let { method.name to it } }
        }.distinctBy { it.first }.sortedBy { it.first }.map { (name, method) -> Screen(name) { Call(method) } }
    }

    @Composable
    private fun Call(method: ComposableMethod) {
        method.invoke(currentComposer, null)
    }

    private fun coachScreens(): List<Screen> = listOf(
        Screen("TurnOnCoach") { NutriTheme { TurnOnCoachScreen({}, {}) } },
        Screen("CoachName") { NutriTheme { CoachNameScreen("Anna", {}, {}) } },
        Screen("AcceptInvite") {
            NutriTheme {
                AcceptInviteScreen(
                    AcceptUi.Consent("Anna", "Test student", AccessLevel.TOTALS, recipes = false),
                    {}, {}, {}, {}, {}, {}, {}, {}, {},
                )
            }
        },
        Screen("InviteGone") {
            NutriTheme { AcceptInviteScreen(AcceptUi.Problem(AcceptUi.Problem.Kind.GONE), {}, {}, {}, {}, {}, {}, {}, {}, {}) }
        },
        Screen("CoachSettings") {
            NutriTheme {
                CoachSettingsScreen(
                    CoachSettingsState(true, false, "Anna", "1 Dec 2026", "1 Dec 2026", recheckOn = true, offlineOnly = false),
                    {}, {}, {}, {}, {}, {}, {}, {},
                )
            }
        },
        Screen("StudentsHome") {
            NutriTheme {
                StudentsHomeScreen(
                    StudentsHomeState(
                        listOf(
                            StudentRow("1", "Test student", StudentStatus.Active(AccessLevel.TOTALS, 1640.0)),
                            StudentRow("2", "Second student", StudentStatus.Active(AccessLevel.TOTALS), flagDays = 3),
                            StudentRow("3", "Third student", StudentStatus.Stopped("20 Dec")),
                        ),
                        listOf(InviteRow("i", "21 Dec")), recheckDue = true, offlineOnly = false,
                    ),
                    {}, {}, {}, {}, {}, {},
                )
            }
        },
    )

    private companion object {
        val SEVERAL_STATES = setOf("DateNavigationPreview", "ScannerCardsPreview", "TopBarAndFabPreview", "UnfinishedCardPreview")
    }
}
