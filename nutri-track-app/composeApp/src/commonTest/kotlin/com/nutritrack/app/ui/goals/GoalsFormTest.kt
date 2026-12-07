package com.nutritrack.app.ui.goals

import com.nutritrack.app.ui.goals.GoalsForm.Field
import com.nutritrack.shared.goals.DailyGoals
import com.nutritrack.shared.goals.MacroUnit
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GoalsFormTest {
    private fun close(expected: Double, actual: Double?) =
        assertTrue(actual != null && abs(expected - actual) < 1e-6, "expected $expected, was $actual")

    @Test
    fun anEmptyFormSavesNoGoal() {
        val form = GoalsForm.of(null)
        assertEquals(MacroUnit.GRAMS, form.unit)
        assertTrue(form.canSave)
        assertTrue(form.goals.isEmpty)
        assertNull(form.addsUpToKcal)
        assertNull(form.percentTotal)
    }

    @Test
    fun aStoredGoalFillsTheFieldsAsTyped() {
        val form = GoalsForm.of(DailyGoals.percent(2000.0, 30.0, 30.0, 40.0))
        assertEquals(GoalsForm(2000.0, MacroUnit.PERCENT, 30.0, 30.0, 40.0), form)
        assertEquals(DailyGoals.percent(2000.0, 30.0, 30.0, 40.0), form.goals)
    }

    @Test
    fun gramsShowPercentAndWhatTheyAddUpTo() {
        val form = GoalsForm(2000.0, MacroUnit.GRAMS, 140.0, 70.0, 200.0)
        close(1990.0, form.addsUpToKcal) // information, not an error
        close(28.0, form.derived(Field.PROTEIN))
        close(31.5, form.derived(Field.FAT))
        close(40.0, form.derived(Field.CARBS))
        assertNull(form.derived(Field.KCAL))
        assertNull(form.percentTotal)
        assertTrue(form.canSave)
    }

    @Test
    fun percentShowsGramsOnlyWithAKcalGoal() {
        val form = GoalsForm(2000.0, MacroUnit.PERCENT, 30.0, null, 40.0)
        close(150.0, form.derived(Field.PROTEIN))
        assertNull(form.derived(Field.FAT))
        close(70.0, form.percentTotal)
        val noKcal = form.copy(kcal = null)
        assertNull(noKcal.derived(Field.PROTEIN))
        assertNull(noKcal.addsUpToKcal)
    }

    @Test
    fun onlyTyposBlockSaving() {
        assertEquals(setOf(Field.KCAL), GoalsForm(0.0, MacroUnit.GRAMS, null, null, null).outOfRange)
        assertEquals(setOf(Field.KCAL), GoalsForm(25_000.0, MacroUnit.GRAMS, null, null, null).outOfRange)
        assertEquals(setOf(Field.FAT), GoalsForm(2000.0, MacroUnit.PERCENT, 30.0, 130.0, null).outOfRange)
        assertEquals(setOf(Field.CARBS), GoalsForm(null, MacroUnit.GRAMS, null, null, 2500.0).outOfRange)
        assertFalse(GoalsForm(null, MacroUnit.GRAMS, null, 130.0, null).copy(unit = MacroUnit.PERCENT).canSave)
        assertTrue(GoalsForm(900.0, MacroUnit.GRAMS, 130.0, null, null).canSave) // no minimum warning
        assertFalse(GoalsForm(2000.0, MacroUnit.GRAMS, null, null, null, typedError = true).canSave)
        assertNull(GoalsForm(25_000.0, MacroUnit.GRAMS, 100.0, null, null).addsUpToKcal)
    }

    @Test
    fun switchingConvertsAndRoundsToWholeNumbers() {
        val percent = GoalsForm(2000.0, MacroUnit.GRAMS, 140.0, 70.0, 200.0).switchTo(MacroUnit.PERCENT)
        assertEquals(GoalsForm(2000.0, MacroUnit.PERCENT, 28.0, 32.0, 40.0), percent)
        val grams = percent.switchTo(MacroUnit.GRAMS)
        assertEquals(GoalsForm(2000.0, MacroUnit.GRAMS, 140.0, 71.0, 200.0), grams)
        assertEquals(grams, grams.switchTo(MacroUnit.GRAMS))
    }

    @Test
    fun switchingWithoutKcalBlanksPercentInsteadOfChangingItsMeaning() {
        val form = GoalsForm(null, MacroUnit.PERCENT, 30.0, null, null)
        assertTrue(form.losesValuesOn(MacroUnit.GRAMS))
        assertFalse(form.losesValuesOn(MacroUnit.PERCENT))
        assertEquals(GoalsForm(null, MacroUnit.GRAMS, null, null, null), form.switchTo(MacroUnit.GRAMS))
        // Grams without kcal still convert (share of the macro energy).
        val grams = GoalsForm(null, MacroUnit.GRAMS, 100.0, null, 100.0)
        assertFalse(grams.losesValuesOn(MacroUnit.PERCENT))
        assertEquals(GoalsForm(null, MacroUnit.PERCENT, 50.0, null, 50.0), grams.switchTo(MacroUnit.PERCENT))
    }
}
