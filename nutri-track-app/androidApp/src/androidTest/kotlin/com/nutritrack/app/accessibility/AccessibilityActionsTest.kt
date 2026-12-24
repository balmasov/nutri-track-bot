package com.nutritrack.app.accessibility

import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.nutritrack.app.NutriApp
import com.nutritrack.app.core.AppCore
import com.nutritrack.shared.label.LabelInput
import com.nutritrack.shared.label.ServingInput
import com.nutritrack.shared.barcode.UserProductService
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * What TalkBack offers for a row (swipe up or down) and what it says afterwards, read from the tree that TalkBack
 * itself reads, on the running app with made-up data ([DemoApp]).
 */
class AccessibilityActionsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
    private lateinit var app: AppCore

    @Before
    fun open() {
        // The spoken state of a row is a field of its own since Android 11.
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
        app = DemoApp.open()
        app.core.userProducts.submit(
            UserProductService.LabelProduct(
                gtin = "0012345678905", name = "Trail mix", serving = ServingInput.Serving(40.0, "g", "1/4 cup (40g)"),
                basis = UserProductService.Basis.PER_SERVING, values = LabelInput.Values(200.0, 12.0, 18.0, 6.0),
            ),
        )
        compose.setContent { NutriApp(app) }
    }

    @After
    fun deleteTheDatabase() = DemoApp.delete()

    @Test
    fun aDiaryRowCanBeEditedRepeatedDeletedAndSelected() {
        val row = await("a diary row") { it.hasAll("Edit", "Repeat", "Delete", "Select") }
        val name = row.spoken().substringBefore(",").trim()
        row.act("Select")
        await("the count") { "1 selected" in it.spoken() }
        assertEquals("Selected", await("the selected row") { it.labels() == listOf("Deselect") }.stateDescription)
        assertEquals("Not selected", await("another row") { it.labels() == listOf("Select") }.stateDescription)
        await("the selected row") { it.labels() == listOf("Deselect") }.act("Deselect")
        // Selecting goes on with nothing selected, until it is closed.
        await("the bar without a count") { "Select entries" in it.spoken() }
        await("Cancel selection") { it.isClickable && it.spoken() == "Cancel selection" }.performAction(AccessibilityNodeInfo.ACTION_CLICK)

        val before = app.core.diary.day(app.core.diary.today()).size
        await("the row again") { it.hasAll("Edit", "Repeat", "Delete", "Select") && name in it.spoken() }.act("Delete")
        await("an announced \"Deleted\"") { it.announced("Deleted: ") }
        assertEquals(before - 1, app.core.diary.day(app.core.diary.today()).size)
        await("Undo") { it.isClickable && it.spoken() == "Undo" }.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        compose.waitUntil(TIMEOUT_MS) { app.core.diary.day(app.core.diary.today()).size == before }

        await("the row after Undo") { it.hasAll("Repeat") && name in it.spoken() }.act("Repeat")
        compose.waitUntil(TIMEOUT_MS) { app.core.diary.day(app.core.diary.today()).size == before + 1 }
        await("an announced \"Logged\"") { it.announced("Logged") }
    }

    @Test
    fun copyingFromYesterdayIsAnnounced() {
        val add = await("the button") { it.isClickable && it.spoken() == "Add food" }
        // Compose gives the role to an extra child when the button has a text of its own.
        assertTrue("read out as a button", add.below().any { it.className == "android.widget.Button" })
        await("the menu") { it.isClickable && it.spoken() == "Breakfast menu" }.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        await("the row") { it.isClickable && it.spoken() == "Copy from yesterday" }.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        await("an announced copy") { it.liveRegion != 0 && it.below().any { node -> node.spoken() == "Undo" } }
    }

    @Test
    fun aProductCanBeEditedAndDeleted() {
        await("Recipes") { it.isClickable && it.spoken() == "Recipes" }.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        await("My products") { it.isClickable && it.spoken() == "My products" }.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        await("the product") { it.labels() == listOf("Edit", "Delete") && "Trail mix" in it.spoken() }.act("Delete")
        await("an announced \"Deleted\"") { it.announced("Deleted: Trail mix") }
        await("Undo") { it.isClickable && it.spoken() == "Undo" }.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        await("the product again") { it.labels() == listOf("Edit", "Delete") && "Trail mix" in it.spoken() }
    }

    private fun await(what: String, matches: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo {
        var found: AccessibilityNodeInfo? = null
        val end = System.currentTimeMillis() + TIMEOUT_MS
        while (found == null && System.currentTimeMillis() < end) {
            compose.waitForIdle()
            found = automation.rootInActiveWindow?.let { root -> root.asItIsNow().firstOrNull(matches) }
            if (found == null) Thread.sleep(100)
        }
        if (found == null) {
            // What it reads instead: the first thing anyone needs to see why a row or a bar was not found.
            val read = automation.rootInActiveWindow?.asItIsNow().orEmpty()
                .mapNotNull { node -> (node.contentDescription ?: node.text)?.toString()?.takeIf { it.isNotBlank() } }
                .joinToString(" | ")
            throw AssertionError("TalkBack finds no $what. It reads: $read")
        }
        return found!!
    }

    /**
     * The node and everything below it, each read from the app again. This process keeps a copy of every node it has
     * seen and renews it only when the app says that the node changed, and Compose says so only to a screen reader
     * that is switched on, never to a test. Without the new read, a change that moves nothing else on the screen (the
     * last row deselected: the bar says "Select entries") is never seen here, though TalkBack would hear it.
     */
    private fun AccessibilityNodeInfo.asItIsNow(): Sequence<AccessibilityNodeInfo> = sequence {
        if (!refresh()) return@sequence
        yield(this@asItIsNow)
        for (i in 0 until childCount) getChild(i)?.let { yieldAll(it.asItIsNow()) }
    }

    private fun AccessibilityNodeInfo.below(): Sequence<AccessibilityNodeInfo> = sequence {
        yield(this@below)
        for (i in 0 until childCount) getChild(i)?.let { yieldAll(it.below()) }
    }

    /** What TalkBack reads for the node: its own words, or those of what it groups. */
    private fun AccessibilityNodeInfo.spoken(): String =
        (contentDescription ?: text)?.toString()
            ?: (0 until childCount).mapNotNull { getChild(it) }.filter { !it.isClickable }.map { it.spoken() }.filter { it.isNotEmpty() }.joinToString()

    /** The named actions of the menu that opens with a swipe up or down. */
    private fun AccessibilityNodeInfo.labels(): List<String> =
        actionList.filter { it.id !in STANDARD_IDS }.mapNotNull { it.label?.toString() }

    private fun AccessibilityNodeInfo.hasAll(vararg names: String) = labels().containsAll(names.toList())

    private fun AccessibilityNodeInfo.act(label: String) =
        assertTrue(label, performAction(actionList.first { it.id !in STANDARD_IDS && it.label?.toString() == label }.id))

    /** Read out without being touched. */
    private fun AccessibilityNodeInfo.announced(start: String) = liveRegion != 0 && below().any { it.spoken().startsWith(start) }

    private companion object {
        const val TIMEOUT_MS = 30_000L

        /** Click and long click can have a label too ("double-tap to open"); they are not in the menu. */
        val STANDARD_IDS = setOf(AccessibilityNodeInfo.ACTION_CLICK, AccessibilityNodeInfo.ACTION_LONG_CLICK)
    }
}
