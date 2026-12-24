package com.nutritrack.app.ui.diary

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertTouchWidthIsEqualTo
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import com.nutritrack.app.core.AppCore
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.core.LocalNutriCore
import com.nutritrack.app.ui.components.LocalSnackbarHostState
import com.nutritrack.app.ui.theme.NutriTheme
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.backup.AutomaticBackup
import com.nutritrack.shared.backup.BackupStorage
import com.nutritrack.shared.data.DriverFactory
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.diary.model.NewEntry
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import kotlinx.coroutines.cancel
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Deleting on the user's own day, on the real screen over a real database: every entry has its own bin button
 * (48 dp, "Delete <name>", at once, with Undo); several are deleted after selecting them (a long press, or "Select"
 * in the day's menu), with one Undo for all; Back and ✕ leave selecting; and a swipe sideways means "another day"
 * everywhere, on a row and on its bin button too, and deletes nothing.
 */
@RunWith(RobolectricTestRunner::class)
// A Pixel 10 in portrait, so that the three entries are on the screen without scrolling.
@Config(sdk = [34], qualifiers = "w411dp-h914dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class DayDeleteAndSelectTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val day = LocalDate(2026, 12, 23)
    private val clock = object : Clock {
        override fun now() = Instant.parse("2026-12-23T12:00:00Z")
    }
    private val core = NutriCore(createDatabase(DriverFactory(context).createDriver()), clock = clock, deviceZone = { TimeZone.UTC })
    private lateinit var app: AppCore

    /** The day on the screen: a swipe changes it. */
    private var shown by mutableStateOf(day)

    private fun log(meal: Meal, name: String, grams: Double, kcal: Double) {
        core.diary.logEntries(listOf(NewEntry(meal, null, null, null, name, grams, Nutrients(kcal, 10.0, 5.0, 20.0), FoodSource.USER.dbValue)), day)
    }

    @Before
    fun show() {
        log(Meal.BREAKFAST, OATS, 60.0, 228.0)
        log(Meal.LUNCH, SOUP, 300.0, 150.0)
        log(Meal.LUNCH, RICE, 150.0, 195.0)
        app = AppCore(core, AutomaticBackup(core.backup, NoFiles, null))
        compose.setContent {
            // A snackbar state of this test's own, as the app's shell gives one: the default is one for the whole
            // process, and a snackbar left in it would lie over the next test's screen.
            val snackbars = remember { SnackbarHostState() }
            CompositionLocalProvider(LocalAppCore provides app, LocalNutriCore provides core, LocalSnackbarHostState provides snackbars) {
                NutriTheme {
                    DayScreen(date = shown, today = day, onDateChange = { shown = it }, onAddFood = {})
                }
            }
        }
        await { rows(OATS) == 1 && rows(RICE) == 1 }
    }

    @After
    fun stop() {
        app.scope.cancel()
    }

    /** The database works off the main thread: let the screen catch up until [condition] holds. */
    private fun await(condition: () -> Boolean) = compose.waitUntil(timeoutMillis = 15_000) {
        compose.waitForIdle()
        condition()
    }

    private fun rows(name: String) = compose.onAllNodes(hasText(name)).fetchSemanticsNodes().size
    private fun row(name: String) = compose.onNodeWithText(name)
    private fun bin(name: String) = compose.onNodeWithContentDescription("Delete $name")
    private fun shows(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
    private fun names() = core.diary.day(day).map { it.description }.toSet()
    private fun actionsOf(name: String) = row(name).fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty()
    private fun stateOf(name: String) = row(name).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)

    /** While entries are being selected every row says "Selected" or "Not selected" (and shows its check box). */
    private fun rowsBeingSelected() = listOf(OATS, SOUP, RICE).count { rows(it) == 1 && stateOf(it) != null }
    private fun sheetOf(name: String) = compose.onAllNodes(hasText(name) and isHeading()).fetchSemanticsNodes().size

    private fun selectFromTheDayMenu() {
        compose.onNodeWithContentDescription("Day menu").performClick()
        compose.onNodeWithText("Select").performClick()
        compose.waitForIdle()
    }

    // The bin button of a row

    @Test
    fun everyEntryHasItsOwnDeleteButtonOf48Dp() {
        listOf(OATS, SOUP, RICE).forEach { name ->
            bin(name)
                .assertHasClickAction()
                .assertIsEnabled()
                .assertTouchWidthIsEqualTo(48.dp)
                .assertTouchHeightIsEqualTo(48.dp)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        }
    }

    @Test
    fun theDeleteButtonDeletesAtOnceAndUndoBringsTheEntryBack() {
        bin(SOUP).performClick()
        // No question is asked: the entry is gone, and the snackbar says which one.
        await { rows(SOUP) == 0 && shows("Deleted: $SOUP") }
        assertEquals(setOf(OATS, RICE), names())

        compose.onNodeWithText("Undo").performClick()
        await { rows(SOUP) == 1 }
        assertEquals(setOf(OATS, SOUP, RICE), names())
        assertEquals(day, shown)
    }

    @Test
    fun aTapOnARowStillOpensTheEntry() {
        assertEquals(0, sheetOf(OATS))
        row(OATS).performClick()
        await { sheetOf(OATS) == 1 }
        assertEquals(3, names().size)
    }

    // A swipe sideways is the day's, on a row as anywhere else

    @Test
    fun aSwipeToTheLeftOnARowIsTheNextDayAndDeletesNothing() {
        row(SOUP).performTouchInput { swipeLeft(startX = centerX, endX = left + 10f, durationMillis = 300) }
        compose.waitForIdle()
        assertEquals(LocalDate(2026, 12, 24), shown)
        assertEquals(setOf(OATS, SOUP, RICE), names())
    }

    @Test
    fun aSwipeToTheRightOnARowIsTheDayBefore() {
        row(SOUP).performTouchInput { swipeRight(startX = left + 10f, endX = centerX, durationMillis = 300) }
        compose.waitForIdle()
        assertEquals(LocalDate(2026, 12, 22), shown)
        assertEquals(setOf(OATS, SOUP, RICE), names())
    }

    @Test
    fun aSwipeThatStartsOnTheDeleteButtonIsTheDaysTooAndDeletesNothing() {
        bin(RICE).performTouchInput { swipeLeft(startX = centerX, endX = centerX - 200.dp.toPx(), durationMillis = 300) }
        compose.waitForIdle()
        assertEquals(LocalDate(2026, 12, 24), shown)
        assertEquals(setOf(OATS, SOUP, RICE), names())
    }

    @Test
    fun aShortPullOnARowChangesNothing() {
        // Slowly, then as a flick: 60 dp is short of what a change of day takes, and speed does not count.
        row(SOUP).performTouchInput { swipeLeft(startX = centerX, endX = centerX - 60.dp.toPx(), durationMillis = 1500) }
        row(SOUP).performTouchInput { swipeLeft(startX = centerX, endX = centerX - 60.dp.toPx(), durationMillis = 60) }
        compose.waitForIdle()
        assertEquals(day, shown)
        assertEquals(setOf(OATS, SOUP, RICE), names())
        // And the row is where it was, with nothing opened.
        bin(SOUP).assertIsEnabled()
        assertEquals(0, sheetOf(SOUP))
    }

    // Selecting several

    @Test
    fun aLongPressStartsSelectingWithThatEntry() {
        row(SOUP).performTouchInput { longClick() }
        compose.waitForIdle()

        compose.onNodeWithText("1 selected").assertExists()
        assertEquals(3, rowsBeingSelected())
        assertEquals("Selected", stateOf(SOUP))
        assertEquals("Not selected", stateOf(OATS))
        // The bar deletes now: the rows' own bins are out of the way, and so is the day's menu.
        bin(SOUP).assertDoesNotExist()
        bin(OATS).assertDoesNotExist()
        compose.onNodeWithContentDescription("Day menu").assertDoesNotExist()
        compose.onNodeWithContentDescription("Delete 1\u00a0entry").assertIsEnabled()

        // A tap selects now, and takes out again.
        row(RICE).performClick()
        compose.onNodeWithText("2 selected").assertExists()
        compose.onNodeWithContentDescription("Delete 2\u00a0entries").assertIsEnabled()
        row(RICE).performClick()
        compose.onNodeWithText("1 selected").assertExists()
        assertEquals(0, sheetOf(RICE))
        assertEquals(3, names().size)
    }

    @Test
    fun selectInTheDayMenuStartsSelectingWithNothingSelected() {
        selectFromTheDayMenu()

        compose.onNodeWithText("Select entries").assertExists()
        assertEquals(3, rowsBeingSelected())
        listOf(OATS, SOUP, RICE).forEach { assertEquals("Not selected", stateOf(it)) }
        // Nothing to do yet.
        compose.onNodeWithContentDescription("Delete").assertIsNotEnabled()
        compose.onNodeWithContentDescription("More actions for the selection").assertIsNotEnabled()

        row(OATS).performClick()
        row(RICE).performClick()
        compose.onNodeWithText("2 selected").assertExists()
        assertEquals("Selected", stateOf(OATS))
        assertEquals("Not selected", stateOf(SOUP))
        assertEquals("Selected", stateOf(RICE))
    }

    @Test
    fun takingTheLastEntryOutAgainKeepsSelecting() {
        row(SOUP).performTouchInput { longClick() }
        row(SOUP).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Select entries").assertExists()
        assertEquals(3, rowsBeingSelected())
        // A tap still selects, it does not open the entry.
        row(OATS).performClick()
        compose.onNodeWithText("1 selected").assertExists()
        assertEquals(0, sheetOf(OATS))
    }

    @Test
    fun deleteInTheBarDeletesAllSelectedAndOneUndoBringsThemAllBack() {
        selectFromTheDayMenu()
        row(OATS).performClick()
        row(RICE).performClick()
        compose.onNodeWithContentDescription("Delete 2\u00a0entries").performClick()

        // At once, with no question; selecting is over.
        await { rows(OATS) == 0 && rows(RICE) == 0 && shows("Deleted: 2") }
        assertEquals(setOf(SOUP), names())
        compose.onNodeWithContentDescription("Day menu").assertExists()
        assertEquals(0, rowsBeingSelected())
        bin(SOUP).assertExists()

        compose.onNodeWithText("Undo").performClick()
        await { rows(OATS) == 1 && rows(RICE) == 1 }
        assertEquals(setOf(OATS, SOUP, RICE), names())
    }

    @Test
    fun theCrossLeavesSelecting() {
        row(SOUP).performTouchInput { longClick() }
        compose.onNodeWithContentDescription("Cancel selection").performClick()
        compose.waitForIdle()
        assertSelectingIsOver()
    }

    @Test
    fun backLeavesSelecting() {
        selectFromTheDayMenu()
        row(SOUP).performClick()
        compose.onNodeWithText("1 selected").assertExists()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        assertSelectingIsOver()
        // Back left selecting, not the screen.
        assertEquals(false, compose.activity.isFinishing)
    }

    private fun assertSelectingIsOver() {
        compose.onNodeWithContentDescription("Cancel selection").assertDoesNotExist()
        compose.onNodeWithContentDescription("Day menu").assertExists()
        assertEquals(0, rowsBeingSelected())
        listOf(OATS, SOUP, RICE).forEach { bin(it).assertExists() }
        assertEquals(setOf(OATS, SOUP, RICE), names())
        // A tap opens an entry again.
        row(OATS).performClick()
        await { sheetOf(OATS) == 1 }
    }

    @Test
    fun whileSelectingASwipeIsStillTheDaysAndDeletesNothing() {
        row(SOUP).performTouchInput { longClick() }
        compose.onNodeWithText("1 selected").assertExists()
        row(SOUP).performTouchInput { swipeLeft(startX = centerX, endX = left + 10f, durationMillis = 300) }
        compose.waitForIdle()
        assertEquals(LocalDate(2026, 12, 24), shown)
        assertEquals(setOf(OATS, SOUP, RICE), names())
        // Another day starts afresh.
        compose.onNodeWithContentDescription("Cancel selection").assertDoesNotExist()
    }

    @Test
    fun theSelectionCanBeCopiedMovedAndSavedFromTheBarsMenu() {
        row(SOUP).performTouchInput { longClick() }
        compose.onNodeWithContentDescription("More actions for the selection").performClick()
        // That each item calls its action: SelectionTopBarTest. What "Save as template" saves, and its Undo:
        // SaveEntriesAsTemplateTest (its name dialog is not opened here: with the focused field in it Compose never
        // comes to rest under Robolectric).
        listOf("Copy to…", "Move to…", "Save as meal", "Save as template").forEach { compose.onNodeWithText(it).assertExists() }
        // Without students nothing is sent to them.
        compose.onNodeWithText("Copy to students").assertDoesNotExist()

        compose.onNodeWithText("Copy to…").performClick()
        await { shows("Copy to") }
        // The selection waits for the answer.
        compose.onNodeWithText("1 selected").assertExists()
        assertEquals(setOf(OATS, SOUP, RICE), names())
    }

    // TalkBack

    @Test
    fun aScreenReaderDeletesAndSelectsFromTheRowsOwnActions() {
        assertEquals(listOf("Edit", "Repeat", "Delete", "Select"), actionsOf(SOUP).map { it.label })
        val delete = actionsOf(SOUP).first { it.label == "Delete" }
        compose.runOnUiThread { delete.action() }
        await { rows(SOUP) == 0 && shows("Deleted: $SOUP") }
        assertEquals(setOf(OATS, RICE), names())

        // "Select" is the long press without the gesture.
        val select = actionsOf(OATS).first { it.label == "Select" }
        compose.runOnUiThread { select.action() }
        compose.waitForIdle()
        // The count is read out when it changes.
        compose.onNodeWithText("1 selected").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
        assertEquals(listOf("Deselect"), actionsOf(OATS).map { it.label })
        assertEquals(listOf("Select"), actionsOf(RICE).map { it.label })
        compose.onNodeWithContentDescription("Cancel selection").assertHasClickAction()
        compose.onNodeWithContentDescription("Delete 1\u00a0entry").assertHasClickAction()
    }

    private object NoFiles : BackupStorage {
        override fun list(): List<String> = emptyList()
        override fun read(name: String): ByteArray = error("no files")
        override fun write(name: String, bytes: ByteArray) = Unit
        override fun delete(name: String) = Unit
    }

    private companion object {
        const val OATS = "Oatmeal, dry"
        const val SOUP = "Chicken soup"
        const val RICE = "Rice, cooked"
    }
}
