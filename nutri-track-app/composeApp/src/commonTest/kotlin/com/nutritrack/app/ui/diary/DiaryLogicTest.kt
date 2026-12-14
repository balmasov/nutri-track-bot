package com.nutritrack.app.ui.diary

import com.nutritrack.app.ui.addfood.AmountTarget
import com.nutritrack.app.ui.addfood.ResultGroups
import com.nutritrack.app.ui.addfood.target
import com.nutritrack.shared.diary.model.RepeatCandidate
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.food.product.ProductRef
import com.nutritrack.shared.food.search.FoodSearchResult
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DiaryLogicTest {
    @Test
    fun epochDaysRoundTrip() {
        assertEquals(0, LocalDate(1970, 1, 1).epochDay())
        val day = LocalDate(2026, 12, 5)
        assertEquals(day, epochDayToDate(day.epochDay().toLong()))
        assertEquals(LocalDate(1969, 12, 31), epochDayToDate(-1))
    }

    @Test
    fun theDiaryFollowsTodayAcrossMidnightUnlessAnotherDayIsPicked() {
        val dec2 = LocalDate(2026, 12, 2)
        val dec3 = LocalDate(2026, 12, 3)
        val nov30 = LocalDate(2026, 11, 30)
        // At start the diary follows today.
        var selection = DiaryDay.FOLLOW_TODAY
        assertEquals(null, DiaryDay.shown(selection, null)) // today not known yet
        assertEquals(dec2, DiaryDay.shown(selection, dec2))
        // Midnight: the new today is shown.
        selection = DiaryDay.afterTodayChanged(selection, dec2, dec3)
        assertEquals(dec3, DiaryDay.shown(selection, dec3))

        // The user looks at another day: it stays after midnight.
        selection = DiaryDay.select(nov30, today = dec2)
        selection = DiaryDay.afterTodayChanged(selection, dec2, dec3)
        assertEquals(nov30, DiaryDay.shown(selection, dec3))

        // Going back to today (arrows, week strip, calendar) follows today again.
        selection = DiaryDay.select(dec2, today = dec2)
        assertEquals(DiaryDay.FOLLOW_TODAY, selection)
        assertEquals(dec3, DiaryDay.shown(DiaryDay.afterTodayChanged(selection, dec2, dec3), dec3))
    }

    @Test
    fun aDayPickedBeforeItWasTodayFollowsTodayOnceItIs() {
        val dec2 = LocalDate(2026, 12, 2)
        val dec3 = LocalDate(2026, 12, 3)
        val dec4 = LocalDate(2026, 12, 4)
        // Before today was known, or tomorrow picked: a pinned date.
        var selection = DiaryDay.select(dec3, today = dec2)
        selection = DiaryDay.afterTodayChanged(selection, dec2, dec3) // was not looking at today: stays
        assertEquals(dec3, DiaryDay.shown(selection, dec3))
        selection = DiaryDay.afterTodayChanged(selection, dec3, dec4) // was looking at today: moves on
        assertEquals(dec4, DiaryDay.shown(selection, dec4))
    }

    @Test
    fun aTimeZoneChangeBackwardsMovesTodayToo() {
        val dec2 = LocalDate(2026, 12, 2)
        val dec3 = LocalDate(2026, 12, 3)
        // Moscow → New York in the morning: today goes back a day; a user on today follows it.
        assertEquals(dec2, DiaryDay.shown(DiaryDay.afterTodayChanged(DiaryDay.FOLLOW_TODAY, dec3, dec2), dec2))
        val pinned = DiaryDay.select(dec3, today = null)
        assertEquals(dec2, DiaryDay.shown(DiaryDay.afterTodayChanged(pinned, dec3, dec2), dec2))
        // Nothing changes while today is the same or unknown.
        assertEquals(pinned, DiaryDay.afterTodayChanged(pinned, dec3, dec3))
        assertEquals(pinned, DiaryDay.afterTodayChanged(pinned, null, dec2))
    }

    @Test
    fun searchResultsAreGroupedOwnThenFoodsThenBranded() {
        fun result(id: Long, type: FoodSearchResult.Type, source: FoodSource) =
            FoodSearchResult(type, id, "f$id", null, PrepState.UNKNOWN, "g", source, null)
        val groups = ResultGroups.of(
            listOf(
                result(1, FoodSearchResult.Type.REFERENCE_FOOD, FoodSource.FDC_BRANDED),
                result(2, FoodSearchResult.Type.USER_RECIPE, FoodSource.USER),
                result(3, FoodSearchResult.Type.REFERENCE_FOOD, FoodSource.FDC_SR_LEGACY),
                result(4, FoodSearchResult.Type.USER_FOOD, FoodSource.USER),
            ),
        )
        assertEquals(listOf(2L, 4L), groups.own.map { it.id })
        assertEquals(listOf(3L), groups.foods.map { it.id })
        assertEquals(listOf(1L), groups.branded.map { it.id })
        assertTrue(ResultGroups.of(emptyList()).isEmpty)
        assertEquals(AmountTarget.Recipe(2, "f2"), groups.own[0].target())
        assertEquals(AmountTarget.Food(ProductRef.food(3), "f3"), groups.foods[0].target())
    }

    @Test
    fun recentRowsOpenTheirFoodProductOrRecipe() {
        val food = RepeatCandidate(1, foodId = 7, recipeId = null, description = "Banana", grams = 120.0, count = 1)
        assertEquals(AmountTarget.Food(ProductRef.food(7), "Banana"), food.target())
        val off = food.copy(foodId = null, offCode = "41143051603")
        assertEquals(AmountTarget.Food(ProductRef.off("41143051603"), "Banana"), off.target())
        val recipe = food.copy(foodId = null, recipeId = 3)
        assertEquals(AmountTarget.Recipe(3, "Banana"), recipe.target())
    }
}
