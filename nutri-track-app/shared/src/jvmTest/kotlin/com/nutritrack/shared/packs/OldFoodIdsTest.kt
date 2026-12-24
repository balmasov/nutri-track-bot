package com.nutritrack.shared.packs

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.Diagnostics
import com.nutritrack.shared.data.DriverFactory
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.db.Sync_row
import com.nutritrack.shared.diary.input.ParsedInput
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.model.FoodItem
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.food.product.ProductRef
import com.nutritrack.shared.food.rawcooked.WeighedAs
import com.nutritrack.shared.recipe.RecipeService
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.TestFoods
import com.nutritrack.shared.support.inMemoryDriver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import java.io.File
import java.nio.file.Files
import java.util.zip.GZIPInputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * A phone whose foods came from a database that numbered them differently (before the server gave a food the same
 * id everywhere): a pack moves them to its ids, silently, and nothing the user made is lost or changed.
 *
 * The phone's foods are those of [Fixtures.seed] under their small ids; the pack has the same foods (the same
 * `source` and `source_ref`) under [NEW] + that id.
 */
class OldFoodIdsTest {
    private val folder: File = Files.createTempDirectory("nutritrack-packs").toFile()
    private val work: File = Files.createTempDirectory("nutritrack-fixtures").toFile()
    private val clock = MutableClock(Instant.parse("2026-12-02T17:00:00Z"))
    private val today = LocalDate(2026, 12, 2)
    private val yesterday = LocalDate(2026, 12, 1)
    private val driver: SqlDriver = inMemoryDriver()
    private val notes = mutableListOf<String>()
    private val storage = PackStorage(PackFiles(folder.absolutePath), DriverFactory()::openPack)
    private val core = NutriCore(
        createDatabase(driver), null, clock, { TimeZone.UTC }, packStorage = storage, diagnostics = Diagnostics { notes += it },
    )
    private val q get() = core.database.foodQueries

    @AfterTest
    fun cleanUp() {
        folder.deleteRecursively()
        work.deleteRecursively()
    }

    // --- the phone -----------------------------------------------------------------------------------------------

    /**
     * Every kind of thing that points at a food, on foods under old ids: the twelve basic foods the pack has, one
     * basic food it does not have (water) and a packaged product, which is not a basic food at all.
     */
    private fun usedPhone() {
        Fixtures.seed(core)
        core.referenceData.transaction { portion(Fixtures.RICE_COOKED, "1 cup", 158.0, isDefault = true, seq = 1) }
        core.serverFoods.storeStub(com.nutritrack.shared.support.FakeServer.food(OLD_STUB, "Lentils, raw", 352.0, sourceRef = "14"))

        val diary = core.diary
        diary.logFood(Fixtures.RICE_COOKED, 180.0, Meal.LUNCH, yesterday)
        diary.logWeighed(assertNotNull(diary.weighed(Fixtures.BUCKWHEAT_DRY, 70.0, WeighedAs.RAW)), Meal.DINNER, yesterday)
        diary.logQuickAdd(ParsedInput.QuickAdd(350.0, 20.0, null, null), Meal.SNACK, yesterday)
        diary.logFood(Fixtures.BANANA_FOUNDATION, 118.0, Meal.BREAKFAST)
        diary.logFood(Fixtures.GRANOLA, 51.0, Meal.BREAKFAST)
        diary.logFood(Fixtures.WATER, 250.0, Meal.LUNCH)
        diary.logFood(OLD_STUB, 60.0, Meal.DINNER)
        diary.delete(diary.logFood(Fixtures.BANANA_SR, 120.0, Meal.SNACK).entries.single().id)
        diary.saveMeal(yesterday, Meal.LUNCH, "Rice lunch")
        core.templates.saveDay(yesterday, "A usual day", null)

        val recipes = core.recipes
        recipes.start("Buckwheat with chicken")
        recipes.addIngredient(Fixtures.BUCKWHEAT_DRY, 200.0)
        recipes.addIngredient(Fixtures.CHICKEN_RAW, 400.0)
        recipes.finishIngredients()
        recipes.chooseCookware(recipes.addCookware("Big pot", 1250.0))
        recipes.log(RecipeService.cooked(assertNotNull(recipes.finishCooking(2850.0)), 300.0), Meal.DINNER)
        recipes.start("Rice")
        recipes.addIngredient(Fixtures.RICE_RAW, 100.0)
        recipes.finishIngredients()
        recipes.finishCooking(290.0) // a measured yield of rice
        recipes.start("Soup") // unfinished
        recipes.addIngredient(Fixtures.SALMON_RAW, 300.0)
        core.yields.target(Fixtures.BUCKWHEAT_DRY)?.let { core.yields.saveManual(it, 2.5) }
        core.weighPreferences.remember(Fixtures.RICE_RAW, WeighedAs.COOKED)
        core.servingWeights.save(Fixtures.BANANA_FOUNDATION, 118.0)

        // What the sync of the user's phones and the undo of a coach's change keep about a food.
        core.database.devicesQueries.putSyncRow(Sync_row("weight", "banana-weight", Fixtures.BANANA_FOUNDATION, "d", 1, "self", 0, 1))
        core.database.p2Queries.insertEditApplied(
            "coach", "batch-1", "change", "entry-1", yesterday.toString(),
            """{"date":"$yesterday","meal":"lunch","foodId":${Fixtures.RICE_COOKED},"description":"Rice","grams":150.0,"source":"food"}""",
            clock.now().toEpochMilliseconds(),
        )
    }

    // --- the pack ------------------------------------------------------------------------------------------------

    private fun moved(food: FoodItem) = food.copy(id = NEW + food.id)

    private fun generic(id: Long, name: String, kcal: Double, source: FoodSource = FoodSource.FDC_SR_LEGACY, state: PrepState = PrepState.UNKNOWN) =
        TestFoods.food(id, name, source, state, Nutrients(kcal, null, null, null))

    /** The basic pack with the ids of today: the phone's foods except water, their names a little changed, and lentils. */
    private fun pack(version: String = "2026-12-24.1", builtAt: Long = PackFixture.BUILT_AT, last: PackFixture.Content.() -> Unit = {}) =
        PackFixture(PackKind.GENERIC, version, builtAt = builtAt).build(work) {
            foods.transaction {
                food(moved(generic(Fixtures.RICE_RAW, "Rice, white, raw (pack)", 365.0, state = PrepState.RAW)))
                food(moved(generic(Fixtures.RICE_COOKED, "Rice, white, cooked (pack)", 130.0, state = PrepState.COOKED)))
                food(moved(generic(Fixtures.BUCKWHEAT_DRY, "Buckwheat groats, roasted, dry (pack)", 346.0, state = PrepState.DRY)))
                food(moved(generic(Fixtures.BUCKWHEAT_COOKED, "Buckwheat groats, roasted, cooked (pack)", 92.0, state = PrepState.COOKED)))
                food(moved(generic(Fixtures.CHICKEN_RAW, "Chicken breast, raw (pack)", 120.0, state = PrepState.RAW)))
                food(moved(generic(Fixtures.CHICKEN_ROASTED, "Chicken breast, roasted (pack)", 165.0, state = PrepState.COOKED)))
                food(moved(generic(Fixtures.BANANA_SR, "Bananas, raw (pack)", 89.0, state = PrepState.RAW)))
                food(moved(generic(Fixtures.BANANA_FOUNDATION, "Banana, raw (pack)", 90.0, FoodSource.FDC_FOUNDATION, PrepState.RAW)))
                food(moved(generic(Fixtures.APRICOTS_DRIED, "Apricots, dried (pack)", 241.0)))
                food(moved(generic(Fixtures.APRICOTS_RAW, "Apricots, raw (pack)", 48.0, state = PrepState.RAW)))
                food(moved(generic(Fixtures.OIL, "Oil, olive (pack)", 884.0)))
                food(moved(generic(Fixtures.SALMON_RAW, "Salmon, raw (pack)", 142.0, state = PrepState.RAW)))
                food(moved(generic(OLD_STUB, "Lentils, raw (pack)", 352.0, state = PrepState.RAW)).copy(sourceRef = "14"))
                portion(NEW + Fixtures.RICE_COOKED, "1 cup", 160.0, isDefault = true, seq = 1)
                alias(NEW + Fixtures.BUCKWHEAT_DRY, "ru", "гречка")
                rawCookedPair(NEW + Fixtures.RICE_RAW, NEW + Fixtures.RICE_COOKED, "cooked", 2.8, "fdc_sr_legacy:water_balance")
            }
            last()
        }

    // --- what must stay the same ---------------------------------------------------------------------------------

    private fun <T> query(sql: String, read: (app.cash.sqldelight.db.SqlCursor) -> T): List<T> =
        driver.executeQuery(null, sql, { c ->
            val out = ArrayList<T>()
            while (c.next().value) out.add(read(c))
            QueryResult.Value(out)
        }, 0).value

    private fun columns(table: String) = query("PRAGMA table_info($table)") { it.getString(1)!! }

    /**
     * Every row of [table], with each column that holds a food id shown as the food it is ("source:source_ref").
     * The same before and after a move means: the row is there, unchanged, and points at the same food.
     */
    private fun rows(table: String, vararg foodColumns: String): List<String> {
        val select = columns(table).joinToString(", ") { column ->
            if (column in foodColumns) "(SELECT f.source || ':' || f.source_ref FROM food f WHERE f.id = t.$column)" else "t.$column"
        }
        val count = columns(table).size
        return query("SELECT $select FROM $table t ORDER BY t.rowid") { c -> (0 until count).joinToString("|") { c.getString(it).toString() } }
    }

    /** All the user made, by food and not by food id. */
    private fun everything(): Map<String, Any> = linkedMapOf(
        "diary_entry" to rows("diary_entry", "food_id"),
        "saved_meal_item" to rows("saved_meal_item", "food_id"),
        "recipe_ingredient" to rows("recipe_ingredient", "food_id"),
        "recipe_version" to rows("recipe_version"),
        "day_template_item" to rows("day_template_item", "food_id"),
        "user_yield" to rows("user_yield", "food_id"),
        "food_weigh_pref" to rows("food_weigh_pref", "food_id"),
        "serving_weight" to rows("serving_weight", "food_id"),
        "sync_row" to rows("sync_row", "local_id"),
        "coach undo" to query("SELECT before FROM p2_edit_applied ORDER BY id") { it.getString(0)!! }.map { before ->
            val id = Regex("\"foodId\":(\\d+)").find(before)!!.groupValues[1].toLong()
            before.replace("\"foodId\":$id", "\"foodId\":" + q.foodById(id).executeAsOne().let { "${it.source}:${it.source_ref}" })
        },
        "totals" to core.diary.dayTotals(yesterday, today),
        "today" to core.diary.day(today).map { it.copy(foodId = null) },
        "yesterday" to core.diary.day(yesterday).map { it.copy(foodId = null) },
        "recent" to core.diary.recent().size,
        "saved meals" to core.diary.savedMeals().map { it.name },
        "recipes" to core.recipes.recipes(),
        "rice is weighed" to core.weighPreferences.get(idOf("fdc_sr_legacy", Fixtures.RICE_RAW)).toString(),
        "a banana weighs" to core.servingWeights.of(idOf("fdc_foundation", Fixtures.BANANA_FOUNDATION))?.grams.toString(),
    )

    private fun idOf(source: String, ref: Long) = q.foodIdBySourceRef(source, ref.toString()).executeAsOne()

    /** The whole food table and what hangs on it, as it is: for "nothing changed at all". */
    private fun foodTables() = listOf("food", "food_portion", "food_alias", "food_barcode", "branded_serving", "raw_cooked_pair",
        "food_stub", "installed_pack", "bundled_pack").associateWith { rows(it) }

    private fun brokenReferences() = query("PRAGMA foreign_key_check") { it.getString(0)!! }
    private fun name(id: Long) = q.foodById(id).executeAsOneOrNull()?.name_en
    private fun active(id: Long) = q.foodById(id).executeAsOneOrNull()?.active == 1L

    // --- tests ---------------------------------------------------------------------------------------------------

    @Test
    fun aPhoneWithFoodsUnderOldIdsInstallsThePackAndKeepsEverything() = runTest {
        usedPhone()
        val before = everything()

        assertTrue(core.packs.installBundled(pack().bundled()))

        assertEquals(PackActivity.Idle, core.packs.state.value.of(PackKind.GENERIC).activity)
        assertEquals("2026-12-24.1", core.packs.state.value.of(PackKind.GENERIC).installed?.version)
        assertEquals(before, everything())
        assertEquals(emptyList(), brokenReferences())

        // The twelve basic foods and the one that was only a bare row are under the pack's ids now, with the pack's values.
        for (old in listOf(Fixtures.RICE_RAW, Fixtures.RICE_COOKED, Fixtures.BUCKWHEAT_DRY, Fixtures.BUCKWHEAT_COOKED, Fixtures.CHICKEN_RAW,
            Fixtures.CHICKEN_ROASTED, Fixtures.BANANA_SR, Fixtures.BANANA_FOUNDATION, Fixtures.APRICOTS_DRIED, Fixtures.APRICOTS_RAW,
            Fixtures.OIL, Fixtures.SALMON_RAW, OLD_STUB)) {
            assertNull(name(old), "food $old is still under its old id")
            assertTrue(assertNotNull(name(NEW + old)).endsWith("(pack)"))
            assertTrue(active(NEW + old))
        }
        assertEquals(NEW + Fixtures.RICE_COOKED, core.diary.day(yesterday).first { it.meal == Meal.LUNCH && it.grams == 180.0 }.foodId)
        assertEquals(160.0, core.foods.defaultPortion(NEW + Fixtures.RICE_COOKED)?.gramWeight) // the pack's portion, once
        assertEquals(1, core.foods.portions(NEW + Fixtures.RICE_COOKED).size)
        assertEquals(1, core.foods.pairsOfFood(NEW + Fixtures.RICE_RAW).size)

        // A basic food the pack does not have stays where it was, switched off like any food its source dropped;
        // a packaged product is not this pack's business.
        assertEquals("Beverages, water, tap, drinking", name(Fixtures.WATER))
        assertFalse(active(Fixtures.WATER))
        assertEquals("Crunchy Granola, Oats & Honey", name(Fixtures.GRANOLA))
        assertTrue(active(Fixtures.GRANOLA))
        assertEquals(listOf(Fixtures.GRANOLA), query("SELECT food_id FROM food_barcode") { it.getLong(0)!! }) // its barcode is still its own

        assertEquals(1, notes.size)
        assertTrue(notes.single().startsWith("Pack generic 2026-12-24.1: 13 food(s) on this phone moved"), notes.single())

        // The moved foods go on working: logged again, cooked again, and the next version of the pack updates them.
        core.diary.logProduct(assertNotNull(core.catalog.find(ProductRef.food(NEW + Fixtures.RICE_COOKED))), 100.0, null, Meal.DINNER)
        core.recipes.finishIngredients()
        assertNotNull(core.recipes.finishCooking(900.0))
        assertTrue(core.packs.installBundled(pack("2026-12-31.1", PackFixture.BUILT_AT + WEEK_MS).bundled()))
        assertEquals(1, notes.size) // nothing to move the second time, so nothing to say
        assertEquals(emptyList(), brokenReferences())
    }

    @Test
    fun aFailureInTheMiddleRollsBackCompletely() = runTest {
        usedPhone()
        val before = everything()
        val foodsBefore = foodTables()

        // A food of the pack does not belong in it. It is read after the phone's foods have moved and after the
        // first of them have the pack's values.
        val broken = pack {
            foods.transaction { food(TestFoods.food(NEW + 900, "A packaged product in the basic pack", FoodSource.FDC_BRANDED)) }
        }
        assertFalse(core.packs.installBundled(broken.bundled()))

        assertEquals(PackActivity.Failed(PackFailure.DAMAGED), core.packs.state.value.of(PackKind.GENERIC).activity)
        assertEquals(foodsBefore, foodTables())
        assertEquals(before, everything())
        assertEquals(emptyList(), brokenReferences())
        assertEquals(Fixtures.RICE_COOKED, core.diary.day(yesterday).first { it.meal == Meal.LUNCH && it.grams == 180.0 }.foodId)
        assertEquals(emptyList(), notes) // what was rolled back did not happen
        assertEquals(emptyList(), folder.list()!!.toList())
    }

    @Test
    fun anImportThatIsStoppedAfterTheFoodsMovedRollsBackToo() {
        usedPhone()
        val before = everything()
        val foodsBefore = foodTables()
        val file = File(work, "unpacked.sqlite").also { out ->
            GZIPInputStream(pack().bytes.inputStream()).use { input -> out.outputStream().use { input.copyTo(it) } }
        }
        val opened = DriverFactory().openPack(file.absolutePath)
        var pages = 0

        assertFailsWith<CancellationException> {
            PackImporter(core.database, clock, 400.0, NutriDatabase.Schema.version, Diagnostics { notes += it })
                .import(PackKind.GENERIC, opened, 1, null, cancelled = { ++pages > 1 })
        }
        opened.close()

        assertEquals(foodsBefore, foodTables())
        assertEquals(before, everything())
        assertEquals(emptyList(), notes)
    }

    @Test
    fun aFoodOfThePackWhoseIdIsAnotherFoodsHereIsLeftOutAndTheRestIsInstalled() = runTest {
        usedPhone()
        // A packaged product sits on the id the pack gives to buckwheat, and the user has eaten it.
        val squatter = TestFoods.food(NEW + Fixtures.BUCKWHEAT_DRY, "Protein bar", FoodSource.FDC_BRANDED, PrepState.AS_SOLD, Nutrients(400.0, 30.0, 12.0, 40.0), "Acme")
        core.referenceData.transaction { food(squatter) }
        core.diary.logFood(squatter.id, 60.0, Meal.SNACK)
        val before = everything()

        assertTrue(core.packs.installBundled(pack().bundled()))

        assertEquals(before, everything())
        assertEquals(emptyList(), brokenReferences())
        assertEquals("Protein bar", name(squatter.id)) // the phone's food keeps its id, and is what it was
        assertEquals("fdc_branded", q.foodById(squatter.id).executeAsOne().source)
        assertEquals(emptyList(), core.foods.aliasCandidates("%греч%").filter { it.first == squatter.id }) // buckwheat's alias did not land on it
        assertEquals("Buckwheat groats, roasted, dry", name(Fixtures.BUCKWHEAT_DRY)) // buckwheat stays under its old id
        assertTrue(active(Fixtures.BUCKWHEAT_DRY)) // and is not "a food the pack dropped"
        assertEquals("Rice, white, cooked (pack)", name(NEW + Fixtures.RICE_COOKED)) // the rest of the pack is here
        assertEquals("2026-12-24.1", core.packs.state.value.of(PackKind.GENERIC).installed?.version)

        val note = notes.single()
        assertTrue("12 food(s) on this phone moved" in note, note)
        assertTrue("1 food(s) of the pack were left out, because another food keeps their id here: ${squatter.id}" in note, note)
        assertTrue("1 food(s) keep their own id, because the pack's id for them is taken: ${Fixtures.BUCKWHEAT_DRY}" in note, note)
        assertFalse("Protein" in note || "Buckwheat" in note) // ids and counts, never a name
    }

    @Test
    fun foodsThatHoldEachOthersIdsAllMove() = runTest {
        // On the phone rice is 1, buckwheat 3, chicken 5. The pack says rice is 3, buckwheat 5 and chicken 1: a ring.
        // Bananas (7) move to 9 where apricots are, and apricots to a free id: a chain.
        Fixtures.seed(core)
        core.diary.logFood(Fixtures.RICE_RAW, 100.0, Meal.LUNCH)
        core.diary.logFood(Fixtures.BUCKWHEAT_DRY, 70.0, Meal.LUNCH)
        core.diary.logFood(Fixtures.CHICKEN_RAW, 200.0, Meal.DINNER)
        core.diary.logFood(Fixtures.BANANA_SR, 120.0, Meal.SNACK)
        core.diary.logFood(Fixtures.APRICOTS_DRIED, 30.0, Meal.SNACK)
        val before = everything()
        fun at(id: Long, was: Long, name: String) = generic(was, name, 100.0).copy(id = id)
        val ring = PackFixture(PackKind.GENERIC, "2026-12-24.1").build(work) {
            foods.transaction {
                food(at(Fixtures.BUCKWHEAT_DRY, Fixtures.RICE_RAW, "Rice (pack)"))
                food(at(Fixtures.CHICKEN_RAW, Fixtures.BUCKWHEAT_DRY, "Buckwheat (pack)"))
                food(at(Fixtures.RICE_RAW, Fixtures.CHICKEN_RAW, "Chicken (pack)"))
                food(at(Fixtures.APRICOTS_DRIED, Fixtures.BANANA_SR, "Bananas (pack)"))
                food(at(NEW + 1, Fixtures.APRICOTS_DRIED, "Apricots (pack)"))
            }
        }

        assertTrue(core.packs.installBundled(ring.bundled()))

        assertEquals(before, everything())
        assertEquals(emptyList(), brokenReferences())
        assertEquals("Rice (pack)", name(Fixtures.BUCKWHEAT_DRY))
        assertEquals("Buckwheat (pack)", name(Fixtures.CHICKEN_RAW))
        assertEquals("Chicken (pack)", name(Fixtures.RICE_RAW))
        assertEquals("Bananas (pack)", name(Fixtures.APRICOTS_DRIED))
        assertEquals("Apricots (pack)", name(NEW + 1))
        assertEquals(emptyList(), query("SELECT id FROM food WHERE id <= 0") { it.getLong(0)!! }) // nobody is left aside
        assertTrue(notes.single().startsWith("Pack generic 2026-12-24.1: 5 food(s) on this phone moved"), notes.single())
    }

    private companion object {
        /** Where the server's ids of USDA foods start (`FoodIdRange.FDC_ID_BASE` on the server). */
        const val NEW = 10_000_000_000L

        /** A food that is on the phone as a bare row from a server answer, under an id of the old numbering. */
        const val OLD_STUB = 880_000_001L
        const val WEEK_MS = 7L * 24 * 60 * 60 * 1000
    }
}
