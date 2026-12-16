package com.nutritrack.app.ui.addfood

import com.nutritrack.shared.diary.input.ParsedInput
import com.nutritrack.shared.food.rawcooked.WeighedAs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TypedShortcutTest {
    @Test
    fun aTypedWeightSearchesTheNameAndKeepsTheAmount() {
        assertEquals(TypedShortcut.WithAmount("oatmeal", 60.0, 60.0, ounces = false), TypedShortcut.of("oatmeal 60g"))
        assertEquals(TypedShortcut.WithAmount("oatmeal", 60.0, 60.0, ounces = false), TypedShortcut.of(" oatmeal 60 g "))
        assertEquals(TypedShortcut.WithAmount("овсянка", 60.0, 60.0, ounces = false), TypedShortcut.of("овсянка 60 г"))
        assertEquals(TypedShortcut.WithAmount("rice", 150.0, 150.0, ounces = false), TypedShortcut.of("150 g rice"))
        assertEquals(TypedShortcut.WithAmount("рис", 80.5, 80.5, ounces = false), TypedShortcut.of("рис 80,5 гр"))
    }

    @Test
    fun ouncesBecomeGrams() {
        val shortcut = TypedShortcut.of("chicken breast 5 oz") as TypedShortcut.WithAmount
        assertEquals("chicken breast", shortcut.searchText)
        assertEquals(141.7475, shortcut.grams, 1e-9)
        assertEquals(true, shortcut.ounces)
    }

    @Test
    fun aBareNumberACountOrAVolumeIsSearchedAsTyped() {
        for (text in listOf("oatmeal 60", "молоко 3,2", "2 eggs", "banana 1", "milk 250 ml", "juice 8 fl oz", "oatmeal", "7up")) {
            assertEquals(TypedShortcut.Search(text), TypedShortcut.of(text), text)
        }
    }

    @Test
    fun aTypedStateOpensTheSwitchOnIt() {
        val cooked = TypedShortcut.of("rice 200g cooked") as TypedShortcut.WithAmount
        assertEquals(200.0, cooked.grams)
        assertEquals(WeighedAs.COOKED, cooked.weighed)
        assertEquals("rice cooked", cooked.searchText) // the state word stays: "сухое молоко" is a food
        val dry = TypedShortcut.of("рис 70 г сухого") as TypedShortcut.WithAmount
        assertEquals(70.0, dry.grams)
        assertEquals(WeighedAs.RAW, dry.weighed)
        val arrow = TypedShortcut.of("70 g dry rice → cooked") as TypedShortcut.WithAmount
        assertEquals(70.0, arrow.grams)
        assertEquals(WeighedAs.RAW, arrow.weighed)
        assertEquals(null, (TypedShortcut.of("oatmeal 60g") as TypedShortcut.WithAmount).weighed)
    }

    @Test
    fun aStateWithoutAWeightUnitMakesNoAmount() {
        for (text in listOf("rice 200 cooked", "рис 200 варёный в сухой", "rice cooked")) {
            assertEquals(TypedShortcut.Search(text), TypedShortcut.of(text), text)
        }
    }

    @Test
    fun aPlusMakesAQuickAddAndNoSearch() {
        val shortcut = TypedShortcut.of("+350 p20")
        assertEquals(TypedShortcut.QuickAdd(ParsedInput.QuickAdd(350.0, 20.0, null, null)), shortcut)
        assertNull(shortcut.searchText)
        assertEquals(TypedShortcut.QuickAdd(ParsedInput.QuickAdd(500.0, 30.0, 10.0, 40.0)), TypedShortcut.of("+500 б30 ж10 у40"))
    }
}
