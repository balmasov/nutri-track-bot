package com.nutritrack.shared.recipe

import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.support.assertClose
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WeightInputTest {
    @Test
    fun gramsWithAndWithoutUnit() {
        assertEquals(1830.0, WeightInput.grams("1830", DisplayUnit.G))
        assertEquals(1830.0, WeightInput.grams("1830 g", DisplayUnit.G))
        assertEquals(1830.0, WeightInput.grams("1 830 г", DisplayUnit.G))
        assertEquals(1830.5, WeightInput.grams("1830,5гр", DisplayUnit.G))
        assertEquals(1800.0, WeightInput.grams("1.8 kg", DisplayUnit.G))
        assertEquals(1800.0, WeightInput.grams("1,8 кг", DisplayUnit.G))
    }

    @Test
    fun ouncesPoundsAndTheDisplayUnit() {
        assertClose(283.495, WeightInput.grams("10 oz", DisplayUnit.G))
        assertClose(283.495, WeightInput.grams("10", DisplayUnit.OZ))
        assertEquals(10.0, WeightInput.grams("10 g", DisplayUnit.OZ))
        assertClose(907.18474, WeightInput.grams("2 lb", DisplayUnit.G))
    }

    @Test
    fun notAWeight() {
        for (text in listOf("abc", "0", "rice 200", null)) assertNull(WeightInput.grams(text, DisplayUnit.G), "$text")
    }

    @Test
    fun namedCookware() {
        assertEquals(WeightInput.Named("Big pot", 1250.0), WeightInput.named("Big pot 1250 g", DisplayUnit.G))
        assertEquals(WeightInput.Named("Большая кастрюля", 1250.0), WeightInput.named("Большая кастрюля 1 250", DisplayUnit.G))
        assertClose(1133.98, WeightInput.named("Skillet - 2.5 lb", DisplayUnit.G)?.grams, 0.01)
        assertNull(WeightInput.named("Big pot", DisplayUnit.G))
        assertNull(WeightInput.named("1250", DisplayUnit.G))
    }
}
