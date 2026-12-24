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
    fun aWeekIsChosenByAnyOfItsDaysAndThereIsNothingElseToChoose() {
        val weeks = DaysChoice(today, weeksOnly = true)
        compose.setContent {
            NutriTheme { Column(Modifier.verticalScroll(rememberScrollState())) { DaysPicker(weeks, today) } }
        }
        // No "One day / Several days / By weekday": a week goes onto weeks.
        compose.onNodeWithText("Which days").assertDoesNotExist()
        compose.onNodeWithText("Several days").assertDoesNotExist()
        compose.onNodeWithText("If a day already has entries").assertExists()
        compose.onNodeWithText("Which weeks").assertExists()
        compose.onNodeWithText("Tap any day of a week to choose that week.").assertExists()

        // Tuesday the 29th: the whole week from Sunday the 27th is marked.
        compose.onNodeWithContentDescription("Tuesday, December\u00a029").performClick()
        assertEquals(setOf(LocalDate(2026, 12, 27)), weeks.weekStarts)
        compose.onNodeWithContentDescription("Sunday, December\u00a027").assertIsOn()
        compose.onNodeWithContentDescription("Thursday, December\u00a031").assertIsOn()
        compose.onNodeWithContentDescription("Saturday, December\u00a026").assertIsOff()
        compose.onNodeWithText("Chosen: 1\u00a0week").assertExists()

        compose.onNodeWithContentDescription("Monday, December\u00a021").performClick()
        assertEquals(listOf(LocalDate(2026, 12, 20), LocalDate(2026, 12, 27)), weeks.targets)
        compose.onNodeWithText("Chosen: 2\u00a0weeks").assertExists()

        // Any day of a chosen week takes the week out again.
        compose.onNodeWithContentDescription("Thursday, December\u00a031").performClick()
        assertEquals(setOf(LocalDate(2026, 12, 20)), weeks.weekStarts)
        compose.onNodeWithContentDescription("Sunday, December\u00a027").assertIsOff()
    }

    @Test
    fun aCopyNamesWhatItCopiesAndAWeekSaysItsEntries() {
        val weeks = DaysChoice(today, weeksOnly = true)
        var preview by mutableStateOf<DaysPreview?>(null)
        var confirmed = 0
        compose.setContent {
            NutriTheme {
                ApplyDaysScreen(
                    title = "Copy to my diary", confirm = "Copy", choice = weeks, today = today, preview = preview,
                    onConfirm = { confirmed++ }, onBack = {},
                    header = { androidx.compose.material3.Text("Dec 20 – Dec 26") },
                )
            }
        }
        compose.onNodeWithText("Dec 20 – Dec 26").assertExists()
        compose.onNodeWithText("Choose at least one week.").assertExists()
        compose.onNodeWithText("Copy").assertIsNotEnabled()

        weeks.toggleWeek(LocalDate(2026, 12, 27))
        weeks.toggleWeek(LocalDate(2027, 1, 3))
        // The days of a week do not all get the same, so the line counts entries, not the energy of a day.
        preview = DaysPreview(days = 8, kcalPerDay = null, busyDays = 1, tooMany = false, entries = 19)
        compose.onNodeWithText("8\u00a0days, entries: 19").assertExists()
        compose.onNodeWithText("Days that already have entries: 1").assertExists()
        compose.onNodeWithText("Copy").assertIsEnabled().performClick()
        assertEquals(1, confirmed)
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
