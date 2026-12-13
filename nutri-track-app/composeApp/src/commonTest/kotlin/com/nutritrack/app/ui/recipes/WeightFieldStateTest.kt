package com.nutritrack.app.ui.recipes

import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.Units
import kotlin.math.roundToLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** A weight typed in grams or ounces: changing the unit shows the same weight and does not change it. */
class WeightFieldStateTest {
    /** As the app writes a field: grams with one decimal, ounces with two, no trailing zeros. */
    private fun shown(grams: Double?, unit: DisplayUnit): String {
        if (grams == null) return ""
        val scale = if (unit == DisplayUnit.OZ) 100 else 10
        val value = (Units.fromGrams(grams, unit) * scale).roundToLong()
        val whole = value / scale
        val fraction = (value % scale).toString().padStart(if (scale == 100) 2 else 1, '0').trimEnd('0')
        return if (fraction.isEmpty()) "$whole" else "$whole.$fraction"
    }

    private fun field(grams: Double?, unit: DisplayUnit = DisplayUnit.G) = WeightFieldState(grams, unit, ::shown)

    @Test
    fun theOtherUnitShowsTheSameWeight() {
        val field = field(300.0)
        field.changeUnit(DisplayUnit.OZ)
        assertEquals(DisplayUnit.OZ, field.unit)
        assertEquals("10.58", field.amount.text)
    }

    @Test
    fun thereAndBackIsTheSameWeightNotTheRoundedOne() {
        val field = field(300.0)
        field.changeUnit(DisplayUnit.OZ)
        // 10.58 oz is 299.94 g: what is on the screen is rounded, the weight is not.
        assertEquals(300.0, field.grams)
        field.changeUnit(DisplayUnit.G)
        assertEquals("300", field.amount.text)
        assertEquals(300.0, field.grams)
    }

    @Test
    fun aTypedNumberIsReadInTheShownUnit() {
        val field = field(null)
        assertNull(field.grams)
        field.amount.updateText("1240")
        assertEquals(1240.0, field.grams)
        field.changeUnit(DisplayUnit.OZ)
        assertEquals("43.74", field.amount.text)
        assertEquals(1240.0, field.grams)
        // Edited after the change: now it is what was typed, in ounces.
        field.amount.updateText("40")
        assertEquals(40 * Units.GRAMS_PER_OUNCE, assertNotNull(field.grams), 1e-9)
    }

    @Test
    fun theFirstValueIsExactUntilItIsEdited() {
        // A stored weight with more digits than the field shows.
        val field = field(1133.98)
        assertEquals("1134", field.amount.text)
        assertEquals(1133.98, field.grams)
        field.amount.updateText("1135")
        assertEquals(1135.0, field.grams)
    }

    @Test
    fun anEmptyFieldStaysEmptyInTheOtherUnit() {
        val field = field(null)
        field.changeUnit(DisplayUnit.OZ)
        assertEquals("", field.amount.text)
        assertNull(field.grams)
        field.changeUnit(DisplayUnit.OZ)
        assertEquals(DisplayUnit.OZ, field.unit)
    }
}
