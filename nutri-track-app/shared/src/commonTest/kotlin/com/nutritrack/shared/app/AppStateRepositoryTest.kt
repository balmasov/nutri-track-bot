package com.nutritrack.shared.app

import com.nutritrack.shared.diary.input.ParsedInput
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.rawcooked.WeighedAs
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.testCore
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

class AppStateRepositoryTest {
    private val clock = MutableClock(Instant.parse("2026-12-02T17:00:00Z"))
    private val core = testCore(clock).also(Fixtures::seed)
    private val state = core.appState
    private val today = LocalDate(2026, 12, 2)

    private fun quickAdd(date: LocalDate = today) =
        core.diary.logQuickAdd(ParsedInput.QuickAdd(100.0, null, null, null), Meal.SNACK, date)

    @Test
    fun aFreshInstallStartsWithDefaults() {
        assertEquals(AppState.DEFAULT, state.get())
        assertFalse(state.get().onboarded)
        assertEquals(FoodMode.ONLINE, state.get().foodMode)
        assertFalse(state.get().offlineOnly)
        assertEquals(ThemeSetting.SYSTEM, state.get().theme)
    }

    @Test
    fun marksKeepTheFirstTime() {
        val first = clock.instant
        state.markOnboarded()
        clock.advance(1.hours)
        state.markOnboarded()
        state.markOffNoticeShown()
        assertEquals(first, state.get().onboardedAt)
        assertEquals(clock.instant, state.get().offNoticeShownAt)
        assertTrue(state.get().onboarded)
    }

    @Test
    fun settingsAreStored() {
        state.setTheme(ThemeSetting.DARK)
        state.setFoodMode(FoodMode.OFFLINE_ONLY)
        assertEquals(ThemeSetting.DARK, state.get().theme)
        assertEquals(FoodMode.OFFLINE_ONLY, state.get().foodMode)
        assertTrue(state.get().offlineOnly)
        state.setFoodMode(FoodMode.ONLINE)
        assertFalse(state.get().offlineOnly)
        assertNull(state.get().onboardedAt) // settings do not mark anything
    }

    @Test
    fun dynamicColourAndTheCaloriesHeadlineAreStored() {
        assertFalse(state.get().dynamicColor)
        assertEquals(KcalDisplay.EATEN, state.get().kcalDisplay)
        state.setDynamicColor(true)
        state.setKcalDisplay(KcalDisplay.LEFT)
        assertTrue(state.get().dynamicColor)
        assertEquals(KcalDisplay.LEFT, state.get().kcalDisplay)
        assertEquals(KcalDisplay.EATEN, KcalDisplay.fromDb("something else")) // an unknown value: the default
    }

    @Test
    fun theGoalCardShowsAfterTheFirstEntryUntilAnswered() {
        assertFalse(state.hasAnyEntry())
        assertFalse(state.shouldPromptGoal(hasGoal = false)) // first-log card instead
        val logged = quickAdd()
        assertTrue(state.hasAnyEntry())
        assertTrue(state.shouldPromptGoal(hasGoal = false))
        assertFalse(state.shouldPromptGoal(hasGoal = true))
        state.markGoalPrompted() // Skip or Save
        assertFalse(state.shouldPromptGoal(hasGoal = false))
        core.diary.undo(logged.batchId)
        assertFalse(state.hasAnyEntry()) // deleted entries do not count
    }

    @Test
    fun theOffPhoneCopyIsOfferedOnceAfterTheThirdDayWithEntries() {
        quickAdd(LocalDate(2026, 11, 30))
        quickAdd(LocalDate(2026, 11, 30))
        quickAdd(LocalDate(2026, 12, 1))
        assertEquals(2, state.daysWithEntries())
        assertFalse(state.shouldOfferOffsiteCopy())
        quickAdd()
        assertTrue(state.shouldOfferOffsiteCopy())
        state.markOffsiteOffered()
        assertFalse(state.shouldOfferOffsiteCopy())
    }

    @Test
    fun weekStripDotsComeFromDaysWithEntries() {
        quickAdd(LocalDate(2026, 11, 28))
        quickAdd(LocalDate(2026, 12, 1))
        quickAdd()
        clock.advance(1.days)
        assertEquals(
            listOf(LocalDate(2026, 12, 1), today),
            state.datesWithEntries(LocalDate(2026, 11, 30), LocalDate(2026, 12, 6)),
        )
    }

    @Test
    fun theWeighedSwitchIsRememberedPerFood() {
        val prefs = core.weighPreferences
        assertNull(prefs.get(Fixtures.RICE_RAW))
        prefs.remember(Fixtures.RICE_RAW, WeighedAs.COOKED)
        prefs.remember(Fixtures.BUCKWHEAT_DRY, WeighedAs.RAW)
        assertEquals(WeighedAs.COOKED, prefs.get(Fixtures.RICE_RAW))
        prefs.remember(Fixtures.RICE_RAW, WeighedAs.RAW)
        assertEquals(WeighedAs.RAW, prefs.get(Fixtures.RICE_RAW))
        assertEquals(WeighedAs.RAW, prefs.get(Fixtures.BUCKWHEAT_DRY))
    }
}
