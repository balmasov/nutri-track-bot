package com.nutritrack.app.ui.components

import com.nutritrack.app.ui.format.wholeQuantityOrNull
import com.nutritrack.shared.diary.model.DisplayUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ComponentLogicTest {
    @Test
    fun underTheGoalTheMarkIsAtTheEnd() {
        val geometry = goalBarGeometry(1450.0, 2000.0)
        assertEquals(0.725f, geometry.fill, 0.0001f)
        assertEquals(1f, geometry.mark)
        assertFalse(geometry.over)
    }

    @Test
    fun exactlyAtTheGoalTheBarMeetsTheMark() {
        assertEquals(GoalBarGeometry(fill = 1f, mark = 1f, over = false), goalBarGeometry(2000.0, 2000.0))
    }

    @Test
    fun overTheGoalTheScaleChangesAndTheMarkMovesLeft() {
        val geometry = goalBarGeometry(2500.0, 2000.0)
        assertEquals(0.8f, geometry.mark, 0.0001f)
        assertEquals(geometry.mark, geometry.fill)
        assertTrue(geometry.over)
    }

    @Test
    fun farOverTheGoalThePartUpToTheGoalStaysVisible() {
        assertEquals(0.25f, goalBarGeometry(20_000.0, 2000.0).mark)
    }

    @Test
    fun unknownOrNegativeValuesAndMissingGoalsDrawAnEmptyBar() {
        val empty = GoalBarGeometry(fill = 0f, mark = 1f, over = false)
        assertEquals(empty, goalBarGeometry(null, 2000.0))
        assertEquals(empty, goalBarGeometry(-5.0, 2000.0))
        assertEquals(empty, goalBarGeometry(Double.NaN, 2000.0))
        assertEquals(empty, goalBarGeometry(500.0, 0.0))
    }

    @Test
    fun amountFieldKeepsOnlyANumberAndReportsItInGrams() {
        val state = AmountFieldState()
        assertNull(state.amount)
        assertFalse(state.isError)

        state.updateText("12,5 g")
        assertEquals("12,5", state.text)
        assertEquals(12.5, state.amount)
        assertEquals(12.5, state.grams(DisplayUnit.G))

        state.updateText("2")
        assertEquals(56.699, state.grams(DisplayUnit.OZ) ?: 0.0, 0.0001)

        state.updateText(",")
        assertTrue(state.isError)
        assertNull(state.grams(DisplayUnit.G))
    }

    @Test
    fun aNumberShownWithoutAFractionUsesItsPluralForm() {
        assertEquals(1, wholeQuantityOrNull(1.0, 1))
        assertEquals(140, wholeQuantityOrNull(140.0, 1))
        assertEquals(0, wholeQuantityOrNull(0.0, 1))
        // 0.96 is shown as "1", 20.99 as "21"
        assertEquals(1, wholeQuantityOrNull(0.96, 1))
        assertEquals(21, wholeQuantityOrNull(20.99, 1))
    }

    @Test
    fun aNumberShownWithAFractionUsesTheFractionForm() {
        assertNull(wholeQuantityOrNull(1.5, 1))
        assertNull(wholeQuantityOrNull(0.5, 1))
        assertNull(wholeQuantityOrNull(5.29, 2))
        assertNull(wholeQuantityOrNull(-1.0, 1))
    }
}
