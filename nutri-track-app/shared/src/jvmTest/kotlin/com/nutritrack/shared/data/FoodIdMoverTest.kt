package com.nutritrack.shared.data

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.food.rawcooked.WeighedAs
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.TestFoods
import com.nutritrack.shared.support.inMemoryDriver
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Instant

/** [FoodIdMover]: a food under a new id is the same food for every table. */
class FoodIdMoverTest {
    private val driver: SqlDriver = inMemoryDriver()
    private val db = createDatabase(driver)
    private val clock = MutableClock(Instant.parse("2026-12-02T17:00:00Z"))
    private val core = NutriCore(db, null, clock, { TimeZone.UTC })
    private val today = LocalDate(2026, 12, 2)

    private fun <T> query(sql: String, read: (SqlCursor) -> T): List<T> =
        driver.executeQuery(null, sql, { c ->
            val out = ArrayList<T>()
            while (c.next().value) out.add(read(c))
            QueryResult.Value(out)
        }, 0).value

    private fun tables() = query("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'") { it.getString(0)!! }
    private fun count(column: String, id: Long) =
        query("SELECT count(*) FROM ${column.substringBefore('.')} WHERE ${column.substringAfter('.')} = $id") { it.getLong(0)!! }.single()

    /**
     * The schema is asked which columns point at a food, so that a table added later cannot be forgotten: when this
     * fails, give the new column a statement in `FoodMove.sq` and a line in [FoodIdMover.move], then add it here.
     */
    @Test
    fun theMoverKnowsEveryColumnThatPointsAtAFood() {
        val byForeignKey = tables().flatMap { table ->
            query("PRAGMA foreign_key_list($table)") { it.getString(2)!! to it.getString(3)!! }.filter { it.first == "food" }.map { "$table.${it.second}" }
        }.toSortedSet()
        assertEquals(FOREIGN_KEYS.toSortedSet(), byForeignKey)

        // Columns that are named like a food id but have no foreign key.
        val byName = tables().flatMap { table ->
            query("PRAGMA table_info($table)") { it.getString(1)!! }.filter { it.endsWith("food_id") }.map { "$table.$it" }
        }.toSortedSet()
        assertEquals((FOREIGN_KEYS.filter { it.endsWith("food_id") } + "serving_weight.food_id").toSortedSet(), byName)
    }

    /**
     * Two tables are not updated but written again, column by column (`copyFoodTo`, `insertIngredientAs`): a column
     * added to one of them must be added to that statement, or a move would lose its value.
     */
    @Test
    fun theStatementsThatCopyARowNameEveryColumn() {
        fun columns(table: String) = query("PRAGMA table_info($table)") { it.getString(1)!! }
        assertEquals(
            listOf("id", "source", "source_ref", "name_en", "brand", "search_name", "state", "cooking_method", "basis_unit",
                "kcal_100g", "protein_100g", "fat_100g", "carbs_100g", "fiber_100g", "sugars_100g", "sodium_mg_100g",
                "water_100g", "energy_nutrient_id", "confidence", "is_generic", "energy_dense", "superseded_by", "active"),
            columns("food"),
        )
        assertEquals(listOf("id", "recipe_version_id", "food_id", "raw_grams"), columns("recipe_ingredient"))
    }

    @Test
    fun aMovedFoodIsTheSameFoodForEveryTable() {
        val bar = TestFoods.food(OLD, "Protein bar", FoodSource.FDC_BRANDED, PrepState.AS_SOLD, Nutrients(400.0, 30.0, 12.0, 40.0), "Acme")
        val other = TestFoods.food(700, "Protein bar (2019)", FoodSource.FDC_BRANDED, PrepState.AS_SOLD, Nutrients(390.0, 29.0, 12.0, 40.0), "Acme")
        val cooked = TestFoods.food(701, "Protein bar, baked", FoodSource.FDC_SR_LEGACY, PrepState.COOKED, Nutrients(420.0, 31.0, 12.0, 41.0))
        core.referenceData.transaction {
            food(bar)
            food(other)
            food(cooked)
            portion(OLD, "1 bar", 60.0, isDefault = true, seq = 1)
            barcode("0041143051603", OLD)
            brandedServing(OLD, 60.0, "g", "1 BAR", Nutrients(240.0, 18.0, 7.0, 24.0), packageSize = 360.0)
            alias(OLD, "ru", "батончик")
            rawCookedPair(OLD, 701, "baked", 0.9, "test")
            rawCookedPair(701, OLD, "unbaked", 1.1, "test")
        }
        db.foodQueries.setSupersededBy(supersededBy = OLD, id = 700)
        db.packQueries.addStub(OLD)
        db.foodQueries.insertUserBarcode("0012345678905", OLD, 1, 1)
        driver.execute(null, "INSERT INTO user_yield (food_id, factor, source, measured_at) VALUES ($OLD, 0.9, 'manual', 1)", 0)
        core.servingWeights.save(OLD, 60.0)
        core.weighPreferences.remember(OLD, WeighedAs.COOKED)
        core.diary.logFood(OLD, 60.0, Meal.SNACK)
        core.diary.logFood(OLD, 30.0, Meal.LUNCH)
        core.diary.saveMeal(today, Meal.LUNCH, "Half a bar")
        core.templates.saveDay(today, "Bar day", null)
        core.recipes.start("Bar crumble")
        core.recipes.addIngredient(OLD, 120.0)
        core.recipes.addIngredient(701, 50.0)
        core.recipes.finishIngredients()
        assertNotNull(core.recipes.finishCooking(150.0)) // ready: its ingredients cannot be updated, only put back
        val ingredients = query("SELECT id, recipe_version_id, raw_grams FROM recipe_ingredient ORDER BY id") { "${it.getLong(0)}|${it.getLong(1)}|${it.getDouble(2)}" }
        val pointing = FOREIGN_KEYS + "serving_weight.food_id"
        val before = pointing.associateWith { count(it, OLD) }
        for ((column, rows) in before) assertEquals(true, rows > 0, "the test has no row in $column")
        val row = db.foodQueries.foodById(OLD).executeAsOne()

        db.transaction { FoodIdMover(db).move(OLD, NEW) }

        assertEquals(before, pointing.associateWith { count(it, NEW) })
        assertEquals(pointing.associateWith { 0L }, pointing.associateWith { count(it, OLD) })
        assertNull(db.foodQueries.foodById(OLD).executeAsOneOrNull())
        assertEquals(row.copy(id = NEW), db.foodQueries.foodById(NEW).executeAsOne()) // the same row, its source_ref as it was
        assertEquals(ingredients, query("SELECT id, recipe_version_id, raw_grams FROM recipe_ingredient ORDER BY id") { "${it.getLong(0)}|${it.getLong(1)}|${it.getDouble(2)}" })
        assertEquals(emptyList(), query("PRAGMA foreign_key_check") { it.getString(0)!! })
        assertEquals(0L, query("SELECT count(*) FROM restore_lock") { it.getLong(0)!! }.single()) // the lock for the ingredients is gone
        assertEquals(WeighedAs.COOKED, core.weighPreferences.get(NEW))
        assertEquals(60.0, core.servingWeights.of(NEW)?.grams)
    }

    @Test
    fun aFoodDoesNotMoveOntoAnotherOneNorFromNowhere() {
        core.referenceData.transaction {
            food(TestFoods.food(1, "Rice"))
            food(TestFoods.food(2, "Buckwheat"))
        }
        assertFailsWith<IllegalArgumentException> { db.transaction { FoodIdMover(db).move(1, 2) } }
        assertFailsWith<IllegalArgumentException> { db.transaction { FoodIdMover(db).move(3, 4) } }
        db.transaction { FoodIdMover(db).move(1, 1) } // nothing to do
        assertEquals("Rice", db.foodQueries.foodById(1).executeAsOne().name_en)
        assertEquals("Buckwheat", db.foodQueries.foodById(2).executeAsOne().name_en)
    }

    private companion object {
        const val OLD = 5677L
        const val NEW = 10_002_721_209L

        /** Every column with a foreign key to `food.id`. */
        val FOREIGN_KEYS = listOf(
            "diary_entry.food_id", "saved_meal_item.food_id", "recipe_ingredient.food_id", "day_template_item.food_id",
            "user_yield.food_id", "food_weigh_pref.food_id", "food_barcode_user.food_id", "food_stub.food_id",
            "food.superseded_by", "food_portion.food_id", "food_barcode.food_id", "branded_serving.food_id",
            "food_alias.food_id", "raw_cooked_pair.raw_food_id", "raw_cooked_pair.cooked_food_id",
        )
    }
}
