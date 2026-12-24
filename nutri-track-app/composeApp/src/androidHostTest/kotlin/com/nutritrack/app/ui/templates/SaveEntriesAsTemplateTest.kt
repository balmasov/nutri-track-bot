package com.nutritrack.app.ui.templates

import android.content.Context
import androidx.compose.material3.Button
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nutritrack.app.core.AppCore
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.core.LocalNutriCore
import com.nutritrack.app.ui.components.LocalSnackbarHostState
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.components.rememberUndoSnackbar
import com.nutritrack.app.ui.format.LocalFormatters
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
 * "Save as template" of entries selected on a day, as the day's screen does it, over a real database: a template
 * of those entries only, a snackbar that says so, and its Undo takes the template away again.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class SaveEntriesAsTemplateTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val day = LocalDate(2026, 12, 23)
    private val clock = object : Clock {
        override fun now() = Instant.parse("2026-12-23T12:00:00Z")
    }
    private val core = NutriCore(createDatabase(DriverFactory(context).createDriver()), clock = clock, deviceZone = { TimeZone.UTC })

    private fun log(meal: Meal, name: String): Long = core.diary.logEntries(
        listOf(NewEntry(meal, null, null, null, name, 100.0, Nutrients(150.0, 10.0, 5.0, 20.0), FoodSource.USER.dbValue)), day,
    ).entries.single().id

    private val app = AppCore(core, AutomaticBackup(core.backup, NoFiles, null))

    @After
    fun stop() {
        app.scope.cancel()
    }

    private fun show(ids: Collection<Long>) {
        compose.setContent {
            // A snackbar state of this test's own: the default is one for the whole process.
            val snackbars = remember { SnackbarHostState() }
            CompositionLocalProvider(LocalAppCore provides app, LocalNutriCore provides core, LocalSnackbarHostState provides snackbars) {
                NutriTheme {
                    val undo = rememberUndoSnackbar()
                    val format = LocalFormatters.current
                    val actions = remember { TemplateActions(app, undo, format) }
                    Scaffold(snackbarHost = { NutriSnackbarHost() }) {
                        Button(onClick = { actions.saveEntries(day, ids, "Soup day", null) }) { Text("Save them") }
                    }
                }
            }
        }
    }

    private fun await(condition: () -> Boolean) = compose.waitUntil(timeoutMillis = 15_000) {
        compose.waitForIdle()
        condition()
    }

    private fun shows(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun theSelectedEntriesBecomeATemplateAndUndoTakesItAway() {
        log(Meal.BREAKFAST, "Oatmeal, dry")
        val soup = log(Meal.LUNCH, "Chicken soup")
        val rice = log(Meal.LUNCH, "Rice, cooked")
        show(listOf(soup, rice))

        compose.onNodeWithText("Save them").performClick()
        await { shows("Template saved: Soup day") }
        val saved = core.templates.list().single()
        assertEquals("Soup day", saved.name)
        assertEquals(listOf("Chicken soup", "Rice, cooked"), saved.items.map { it.description })
        // The day keeps its entries.
        assertEquals(3, core.diary.day(day).size)

        compose.onNodeWithText("Undo").performClick()
        await { core.templates.list().isEmpty() }
        assertEquals(3, core.diary.day(day).size)
    }

    @Test
    fun entriesThatAreGoneMeanwhileSaveNothingAndSaySo() {
        val soup = log(Meal.LUNCH, "Chicken soup")
        core.diary.delete(soup)
        show(listOf(soup))

        compose.onNodeWithText("Save them").performClick()
        await { shows("These entries are no longer there, so there is nothing to save.") }
        assertEquals(emptyList(), core.templates.list())
    }

    private object NoFiles : BackupStorage {
        override fun list(): List<String> = emptyList()
        override fun read(name: String): ByteArray = error("no files")
        override fun write(name: String, bytes: ByteArray) = Unit
        override fun delete(name: String) = Unit
    }
}
