package com.nutritrack.app.ui.format

import kotlin.test.Test
import kotlin.test.assertEquals

/** Household portion names of USDA generic foods in the UI language: the measure word only, numbers unchanged. */
class PortionNamesTest {
    private val en = FormatConventions.EN
    private val ru = FormatConventions.RU

    @Test
    fun englishShowsTheNameAsUsdaWritesIt() {
        for (name in listOf("1 cup", "2 tbsp", "1 cup, cooked", "1 tablespoon", "0.5 tsp", "1 fl oz")) {
            assertEquals(name, en.portionName(name))
        }
    }

    @Test
    fun russianTranslatesTheMeasureWordAfterTheNumber() {
        assertEquals("1 чашка", ru.portionName("1 cup"))
        assertEquals("1 чашка, cooked", ru.portionName("1 cup, cooked"))
        assertEquals("1 ст.${NBSP}л.", ru.portionName("1 tbsp"))
        assertEquals("1 ст.${NBSP}л.", ru.portionName("1 tablespoon"))
        assertEquals("3 ст.${NBSP}л.", ru.portionName("3 Tablespoons"))
        assertEquals("1 ч.${NBSP}л.", ru.portionName("1 tsp"))
        assertEquals("2 ч.${NBSP}л.", ru.portionName("2 teaspoons"))
        assertEquals("1 чашка (8 fl oz)", ru.portionName("1 cup (8 fl oz)"))
        assertEquals("1 чашка(not packed) not packed", ru.portionName("1 cup(not packed) not packed"))
    }

    @Test
    fun theNumberStaysAndTheWordAgreesWithIt() {
        assertEquals("0.5 чашки", ru.portionName("0.5 cup"))
        assertEquals("1/4 чашки", ru.portionName("1/4 cup"))
        assertEquals("1-1/3 чашки", ru.portionName("1-1/3 cup"))
        assertEquals("2 чашки", ru.portionName("2 cups"))
        assertEquals("5 чашек", ru.portionName("5 cups"))
        assertEquals("11 чашек", ru.portionName("11 cups"))
        assertEquals("21 чашка", ru.portionName("21 cups"))
        assertEquals("0 чашек", ru.portionName("0 cup"))
    }

    @Test
    fun otherWordsAndWordsWithoutANumberStay() {
        assertEquals("1 oz", ru.portionName("1 oz"))
        assertEquals("1 fl oz", ru.portionName("1 fl oz"))
        assertEquals("1 medium", ru.portionName("1 medium"))
        assertEquals("1 cupcake", ru.portionName("1 cupcake"))
        assertEquals("1 Keurig cup", ru.portionName("1 Keurig cup"))
        assertEquals("1 package 3 oz, yields 2 чашки", ru.portionName("1 package 3 oz, yields 2 cups"))
    }
}
