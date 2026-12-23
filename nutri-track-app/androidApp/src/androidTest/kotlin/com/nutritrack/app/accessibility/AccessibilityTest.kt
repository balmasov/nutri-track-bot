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
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.nutritrack.app.core.DeviceSync
import com.nutritrack.app.core.LinkCodeUi
import com.nutritrack.app.ui.coach.AcceptInviteScreen
import com.nutritrack.app.ui.coach.AcceptUi
import com.nutritrack.app.ui.coach.CoachNameScreen
import com.nutritrack.app.ui.coach.CoachSettingsScreen
import com.nutritrack.app.ui.coach.CoachSettingsState
import com.nutritrack.app.ui.coach.TurnOnCoachScreen
import com.nutritrack.app.ui.devices.DeviceRow
import com.nutritrack.app.ui.devices.DevicesScreen
import com.nutritrack.app.ui.devices.DevicesState
import com.nutritrack.app.ui.devices.LinkCodeScreen
import com.nutritrack.app.ui.devices.LinkPhoneScreen
import com.nutritrack.app.ui.devices.LinkPhoneUi
import com.nutritrack.app.ui.scanner.CameraAccess
import com.nutritrack.app.ui.scanner.CameraPermission
import com.nutritrack.app.ui.students.InviteRow
import com.nutritrack.app.ui.students.StudentRow
import com.nutritrack.app.ui.students.StudentStatus
import com.nutritrack.app.ui.students.StudentsHomeScreen
import com.nutritrack.app.ui.students.StudentsHomeState
import com.nutritrack.app.ui.theme.NutriTheme
import com.nutritrack.shared.p2.P2Devices
import com.nutritrack.shared.p2.RelayProblem
import com.nutritrack.shared.p2.envelope.AccessLevel
import dalvik.system.DexFile
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Android's accessibility test framework on every screen that has a preview (each screen and state in `composeApp` has
 * one, with sample data), on the coach screens and on linking phones: labels a screen reader can say, touch targets of 48 dp, contrast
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

    @Test
    fun everyPreviewPasses() {
        val previews = previews()
        assertTrue("only ${previews.size} previews found", previews.size >= 40)
        check(previews)
    }

    @Test
    fun theCoachScreensPass() = check(coachScreens())

    @Test
    fun theDeviceScreensPass() = check(deviceScreens())

    private fun check(screens: List<Screen>) {
        val findings = AccessibilityFindings(compose)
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
            findings.check(screen.name)
        }
        findings.assertNone()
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

    /** Every state of linking phones that has no preview of its own (P2-DESIGN.md §7). */
    private fun deviceScreens(): List<Screen> {
        val link = listOf(
            LinkPhoneUi.Locked(isSet = true), LinkPhoneUi.Scan(P2Devices.Scanned.AlreadyLinked), LinkPhoneUi.Names("Phone", ""),
            LinkPhoneUi.Linking, LinkPhoneUi.Waiting("Tablet"), LinkPhoneUi.Done("Tablet"), LinkPhoneUi.Gone,
            LinkPhoneUi.Failed(RelayProblem.OFFLINE_ONLY), LinkPhoneUi.Failed(RelayProblem.UPDATE_REQUIRED),
            LinkPhoneUi.Failed(RelayProblem.UNREACHABLE),
        ).map { state -> Screen("LinkPhone $state") { LinkPhone(state, CameraAccess.GRANTED) } }
        val camera = listOf(CameraAccess.UNAVAILABLE, CameraAccess.DENIED)
            .map { access -> Screen("LinkPhone camera $access") { LinkPhone(LinkPhoneUi.Scan(), access) } }
        val code = listOf(LinkCodeUi.Making, LinkCodeUi.Failed(RelayProblem.UNREACHABLE), LinkCodeUi.Failed(RelayProblem.OFFLINE_ONLY))
            .map { state -> Screen("LinkCode $state") { NutriTheme { LinkCodeScreen(state, {}, {}, {}, {}) } } }
        val list = listOf(
            "paused" to DevicesState(problem = DeviceSync.Problem.MOVED, linkLost = true),
            "offline" to DevicesState(offlineOnly = true),
            "full" to DevicesState(
                listOf(DeviceRow("1", "Tablet", "5 Dec", "22 Dec, 14:05"), DeviceRow("2", "Second phone", "1 Dec", null, reachable = false)),
                ownName = "Phone", canAdd = false,
            ),
        ).map { (name, state) ->
            Screen("Devices $name") { NutriTheme { DevicesScreen(state, {}, {}, {}, { _, _ -> }, {}, {}, {}, {}, {}, {}) } }
        }
        return link + camera + code + list
    }

    @Composable
    private fun LinkPhone(state: LinkPhoneUi, access: CameraAccess) = NutriTheme {
        val permission = object : CameraPermission {
            override val access = access
            override fun request() = Unit
            override fun openSettings() = Unit
        }
        LinkPhoneScreen(state, {}, {}, {}, {}, {}, {}, {}, permission, camera = {})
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
}
