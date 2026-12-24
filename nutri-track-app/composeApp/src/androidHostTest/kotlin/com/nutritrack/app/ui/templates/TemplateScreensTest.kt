package com.nutritrack.app.ui.templates

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTouchWidthIsEqualTo
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import com.nutritrack.app.ui.theme.NutriTheme
import com.nutritrack.shared.diary.model.DiaryEntry
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.templates.DayTemplate
import com.nutritrack.shared.templates.TemplateApplication
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

/**
 * A day template in the list and in its editor (S5-03 part 2): what is shown, what each control is called for a
 * screen reader, and that a row is edited as a diary row is (tap, its bin button, the row's own actions; no swipe).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TemplateScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private val at = Instant.parse("2026-12-23T18:00:00Z")

    private fun item(id: Long, meal: Meal, name: String, grams: Double?, kcal: Double?, edited: Boolean = false) = DiaryEntry(
        id, DayTemplate.ITEM_DATE, meal, null, null, null, name, grams, kcal, 10.0, 5.0, 20.0, "fdc_sr_legacy", 0,
        at, null, null, null, "g", "", null, edited,
    )

    private val oats = item(1, Meal.BREAKFAST, "Oatmeal, dry", 60.0, 228.0)
    private val rice = item(2, Meal.LUNCH, "Rice, cooked", 150.0, 195.0, edited = true)
    private val template = DayTemplate(7, "t-uid", "Training day", "High carbs", at, at, listOf(oats, rice))

    private fun applied(id: Long, days: Int, live: Int, replaced: Boolean = false, removedAt: Instant? = null) = TemplateApplication(
        id, 7, "batch-$id", at, days, LocalDate(2026, 12, 28), LocalDate(2027, 6, 21), replaced, removedAt, live,
    )

    private fun state(template: DayTemplate = this.template, history: List<TemplateApplication> = emptyList()) =
        TemplateEditorState(template, history, DisplayUnit.G, LocalDate(2026, 12, 23), TimeZone.UTC)

    private class Taps {
        val opened = ArrayList<Long>()
        val deleted = ArrayList<Long>()
        val cleared = ArrayList<Meal>()
        val addFood = ArrayList<Meal>()
        val quickAdd = ArrayList<Meal>()
        val removed = ArrayList<Long>()
        var apply = 0
        var name = 0
        var deleteTemplate = 0
    }

    private fun showEditor(state: TemplateEditorState, taps: Taps = Taps()): Taps {
        compose.setContent {
            NutriTheme {
                TemplateEditorContent(
                    state = state,
                    onBack = {},
                    onApply = { taps.apply++ },
                    onName = { taps.name++ },
                    onDeleteTemplate = { taps.deleteTemplate++ },
                    onOpen = { taps.opened += it.id },
                    onDelete = { taps.deleted += it.id },
                    onClear = { taps.cleared += it },
                    onAddFood = { taps.addFood += it },
                    onQuickAdd = { taps.quickAdd += it },
                    onRemoveApplied = { taps.removed += it.id },
                )
            }
        }
        return taps
    }

    private fun scrollTo(text: String) = compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text, substring = true))

    @Test
    fun theEditorShowsTheDayWithItsTotalsAndEveryMeal() {
        val taps = showEditor(state())
        compose.onNodeWithText("Training day").assertExists()
        compose.onNodeWithText("High carbs").assertExists()
        compose.onNodeWithText("423\u00a0kcal · P\u00a020\u00a0g · F\u00a010\u00a0g · C\u00a040\u00a0g").assertExists()
        compose.onNodeWithText("Apply to days…").assertIsEnabled().performClick()
        assertEquals(1, taps.apply)

        compose.onNodeWithText("Oatmeal, dry").assertExists()
        compose.onNodeWithText("60\u00a0g").assertExists()
        // A value typed by hand stays marked, as in the diary.
        compose.onNodeWithText("edited").assertExists()
        Meal.entries.forEach { meal ->
            val label = meal.name.lowercase().replaceFirstChar { it.uppercase() }
            scrollTo("Add to ${label.lowercase()}")
            compose.onNodeWithText(label).assertExists()
            compose.onNodeWithContentDescription("$label menu").assertExists()
        }
    }

    @Test
    fun aRowOpensOnATapAndIsDeletedByItsBinButtonOrItsOwnAction() {
        val taps = showEditor(state())
        compose.onNodeWithText("Oatmeal, dry").performClick()
        assertEquals(listOf(1L), taps.opened)

        // As on a day, a row has no swipe of its own: nothing is deleted by one. The bin button of the row deletes,
        // at one tap.
        compose.onNodeWithText("Rice, cooked").performTouchInput { swipeLeft(startX = right - 10f, endX = left + 10f, durationMillis = 300) }
        compose.waitForIdle()
        assertEquals(emptyList<Long>(), taps.deleted)
        compose.onNodeWithContentDescription("Delete Rice, cooked")
            .assertTouchWidthIsEqualTo(48.dp).assertTouchHeightIsEqualTo(48.dp)
            .performClick()
        assertEquals(listOf(2L), taps.deleted)

        // A screen reader has "Edit" and "Delete" on the row itself as well.
        val actions = compose.onNodeWithText("Oatmeal, dry").fetchSemanticsNode().config
            .getOrNull(SemanticsActions.CustomActions).orEmpty()
        assertEquals(listOf("Edit", "Delete"), actions.map { it.label })
        actions.first { it.label == "Delete" }.action()
        assertEquals(listOf(2L, 1L), taps.deleted)
    }

    @Test
    fun aMealIsAddedToAndCleared() {
        val taps = showEditor(state())
        compose.onNodeWithText("Add to breakfast").performClick()
        assertEquals(listOf(Meal.BREAKFAST), taps.addFood)

        compose.onNodeWithContentDescription("Breakfast menu").performClick()
        compose.onNodeWithText("Quick add").performClick()
        assertEquals(listOf(Meal.BREAKFAST), taps.quickAdd)

        compose.onNodeWithContentDescription("Breakfast menu").performClick()
        compose.onNodeWithText("Clear this meal").assertIsEnabled().performClick()
        assertEquals(listOf(Meal.BREAKFAST), taps.cleared)

        // A meal without foods has nothing to clear.
        scrollTo("Add to dinner")
        compose.onNodeWithContentDescription("Dinner menu").performClick()
        compose.onNodeWithText("Clear this meal").assertIsNotEnabled()
    }

    @Test
    fun theMenuRenamesAndDeletes() {
        val taps = showEditor(state())
        compose.onNodeWithContentDescription("More actions for this template").performClick()
        compose.onNodeWithText("Name and description").performClick()
        assertEquals(1, taps.name)
        compose.onNodeWithContentDescription("More actions for this template").performClick()
        compose.onNodeWithText("Delete").performClick()
        assertEquals(1, taps.deleteTemplate)
    }

    @Test
    fun anEmptyTemplateSaysSoAndCannotBeApplied() {
        showEditor(state(template.copy(items = emptyList(), description = null)))
        compose.onNodeWithText("This template has no foods yet.", substring = true).assertExists()
        compose.onNodeWithText("Apply to days…").assertIsNotEnabled()
    }

    @Test
    fun theHistorySaysWhereItWasAppliedAndTakesTheEntriesOut() {
        val taps = showEditor(
            state(
                history = listOf(
                    applied(3, days = 26, live = 52),
                    applied(2, days = 1, live = 0, replaced = true, removedAt = Instant.parse("2026-12-24T09:00:00Z")),
                ),
            ),
        )
        scrollTo("History")
        scrollTo("Applied to 26\u00a0days on Dec\u00a023")
        // Into another year: both ends say their year.
        compose.onNodeWithText("December\u00a028, 2026 – June\u00a021, 2027 · Still in the diary: 52").assertExists()
        scrollTo("Remove these entries")
        compose.onNodeWithText("Remove these entries").performClick()
        assertEquals(listOf(3L), taps.removed)

        // Taken out already: said, and nothing left to remove (one button only, for the first line).
        scrollTo("Applied to 1\u00a0day on Dec\u00a023")
        scrollTo("Removed from the diary: Dec\u00a024")
        compose.onNodeWithText("The entries those days had were replaced.").assertExists()
        compose.onNodeWithText("Still in the diary: 0", substring = true).assertDoesNotExist()
    }

    @Test
    fun aNewTemplateHasNoHistoryYet() {
        showEditor(state())
        scrollTo("History")
        scrollTo("Not applied yet.")
    }

    @Test
    fun aRowOfTheListNamesItsButtonsAfterTheTemplate() {
        var opened = 0
        var applied = 0
        var named = 0
        var deleted = 0
        compose.setContent {
            NutriTheme {
                TemplateListRow(
                    template = template, kcal = "423\u00a0kcal",
                    onOpen = { opened++ }, onApply = { applied++ }, onName = { named++ }, onDelete = { deleted++ },
                )
            }
        }
        compose.onNodeWithText("Training day").performClick()
        assertEquals(1, opened)
        compose.onNodeWithText("High carbs · Items: 2").assertExists()
        compose.onNodeWithText("423\u00a0kcal").assertExists()
        compose.onNodeWithContentDescription("Apply “Training day”").performClick()
        assertEquals(1, applied)

        compose.onNodeWithContentDescription("More actions for Training day").performClick()
        compose.onNodeWithText("Apply to days…").assertIsEnabled()
        compose.onNodeWithText("Edit template").assertExists()
        compose.onNodeWithText("Name and description").performClick()
        assertEquals(1, named)
        compose.onNodeWithContentDescription("More actions for Training day").performClick()
        compose.onNodeWithText("Delete").performClick()
        assertEquals(1, deleted)

        val actions = compose.onNodeWithText("Training day").fetchSemanticsNode().config
            .getOrNull(SemanticsActions.CustomActions).orEmpty()
        assertEquals(listOf("Apply “Training day”", "Name and description", "Delete"), actions.map { it.label })
    }
}
