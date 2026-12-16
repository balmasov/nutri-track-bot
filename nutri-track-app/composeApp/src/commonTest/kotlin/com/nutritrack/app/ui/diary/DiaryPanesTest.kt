package com.nutritrack.app.ui.diary

import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.unit.dp
import com.nutritrack.shared.diary.model.Meal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Diary on a tablet: Add food beside the day from Material's expanded width (UX foundation 2.1, 2.2). */
class DiaryPanesTest {
    @Test
    fun twoPanesFromTheExpandedWidth() {
        assertFalse(DiaryPanes.twoPane(411.dp)) // a phone
        assertFalse(DiaryPanes.twoPane(839.dp)) // a phone in landscape, a small tablet in portrait
        assertTrue(DiaryPanes.twoPane(840.dp))
        assertTrue(DiaryPanes.twoPane(1280.dp)) // a tablet in landscape
    }

    @Test
    fun aMealsPlusOpensItAfreshAndDoneGoesBackToTheMealForNow() {
        val pane = AddFoodPaneState(meal = null, quick = false, run = 0)
        pane.open(Meal.LUNCH, quick = false)
        assertEquals("LUNCH", pane.meal)
        assertEquals(1, pane.run)

        pane.open(Meal.LUNCH, quick = true) // the first-log card's "Just the calories": a new start, with quick add
        assertTrue(pane.quick)
        assertEquals(2, pane.run)

        pane.done()
        assertNull(pane.meal)
        assertFalse(pane.quick)
        assertEquals(3, pane.run)
    }

    @Test
    fun thePaneIsKeptAcrossARotationOrAResize() {
        val pane = AddFoodPaneState(meal = null, quick = false, run = 0).apply { open(Meal.DINNER, quick = false) }
        val saved = with(AddFoodPaneSaver) { SaverScope { true }.save(pane) }
        val restored = AddFoodPaneSaver.restore(assertNotNull(saved))!!
        assertEquals("DINNER", restored.meal)
        assertEquals(1, restored.run)
        assertFalse(restored.quick)
    }
}
