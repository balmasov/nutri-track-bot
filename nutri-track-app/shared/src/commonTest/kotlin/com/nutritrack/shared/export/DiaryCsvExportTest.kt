package com.nutritrack.shared.export

import com.nutritrack.shared.diary.input.ParsedInput
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.export.DiaryCsvExport.Companion.number
import com.nutritrack.shared.food.product.ProductRef
import com.nutritrack.shared.food.rawcooked.WeighedAs
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.testCore
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/** Export CSV (U19): the bot's diary table format, unknown values empty, only the chosen days. */
class DiaryCsvExportTest {
    // 12:00 in New York on Wed, Dec 2 2026
    private val clock = MutableClock(Instant.parse("2026-12-02T17:00:00Z"))
    private val core = testCore(clock).also(Fixtures::seed)
    private val dec1 = LocalDate(2026, 12, 1)
    private val dec2 = LocalDate(2026, 12, 2)
    private val dec3 = LocalDate(2026, 12, 3)

    private fun lines(file: DiaryCsvExport.File): List<String> {
        val text = file.bytes.decodeToString()
        assertTrue(text.startsWith("﻿"), "UTF-8 with a BOM, for Excel")
        assertTrue(text.endsWith("\r\n"))
        return text.removePrefix("﻿").removeSuffix("\r\n").split("\r\n")
    }

    @Test
    fun theEntriesOfTheRangeInTheBotsFormat() {
        val food = core.diary.logFood(Fixtures.BUCKWHEAT_COOKED, 210.0, Meal.LUNCH, dec2).entries.single()
        val quick = core.diary.logQuickAdd(ParsedInput.QuickAdd(350.0, 20.0, null, null), Meal.SNACK, dec2).entries.single()
        core.diary.logQuickAdd(ParsedInput.QuickAdd(100.0, null, null, null), Meal.SNACK, dec3) // outside the range

        assertEquals(2, core.csvExport.count(dec1, dec2))
        assertEquals(dec2, core.csvExport.firstDay())
        val file = core.csvExport.export(dec1, dec2, "Быстрое добавление")
        assertEquals("nutritrack-diary-2026-12-01-to-2026-12-02.csv", file.name)
        assertEquals(2, file.rows)
        val lines = lines(file)
        assertEquals(
            "date,time,meal,item,type,grams,servings,kcal,protein_g,fat_g,carbs_g,source,food_id,off_code,recipe_id," +
                "recipe_version,entry_id,weighed_as,other_state_grams,yield_factor,yield_source,ml",
            lines[0],
        )
        // The name has commas, so it is quoted; the time is in the diary's zone.
        assertEquals(
            "2026-12-02,12:00,lunch,\"Buckwheat groats, roasted, cooked\",food,210,," +
                "${number(food.kcal)},${number(food.protein)},${number(food.fat)},${number(food.carbs)}," +
                "fdc_sr_legacy,${Fixtures.BUCKWHEAT_COOKED},,,,${food.id},,,,,",
            lines[1],
        )
        // Unknown fat and carbs stay empty, never 0.
        assertEquals("2026-12-02,12:00,snack,Быстрое добавление,quick_add,,,350,20,,,user,,,,,${quick.id},,,,,", lines[2])
    }

    @Test
    fun aFoodLoggedByItsCookedWeightSaysSo() {
        val e = core.diary.logWeighed(assertNotNull(core.diary.weighed(Fixtures.RICE_COOKED, 196.0, WeighedAs.COOKED)), Meal.LUNCH, dec2)
            .entries.single()
        val line = lines(core.csvExport.export(dec2, dec2, "Quick add"))[1]
        assertTrue(line.startsWith("2026-12-02,12:00,lunch,\"Rice, white, long-grain, regular, enriched, cooked\",food,196,,255.5,"), line)
        assertTrue(line.endsWith(",${e.id},cooked,70,2.8,reference,"), line)
    }

    @Test
    fun aVolumeIsInMillilitresNotInGrams() {
        // Cola is measured by volume (per 100 ml): 330 ml is no weight, so "grams" and "ounces" stay empty.
        core.profiles.setDisplayUnit(DisplayUnit.OZ)
        val cola = assertNotNull(core.catalog.find(ProductRef.food(Fixtures.COLA)))
        val e = core.diary.logProduct(cola, 330.0, null, Meal.LUNCH, dec2).entries.single()
        val line = lines(core.csvExport.export(dec2, dec2, "Quick add"))[1]
        assertTrue(line.startsWith("2026-12-02,12:00,lunch,Coca-Cola Cola,food,,,,138.6,"), line)
        assertTrue(line.endsWith(",${e.id},,,,,330"), line)
    }

    @Test
    fun ouncesGetTheirOwnColumnAndAnEmptyRangeIsTheHeaderOnly() {
        core.profiles.setDisplayUnit(DisplayUnit.OZ)
        core.diary.logFood(Fixtures.BUCKWHEAT_COOKED, 283.495, Meal.LUNCH, dec2)
        val lines = lines(core.csvExport.export(dec2, dec2, "Quick add"))
        assertTrue(lines[0].startsWith("date,time,meal,item,type,grams,ounces,servings,"))
        assertTrue(lines[1].contains(",food,283.5,10,,"), lines[1])

        assertEquals(null, testCore(clock).csvExport.firstDay()) // an empty diary
        val empty = core.csvExport.export(dec3, dec3, "Quick add")
        assertEquals("nutritrack-diary-2026-12-03.csv", empty.name)
        assertEquals(0, empty.rows)
        assertEquals(1, lines(empty).size)
    }

    @Test
    fun numbersAndCellsAreWrittenForSpreadsheets() {
        assertEquals("", number(null))
        assertEquals("0", number(0.0))
        assertEquals("193.24", number(193.2368))
        assertEquals("7.1", number(7.098))
        assertEquals("-1.5", number(-1.5))
        assertEquals("1234567", number(1_234_567.0))
        assertEquals("plain", DiaryCsvExport.escape("plain"))
        assertEquals("\"say \"\"hi\"\", ok\"", DiaryCsvExport.escape("say \"hi\", ok"))
        assertFailsWith<IllegalArgumentException> { core.csvExport.export(dec3, dec1, "Quick add") }
    }
}
