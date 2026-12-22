package com.nutritrack.app.accessibility

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.DarkMode
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.platform.app.InstrumentationRegistry
import com.nutritrack.app.NutriApp
import com.nutritrack.app.core.AppCore
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.backup.AutomaticBackup
import com.nutritrack.shared.backup.BackupStorage
import com.nutritrack.shared.data.DriverFactory
import com.nutritrack.shared.data.createDatabase
import org.junit.After
import org.junit.Rule
import org.junit.Test
import kotlin.time.Clock

/**
 * The same checks as [AccessibilityTest] on the running app with two weeks of made-up data (`assets/demo-en.json`, written
 * by `:shared:demoBackup`): the diary, search, sheets, recipes, report and every screen under More, reached by tapping
 * what a user taps. It works in a database of its own, not in the installed app's.
 */
@OptIn(ExperimentalTestApi::class)
class AccessibilityWalkTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private var look by mutableStateOf(Look.LIGHT)
    private lateinit var app: AppCore

    @After
    fun deleteTheDatabase() {
        instrumentation.targetContext.deleteDatabase(DATABASE)
    }

    @Test
    fun everyScreenOfTheAppPasses() {
        app = demoApp()
        val findings = AccessibilityFindings(compose)
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.DarkMode(look.dark)) {
                DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(look.font)) { key(look) { NutriApp(app) } }
            }
        }
        for (each in Look.entries) {
            look = each
            fun check(name: String) = findings.check("$name ($each)")
            waitFor(hasText("kcal", substring = true))
            check("Diary")
            tap(hasContentDescription("Day menu")); check("Day menu"); back()
            tap(hasText(DISH, substring = true)); check("Entry sheet"); back()
            tap(hasContentDescription("Add food")); waitFor(hasText(DISH, substring = true)); check("Add food")
            tap(hasText(DISH, substring = true)); check("Amount sheet")
            // The keyboard, the sheet, "Add food": how many times back depends on whether the keyboard came up.
            repeat(3) { if (!exists(hasContentDescription("Day menu"))) back() }
            tab("Recipes"); waitFor(hasText(DISH, substring = true)); check("Recipes")
            tap(hasText(DISH, substring = true)); check("Recipe"); back()
            tab("Report"); waitFor(hasText("kcal", substring = true)); check("Report")
            tab("More")
            check("More")
            for (row in MORE) {
                tap(hasText(row)); compose.waitForIdle(); check(row); back()
            }
            tab("Diary")
        }
        findings.assertNone()
    }

    private fun waitFor(what: SemanticsMatcher) = compose.waitUntilAtLeastOneExists(what, TIMEOUT_MS)

    private fun tap(what: SemanticsMatcher) {
        val target = what and hasClickAction()
        // A lazy list does not hold what is below the fold: look for it by scrolling.
        compose.waitUntil(TIMEOUT_MS) { exists(target) || scrolledTo(target) }
        val node = compose.onAllNodes(target)[0]
        // Below the fold a click would land outside the window. What does not scroll is on the screen.
        runCatching { node.performScrollTo() }
        node.performClick()
        compose.waitForIdle()
    }

    private fun tab(name: String) = tap(hasText(name) and !hasScrollToNodeAction())

    private fun exists(what: SemanticsMatcher) = compose.onAllNodes(what).fetchSemanticsNodes().isNotEmpty()

    private fun scrolledTo(what: SemanticsMatcher): Boolean {
        val lists = compose.onAllNodes(hasScrollToNodeAction())
        return lists.fetchSemanticsNodes().indices.any { runCatching { lists[it].performScrollToNode(what) }.isSuccess }
    }

    private fun back() {
        // As a key: it goes to the window in front (a menu, a sheet), not always to the activity.
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitForIdle()
    }

    /** The demo week, on the last day it was written for. */
    private fun demoApp(): AppCore {
        val json = instrumentation.context.assets.open("demo-en.json").bufferedReader().use { it.readText() }
        instrumentation.targetContext.deleteDatabase(DATABASE)
        val driver = DriverFactory(instrumentation.targetContext).createDriver(DATABASE)
        var now = Clock.System.now()
        val clock = object : Clock {
            override fun now() = now
        }
        val core = NutriCore(createDatabase(driver), clock = clock)
        val file = core.backup.read(json)
        now = file.preview.createdAt
        core.backup.restore(file)
        core.appState.markOnboarded()
        core.appState.markGoalPrompted()
        return AppCore(core, AutomaticBackup(core.backup, NoFiles, null))
    }

    private object NoFiles : BackupStorage {
        override fun list(): List<String> = emptyList()
        override fun read(name: String): ByteArray = error("no files")
        override fun write(name: String, bytes: ByteArray) = Unit
        override fun delete(name: String) = Unit
    }

    private companion object {
        const val DATABASE = "accessibility-walk.db"
        const val DISH = "Buckwheat with chicken"
        const val TIMEOUT_MS = 10_000L
        // "Coach and sharing" needs a server; its screens are in [AccessibilityTest].
        val MORE = listOf("Goals", "Reminders", "Backup and export", "Food databases", "Settings", "Privacy", "About")
    }
}
