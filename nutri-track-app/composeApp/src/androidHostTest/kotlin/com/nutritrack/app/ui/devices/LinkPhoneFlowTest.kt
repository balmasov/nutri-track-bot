package com.nutritrack.app.ui.devices

import android.Manifest
import android.app.Activity
import android.app.KeyguardManager
import android.content.pm.PackageManager
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nutritrack.app.ui.theme.NutriTheme
import com.nutritrack.shared.p2.LinkCode
import com.nutritrack.shared.p2.P2Devices
import com.nutritrack.shared.p2.RelayProblem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Before
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Linking from the phone that has the diary (P2-DESIGN.md §7.2), with Android's own lock screen as Robolectric plays it:
 * the scanner is never there without the lock, and every answer has its own words.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LinkPhoneFlowTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val code = assertNotNull(LinkCode.read(LinkCode.PREFIX + "A".repeat(128)))
    private var found: P2Devices.Scanned = P2Devices.Scanned.Ok(code)
    private var linked: P2Devices.Linked = P2Devices.Linked.Done
    private var answers = true
    private var gate: CompletableDeferred<Unit>? = null
    private var linking: CompletableDeferred<Unit>? = null
    private var asked: NewPhone? = null
    private var scans = 0
    private var backs = 0
    private var frame: ((String?) -> Unit)? = null

    private val linker = object : PhoneLinker {
        override val scope = CoroutineScope(Dispatchers.Main)
        override suspend fun scanned(text: String) = found.also { scans++ }
        override suspend fun link(code: LinkCode, phone: NewPhone): P2Devices.Linked {
            asked = phone
            linking?.await()
            return linked
        }
        override suspend fun answered(code: LinkCode): Boolean {
            gate?.await()
            return answers
        }
        override fun left() = Unit
    }

    /** The screen's own lifecycle, so that leaving the app can be played. */
    private val owner = object : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this)
    }

    private val keyguard get() = shadowOf(compose.activity.getSystemService(KeyguardManager::class.java))

    @Before
    fun aPhoneWithALockAndACamera() {
        compose.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        keyguard.setIsDeviceSecure(true)
        shadowOf(compose.activity.packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA_ANY, true)
        shadowOf(compose.activity.application).grantPermissions(Manifest.permission.CAMERA)
    }

    private fun show(ownName: String? = null, fontScale: Float = 1f): StateRestorationTester {
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            CompositionLocalProvider(
                LocalLifecycleOwner provides owner,
                LocalDensity provides Density(LocalDensity.current.density, fontScale),
            ) {
                NutriTheme {
                    LinkPhoneFlow(linker, ownName, "Pixel", onBack = { backs++ }, onFoodDatabases = {}, camera = { onText, modifier ->
                        frame = onText
                        Text("CAMERA", modifier)
                    })
                }
            }
        }
        compose.waitForIdle()
        return restoration
    }

    /** Answers the system's lock screen that is open now. */
    private fun lockScreen(unlocked: Boolean) {
        val started = assertNotNull(shadowOf(compose.activity).nextStartedActivityForResult, "the lock was asked")
        assertEquals("android.app.action.CONFIRM_DEVICE_CREDENTIAL", started.intent.action)
        compose.runOnUiThread {
            shadowOf(compose.activity).receiveResult(started.intent, if (unlocked) Activity.RESULT_OK else Activity.RESULT_CANCELED, null)
        }
        compose.waitForIdle()
    }

    private fun noLockScreen() = assertNull(shadowOf(compose.activity).nextStartedActivityForResult)

    private fun scan(text: String = "code") {
        compose.runOnUiThread { frame!!(text) }
        compose.waitForIdle()
    }

    private fun camera(there: Boolean) = compose.onNodeWithText("CAMERA").run { if (there) assertExists() else assertDoesNotExist() }

    private fun text(part: String) = compose.onNodeWithText(part, substring = true).assertExists()

    private fun click(text: String) = compose.onNodeWithText(text).performScrollTo().performClick().also { compose.waitForIdle() }

    @Test
    fun theScannerIsOnlyThereAfterTheLock() {
        show()
        camera(false)
        text("First confirm with your screen lock that it’s you")
        lockScreen(unlocked = true)
        camera(true)
        text("Only scan a code shown on your own device.")
    }

    @Test
    fun cancellingTheLockGoesBack() {
        show()
        lockScreen(unlocked = false)
        camera(false)
        assertEquals(1, backs)
    }

    @Test
    fun aPhoneWithoutALockIsToldToSetOne() {
        keyguard.setIsDeviceSecure(false)
        show()
        noLockScreen()
        camera(false)
        text("This phone has no screen lock")
        click("Open security settings")
        assertEquals(Settings.ACTION_SECURITY_SETTINGS, shadowOf(compose.activity).nextStartedActivity.action)

        // Back with a lock: it is asked at once.
        compose.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.STARTED }
        keyguard.setIsDeviceSecure(true)
        compose.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        compose.waitForIdle()
        camera(false)
        lockScreen(unlocked = true)
        camera(true)
    }

    /** The same as a rotation and as a start after the process was ended: only the saved state comes back. */
    @Test
    fun aRebuiltScreenIsLockedAgain() {
        val restoration = show()
        lockScreen(unlocked = true)
        camera(true)
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        camera(false)
        click("Confirm with the screen lock")
        lockScreen(unlocked = true)
        camera(true)
    }

    /** The system's lock screen may be in front while this screen is rebuilt; it must not come a second time. */
    @Test
    fun theLockIsNotAskedTwiceAtOnce() {
        val restoration = show()
        assertNotNull(shadowOf(compose.activity).nextStartedActivityForResult)
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        noLockScreen()
    }

    @Test
    fun leavingTheAppLocksTheScannerAndTheNames() {
        show()
        lockScreen(unlocked = true)
        leaveTheApp()
        camera(false)
        click("Confirm with the screen lock")
        lockScreen(unlocked = true)
        scan()
        compose.onNodeWithText("New phone").assertExists()
        leaveTheApp()
        compose.onNodeWithText("New phone").assertDoesNotExist()
        camera(false)
        // The same code is read again after the lock.
        click("Confirm with the screen lock")
        lockScreen(unlocked = true)
        scan()
        compose.onNodeWithText("New phone").assertExists()
    }

    /** The link fails while nobody looks: "Scan again" is no way past the lock. */
    @Test
    fun afterAFailureInTheBackgroundScanningAgainAsksForTheLock() {
        linked = P2Devices.Linked.Gone
        linking = CompletableDeferred()
        show()
        lockScreen(unlocked = true)
        scan()
        compose.onNodeWithText("New phone").performTextInput("Tablet")
        click("Link")
        text("Linking…")
        leaveTheApp()
        linking!!.complete(Unit)
        compose.waitForIdle()
        text("The other phone has closed its code")
        click("Scan again")
        camera(false)
        click("Confirm with the screen lock")
        lockScreen(unlocked = true)
        camera(true)
    }

    private fun leaveTheApp() {
        compose.runOnUiThread {
            owner.lifecycle.currentState = Lifecycle.State.CREATED
            owner.lifecycle.currentState = Lifecycle.State.RESUMED
        }
        compose.waitForIdle()
    }

    @Test
    fun everyCodeThatCannotBeUsedSaysWhy() {
        show()
        lockScreen(unlocked = true)
        val texts = listOf(
            P2Devices.Scanned.NotACode to "This QR code is not a NutriTrack code for linking phones.",
            P2Devices.Scanned.Own to "This is this phone’s own code",
            P2Devices.Scanned.Contact("Maria") to "This is the phone of Maria, your coach or student",
            P2Devices.Scanned.AlreadyLinked to "This phone is already linked",
            P2Devices.Scanned.TooMany to "You can have up to 5 phones together. Remove one",
        )
        texts.forEachIndexed { i, (answer, text) ->
            found = answer
            scan("code $i")
            text(text)
            camera(true)
        }
        // The camera sends the same code with every frame.
        scan("code 4")
        assertEquals(texts.size, scans)
        found = P2Devices.Scanned.Ok(code)
        scan("good")
        compose.onNodeWithText("New phone").assertExists()
    }

    @Test
    fun theNewPhoneGetsItsNameAndTheChosenHistory() {
        show()
        lockScreen(unlocked = true)
        scan()
        compose.onNodeWithText("Link").assertIsNotEnabled()
        compose.onNodeWithText("New phone").performTextInput(" Tablet ")
        compose.onNodeWithText("This phone").performTextReplacement("My phone")
        compose.onNodeWithText("Everything").assertIsSelected()
        click("Only from today")
        click("Link")
        assertEquals(NewPhone("Tablet", "My phone", everything = false), asked)
        text("“Tablet” is linked")
        click("Done")
        assertEquals(1, backs)
    }

    @Test
    fun aPhoneThatHasANameIsNotAskedAgain() {
        show(ownName = "Phone")
        lockScreen(unlocked = true)
        scan()
        compose.onNodeWithText("This phone").assertDoesNotExist()
        compose.onNodeWithText("New phone").performTextInput("Tablet")
        click("Link")
        assertEquals(NewPhone("Tablet", "Phone", everything = true), asked)
    }

    @Test
    fun aPhoneThatDoesNotAnswerIsNotCalledLinked() {
        answers = false
        show()
        lockScreen(unlocked = true)
        scan()
        compose.onNodeWithText("New phone").performTextInput("Tablet")
        gate = CompletableDeferred()
        click("Link")
        text("Waiting for an answer from “Tablet”…")
        gate!!.complete(Unit)
        compose.waitUntil(timeoutMillis = 60_000) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            compose.onAllNodes(hasText("No answer from “Tablet” yet")).fetchSemanticsNodes().isNotEmpty()
        }
        text("If its code has expired")
    }

    @Test
    fun everyLinkThatFailedSaysWhyAndCanBeTriedAgain() {
        show()
        lockScreen(unlocked = true)
        for ((answer, text) in listOf(
            P2Devices.Linked.Gone to "The other phone has closed its code",
            P2Devices.Linked.Failed(RelayProblem.UNREACHABLE) to "Couldn’t reach our server, so nothing was linked",
            P2Devices.Linked.Failed(RelayProblem.REFUSED) to "Couldn’t link the phones, nothing was changed",
        )) {
            linked = answer
            scan()
            compose.onNodeWithText("New phone").performTextInput("Tablet")
            click("Link")
            text(text)
            click("Scan again")
            camera(true)
        }
        for ((answer, text) in listOf(
            RelayProblem.OFFLINE_ONLY to "Offline-only mode is on: nothing is synced",
            RelayProblem.UPDATE_REQUIRED to "Please update the app",
        )) {
            linked = P2Devices.Linked.Failed(answer)
            leaveTheApp()
            click("Confirm with the screen lock")
            lockScreen(unlocked = true)
            scan()
            compose.onNodeWithText("New phone").performTextInput("Tablet")
            click("Link")
            text(text)
        }
    }

    @Test
    fun aPhoneWithoutACameraIsToldTheOtherWayRound() {
        shadowOf(compose.activity.packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA_ANY, false)
        show()
        lockScreen(unlocked = true)
        camera(false)
        text("Link the phones the other way round")
    }

    @Test
    @Config(qualifiers = "ru")
    fun inRussian() {
        show()
        text("Сначала подтвердите блокировкой экрана, что это вы")
        lockScreen(unlocked = true)
        text("Сканируйте только код на экране вашего собственного устройства.")
        found = P2Devices.Scanned.Contact("Мария")
        scan()
        text("Это телефон вашего тренера или ученика (Мария)")
        found = P2Devices.Scanned.Ok(code)
        scan("2")
        text("Только с сегодняшнего дня")
        compose.onNodeWithText("Новый телефон").performTextInput("Планшет")
        click("Связать")
        text("Телефон «Планшет» связан")
    }

    /** At 200 % every step scrolls down to its last button. */
    @Test
    fun atDoubleFontSizeEveryButtonCanBeReached() {
        show(fontScale = 2f)
        compose.onNodeWithText("Confirm with the screen lock").performScrollTo()
        lockScreen(unlocked = true)
        scan()
        compose.onNodeWithText("New phone").performScrollTo().performTextInput("Tablet")
        click("Only from today")
        click("Link")
        click("Done")
        assertEquals(1, backs)
    }
}
