package com.nutritrack.shared.recipe

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.DriverFactory
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.support.MutableClock
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * The second migration of the app's database (schema 2 → 3, `migrations/2.sqm`), run for real: a database as the
 * app with online search and packs left it (the committed snapshot `databases/2.db` plus recipes) is opened by the
 * driver of today. The new column is `recipe_version.cooking_at`.
 */
class RecipeCookingTimeMigrationTest {
    private val folder: File = Files.createTempDirectory("nutritrack-migration").toFile()
    private val drivers = mutableListOf<SqlDriver>()

    @AfterTest
    fun cleanUp() {
        drivers.forEach { runCatching { it.close() } }
        folder.deleteRecursively()
    }

    /**
     * A version 2 database with a recipe that was cooked once (ready, in a pot, logged to the diary) and has a
     * second, unfinished version: waiting for its cooked weight, or with [draftOnly] still a draft.
     */
    private fun version2Database(name: String, draftOnly: Boolean = false) {
        val snapshot = File(System.getProperty("nutritrack.app.root"), "shared/src/commonMain/sqldelight/databases/2.db")
        assertTrue(snapshot.isFile, "The schema snapshot of version 2 is missing: $snapshot")
        val file = File(folder, name)
        snapshot.copyTo(file)
        DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}").use { connection ->
            connection.createStatement().use { s ->
                s.execute("PRAGMA user_version = 2")
                s.execute(
                    "INSERT INTO food (id, source, source_ref, name_en, search_name, state, kcal_100g, confidence, is_generic) " +
                        "VALUES (5, 'fdc_sr_legacy', '171077', 'Chicken, breast, raw', 'chicken breast raw', 'raw', 120.0, 4, 1)",
                )
                s.execute("INSERT INTO cookware (id, name, tare_g, created_at) VALUES (1, 'Big red pot', 1240.0, 500)")
                s.execute("INSERT INTO recipe (id, name, created_at) VALUES (1, 'Borscht', 1000)")
                // As the app does it: the ingredients first, then the version becomes ready (and immutable).
                s.execute(
                    "INSERT INTO recipe_version (id, recipe_id, version_no, weight_only, status, created_at) " +
                        "VALUES (1, 1, 1, 0, 'cooking', 1000)",
                )
                s.execute("INSERT INTO recipe_ingredient (id, recipe_version_id, food_id, raw_grams) VALUES (1, 1, 5, 500.0)")
                s.execute(
                    "UPDATE recipe_version SET raw_total_g = 500.0, cooked_weight_g = 2340.0, cookware_id = 1, " +
                        "gross_weight_g = 3580.0, tare_g = 1240.0, kcal_total = 600.0, kcal_100g_cooked = 25.64, " +
                        "status = 'ready', ready_at = 9000 WHERE id = 1",
                )
                s.execute(
                    "INSERT INTO diary_entry (id, local_date, meal, recipe_version_id, description, grams, kcal, source, batch_id, created_at) " +
                        "VALUES (1, '2026-12-05', 'dinner', 1, 'Borscht', 250.0, 64.1, 'user', 1, 9500)",
                )
                val status = if (draftOnly) "draft" else "cooking"
                s.execute(
                    "INSERT INTO recipe_version (id, recipe_id, version_no, weight_only, status, created_at) " +
                        "VALUES (2, 1, 2, 0, '$status', 20000)",
                )
                s.execute("INSERT INTO recipe_ingredient (id, recipe_version_id, food_id, raw_grams) VALUES (2, 2, 5, 600.0)")
                s.execute("INSERT INTO recipe_pending (id, recipe_version_id, cookware_id) VALUES (1, 2, 1)")
            }
        }
    }

    private fun open(name: String): SqlDriver = DriverFactory(folder.absolutePath).createDriver(name).also { drivers.add(it) }

    private fun rows(driver: SqlDriver, sql: String, columns: Int): List<List<String?>> =
        driver.executeQuery(null, sql, { cursor ->
            val result = ArrayList<List<String?>>()
            while (cursor.next().value) result.add((0 until columns).map { cursor.getString(it) })
            QueryResult.Value(result)
        }, 0).value

    @Test
    fun aVersionThatIsCookingIsCookingSinceItWasBegun() {
        version2Database("cooking.db")
        val driver = open("cooking.db")
        assertEquals(NutriDatabase.Schema.version.toString(), rows(driver, "PRAGMA user_version", 1).single()[0])
        assertEquals(emptyList(), rows(driver, "PRAGMA foreign_key_check", 4))

        val core = NutriCore(createDatabase(driver), null, MutableClock())
        val cooking = assertNotNull(core.recipes.current())
        assertEquals(VersionStatus.COOKING, cooking.status)
        // The only time the old app stored for it.
        assertEquals(Instant.fromEpochMilliseconds(20000), cooking.cookingSince)
        assertEquals(Instant.fromEpochMilliseconds(20000), cooking.cookingAt)
        assertEquals(1L, core.recipes.currentCookware())
        assertEquals(600.0, core.recipes.ingredients(cooking.id).single().grams)
    }

    @Test
    fun theReadyVersionAndItsDiaryEntryAreUntouched() {
        version2Database("ready.db")
        val core = NutriCore(createDatabase(open("ready.db")), null, MutableClock())
        val ready = assertNotNull(core.recipes.version(1))
        assertTrue(ready.ready && ready.loggable)
        assertEquals(2340.0, ready.cookedWeightGrams)
        assertEquals(1240.0, ready.tareGrams)
        assertEquals(Instant.fromEpochMilliseconds(9000), ready.readyAt)
        assertNull(ready.cookingAt) // not known for a version cooked before this was stored
        assertNull(ready.cookingSince)
        val entry = core.diary.day(kotlinx.datetime.LocalDate.parse("2026-12-05")).single()
        assertEquals(1L, entry.recipeVersionId)
        assertEquals(64.1, entry.kcal)
        assertEquals(Meal.DINNER, entry.meal)
        // It is still immutable.
        assertTrue(runCatching { core.recipeRepository.setStatus(1, VersionStatus.COOKING) }.isFailure)
    }

    @Test
    fun aDraftGetsItsCookingTimeWhenCookingStarts() {
        version2Database("draft.db", draftOnly = true)
        val clock = MutableClock()
        val core = NutriCore(createDatabase(open("draft.db")), null, clock)
        val draft = assertNotNull(core.recipes.current())
        assertEquals(VersionStatus.DRAFT, draft.status)
        assertNull(draft.cookingAt)
        assertEquals(RecipeService.Next.COOKWARE, core.recipes.finishIngredients())
        assertEquals(clock.now(), core.recipes.current()?.cookingSince)
        // ... and the recipe finishes as on a new install.
        val v2 = assertNotNull(core.recipes.finishCooking(3000.0))
        assertEquals(1760.0, v2.cookedWeightGrams)
        assertEquals(clock.now(), v2.readyAt)
    }

    @Test
    fun theMigratedTableIsTheTableOfANewInstall() {
        version2Database("old.db")
        val migrated = open("old.db")
        val fresh = open("new.db")
        // cid, name, type, notnull, default, pk
        val columns = rows(fresh, "PRAGMA table_info(recipe_version)", 6)
        assertEquals(columns, rows(migrated, "PRAGMA table_info(recipe_version)", 6))
        assertEquals("cooking_at", columns.last()[1])
        val triggers = "SELECT name FROM sqlite_master WHERE type = 'trigger' ORDER BY name"
        assertEquals(rows(fresh, triggers, 1), rows(migrated, triggers, 1))
        val tables = "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' ORDER BY name"
        assertEquals(rows(fresh, tables, 1), rows(migrated, tables, 1))
    }
}
