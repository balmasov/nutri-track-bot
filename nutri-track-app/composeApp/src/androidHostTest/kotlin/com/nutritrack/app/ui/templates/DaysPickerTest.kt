package com.nutritrack.app.ui.templates

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.nutritrack.app.ui.theme.NutriTheme
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The days picker and the screen around it (S5-03 part 2), as a user and a screen reader meet them: every day of
 * the calendar is a check box that says its whole date, a weekday chip says the whole word, the line above the
 * button says what will be written, and the button is off while that is nothing or too much.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DaysPickerTest {
    @get:Rule
    val compose = createComposeRule()

    /** A Wednesday. */
    private val today = LocalDate(2026, 12, 23)
    private val choice = DaysChoice(today)

    private fun showPicker() = compose.setContent {
        NutriTheme { Column(Modifier.verticalScroll(rememberScrollState())) { DaysPicker(choice, today) } }
    }

    @Test
    fun aDayOfTheCalendarIsACheckBoxThatSaysItsDate() {
        choice.mode = DaysMode.SEVERAL
        showPicker()
        compose.onNodeWithText("December 2026").assertExists()
        compose.onNodeWithText("Tap the days in the calendar.").assertExists()

        val day = compose.onNodeWithContentDescription("Monday, December\u00a028")
        assertEquals(Role.Checkbox, day.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Role))
        day.assertIsOff()
        day.performClick()
        day.assertIsOn()
        compose.onNodeWithContentDescription("Thursday, December\u00a024").performClick()
        assertEquals(setOf(LocalDate(2026, 12, 24), LocalDate(2026, 12, 28)), choice.several)
        compose.onNodeWithText("Chosen: 2\u00a0days").assertExists()

        day.performClick()
        day.assertIsOff()
        compose.onNodeWithText("Chosen: 1\u00a0day").assertExists()
    }

    @Test
    fun theArrowsShowTheOtherMonthsAndKeepWhatWasChosen() {
        choice.mode = DaysMode.SEVERAL
        showPicker()
        compose.onNodeWithContentDescription("Thursday, December\u00a031").performClick()
        compose.onNodeWithContentDescription("Next month").performClick()
        compose.onNodeWithText("January 2027").assertExists()
        compose.onNodeWithContentDescription("Friday, January\u00a01").performClick()
        compose.onNodeWithContentDescription("Previous month").performClick()
        compose.onNodeWithContentDescription("Thursday, December\u00a031").assertIsOn()
        assertEquals(setOf(LocalDate(2026, 12, 31), LocalDate(2027, 1, 1)), choice.several)
    }

    @Test
    fun aWeekdayChipSaysTheWholeWordAndTheWeeksAreTyped() {
        choice.mode = DaysMode.WEEKDAYS
        showPicker()
        // The start day's weekday is chosen already.
        compose.onNodeWithContentDescription("Wednesday").assertIsSelected()
        compose.onNodeWithContentDescription("Monday").performClick()
        assertEquals(setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY), choice.weekdays)

        compose.onNodeWithText("4").performTextReplacement("12")
        assertEquals(12, choice.weeks)
        compose.onNodeWithText("12").performTextReplacement("")
        assertNull(choice.weeks)

        compose.onNodeWithText("Until a date").performClick()
        assertEquals(true, choice.untilDate)
        compose.onNodeWithText("Weeks").assertDoesNotExist()
    }

    @Test
    fun addingIsTheDefaultAndReplacingIsOneTapAway() {
        showPicker()
        compose.onNodeWithText("If a day already has entries").assertExists()
        compose.onNodeWithText("Add to them").performScrollTo().assertIsSelected()
        compose.onNodeWithText("Replace them").performScrollTo().performClick()
        assertEquals(true, choice.replace)
        compose.onNodeWithText("Replace them").assertIsSelected()
    }

    @Test
    fun theLineAboveTheButtonSaysWhatWillBeWritten() {
        var preview by mutableStateOf<DaysPreview?>(DaysPreview(days = 26, kcalPerDay = 2100.0, busyDays = 0, tooMany = false))
        var confirmed = 0
        compose.setContent {
            NutriTheme {
                ApplyDaysScreen(
                    title = "Apply “Training day”", confirm = "Apply", choice = choice, today = today, preview = preview,
                    onConfirm = { confirmed++ }, onBack = {},
                )
            }
        }
        compose.onNodeWithText("26\u00a0days, 2,100\u00a0kcal a day").assertExists()
        compose.onNodeWithText("Days that already have entries", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Apply").assertIsEnabled().performClick()
        assertEquals(1, confirmed)

        preview = DaysPreview(days = 26, kcalPerDay = 2100.0, busyDays = 3, tooMany = false)
        compose.onNodeWithText("Days that already have entries: 3").assertExists()

        // More than a year at once is refused: said, and the button is off.
        preview = DaysPreview(days = 420, kcalPerDay = 2100.0, busyDays = 0, tooMany = true)
        compose.onNodeWithText("That is more than 366 days at once. Choose fewer days.").assertExists()
        compose.onNodeWithText("Apply").assertIsNotEnabled()

        // Nothing chosen: each case says what is missing.
        preview = null
        choice.mode = DaysMode.SEVERAL
        compose.onNodeWithText("Choose at least one day.").assertExists()
        compose.onNodeWithText("Apply").assertIsNotEnabled()
        choice.mode = DaysMode.WEEKDAYS
        choice.toggle(DayOfWeek.WEDNESDAY)
        compose.onNodeWithText("Choose at least one day of the week.").assertExists()
        choice.toggle(DayOfWeek.MONDAY)
        choice.typeWeeks("")
        compose.onNodeWithText("Type how many weeks.").assertExists()
        choice.untilDate = true
        choice.until = LocalDate(2026, 12, 1)
        compose.onNodeWithText("The last day is before the first one.").assertExists()
        compose.onNodeWithText("Apply").assertIsNotEnabled()
    }

    @Test
    fun aCalendarDayIsNotATristateOrARadioButton() {
        choice.mode = DaysMode.SEVERAL
        choice.toggle(LocalDate(2026, 12, 24))
        showPicker()
        val node = compose.onNodeWithContentDescription("Thursday, December\u00a024").fetchSemanticsNode()
        assertEquals(ToggleableState.On, node.config.getOrNull(SemanticsProperties.ToggleableState))
    }
}
