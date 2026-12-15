package com.nutritrack.shared.diary

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.DriverFactory
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.food.rawcooked.WeighedAs
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.TestFoods
import kotlinx.datetime.LocalDate
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The fifth migration of the app's database (schema 5 → 6, `migrations/5.sqm`), run for real: a database as the
 * stage 3 app left it (the committed snapshot `databases/5.db` with a diary entry and a saved meal) is opened by
 * the driver of today. The new columns say how a food logged by dry/raw or cooked weight was weighed.
 */
class DiaryWeighedMigrationTest {
    private val folder: File = Files.createTempDirectory("nutritrack-migration").toFile()
    private val drivers = mutableListOf<SqlDriver>()

    @AfterTest
    fun cleanUp() {
        drivers.forEach { runCatching { it.close() } }
        folder.deleteRecursively()
    }

    private fun version5Database(name: String) {
        val snapshot = File(System.getProperty("nutritrack.app.root"), "shared/src/commonMain/sqldelight/databases/5.db")
        assertTrue(snapshot.isFile, "The schema snapshot of version 5 is missing: $snapshot")
        val file = File(folder, name)
        snapshot.copyTo(file)
        DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}").use { connection ->
            connection.createStatement().use { s ->
                s.execute("PRAGMA user_version = 5")
                s.execute(
                    "INSERT INTO food (id, source, source_ref, name_en, search_name, state, kcal_100g, protein_100g, fat_100g, carbs_100g, confidence, is_generic) " +
                        "VALUES (1, 'fdc_sr_legacy', '169756', 'Rice, white, raw', 'rice white raw', 'raw', 365.0, 7.13, 0.66, 79.95, 4, 1)",
                )
                s.execute(
                    "INSERT INTO diary_entry (id, local_date, meal, food_id, description, grams, kcal, protein, fat, carbs, source, batch_id, created_at) " +
                        "VALUES (1, '2026-12-05', 'lunch', 1, 'Rice, white, raw', 70.0, 255.5, 4.99, 0.46, 55.97, 'fdc_sr_legacy', 1, 9500)",
                )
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
    fun anOldEntryStaysAnOrdinaryEntryAndNewOnesAreWeighed() {
        version5Database("old.db")
        val driver = open("old.db")
        assertEquals(NutriDatabase.Schema.version.toString(), rows(driver, "PRAGMA user_version", 1).single()[0])
        assertEquals(emptyList(), rows(driver, "PRAGMA foreign_key_check", 4))

        val core = NutriCore(createDatabase(driver), null, MutableClock())
        val old = core.diary.day(LocalDate.parse("2026-12-05")).single()
        assertEquals(70.0, old.grams)
        assertEquals(255.5, old.kcal)
        assertEquals(Meal.LUNCH, old.meal)
        assertNull(old.weighed)

        // The same database takes a food logged by its raw weight, with the user's factor.
        core.referenceData.food(TestFoods.food(2, "Salmon, raw", FoodSource.FDC_SR_LEGACY, PrepState.RAW, Nutrients(142.0, 19.84, 6.34, 0.0)))
        assertNotNull(core.myYields.setTyped(2, 0.8))
        val logged = core.diary.logWeighed(assertNotNull(core.diary.weighed(2, 80.0, WeighedAs.COOKED)), Meal.DINNER).entries.single()
        assertEquals(PrepState.COOKED, logged.weighed?.state)
        assertEquals(100.0, logged.weighed?.otherGrams)
    }

    @Test
    fun theMigratedTableIsTheTableOfANewInstall() {
        version5Database("old.db")
        val migrated = open("old.db")
        val fresh = open("new.db")
        // cid, name, type, notnull, default, pk
        val columns = rows(fresh, "PRAGMA table_info(diary_entry)", 6)
        assertEquals(columns, rows(migrated, "PRAGMA table_info(diary_entry)", 6))
        val names = columns.map { it[1] }
        assertEquals(listOf("weighed_as", "other_grams", "yield_factor", "yield_source"), names.subList(names.indexOf("weighed_as"), names.indexOf("weighed_as") + 4))
        val indexes = "SELECT name FROM sqlite_master WHERE type = 'index' AND name NOT LIKE 'sqlite_%' ORDER BY name"
        assertEquals(rows(fresh, indexes, 1), rows(migrated, indexes, 1))
    }
}
