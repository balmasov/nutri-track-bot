package com.nutritrack.shared.diary

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.DriverFactory
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.diary.model.Units
import com.nutritrack.shared.support.MutableClock
import kotlinx.datetime.LocalDate
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The sixth migration (schema 6 → 7, `migrations/6.sqm`), run for real on the committed snapshot `databases/6.db`:
 * the maple syrup the phone logged before (60 ml of a per-100-ml product, stored in `grams` as 60) gets its unit,
 * ml; rice stays in grams; a quick add has no unit.
 */
class DiaryVolumeMigrationTest {
    private val folder: File = Files.createTempDirectory("nutritrack-migration").toFile()
    private val drivers = mutableListOf<SqlDriver>()

    @AfterTest
    fun cleanUp() {
        drivers.forEach { runCatching { it.close() } }
        folder.deleteRecursively()
    }

    private fun version6Database(name: String) {
        val snapshot = File(System.getProperty("nutritrack.app.root"), "shared/src/commonMain/sqldelight/databases/6.db")
        assertTrue(snapshot.isFile, "The schema snapshot of version 6 is missing: $snapshot")
        val file = File(folder, name)
        snapshot.copyTo(file)
        DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}").use { connection ->
            connection.createStatement().use { s ->
                s.execute("PRAGMA user_version = 6")
                s.execute(
                    "INSERT INTO food (id, source, source_ref, name_en, search_name, state, basis_unit, kcal_100g, confidence, is_generic) " +
                        "VALUES (165457, 'fdc_branded', '2141234', 'Maple syrup', 'maple syrup', 'as_sold', 'ml', 350.0, 3, 0)",
                )
                s.execute(
                    "INSERT INTO food (id, source, source_ref, name_en, search_name, state, kcal_100g, confidence, is_generic) " +
                        "VALUES (1, 'fdc_sr_legacy', '169756', 'Rice, white, raw', 'rice white raw', 'raw', 365.0, 4, 1)",
                )
                s.execute(
                    "INSERT INTO diary_entry (id, local_date, meal, food_id, description, grams, servings, kcal, source, batch_id, created_at) " +
                        "VALUES (1, '2026-12-15', 'breakfast', 165457, 'Maple syrup', 60.0, 1.0, 210.0, 'fdc_branded', 1, 9500)",
                )
                s.execute(
                    "INSERT INTO diary_entry (id, local_date, meal, food_id, description, grams, kcal, source, batch_id, created_at) " +
                        "VALUES (2, '2026-12-15', 'lunch', 1, 'Rice, white, raw', 70.0, 255.5, 'fdc_sr_legacy', 2, 9600)",
                )
                s.execute(
                    "INSERT INTO diary_entry (id, local_date, meal, description, kcal, source, batch_id, created_at) " +
                        "VALUES (3, '2026-12-15', 'snack', 'Quick add', 350.0, 'user', 3, 9700)",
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
    fun entriesGetTheUnitOfTheirFood() {
        version6Database("old.db")
        val driver = open("old.db")
        assertEquals(NutriDatabase.Schema.version.toString(), rows(driver, "PRAGMA user_version", 1).single()[0])
        assertEquals(listOf(listOf("1", "ml"), listOf("2", "g"), listOf("3", null)), rows(driver, "SELECT id, amount_unit FROM diary_entry ORDER BY id", 2))

        val day = NutriCore(createDatabase(driver), null, MutableClock()).diary.day(LocalDate.parse("2026-12-15"))
        assertEquals(Units.ML, day[0].amountUnit)
        assertEquals(1.0, day[0].servings)
        assertEquals(Units.G, day[1].amountUnit)
        assertNull(day[2].grams)
    }

    @Test
    fun theMigratedSchemaIsTheSchemaOfANewInstall() {
        version6Database("old.db")
        val migrated = open("old.db")
        val fresh = open("new.db")
        for (table in listOf("diary_entry", "serving_weight")) {
            assertEquals(rows(fresh, "PRAGMA table_info($table)", 6), rows(migrated, "PRAGMA table_info($table)", 6), table)
        }
        val indexes = "SELECT name FROM sqlite_master WHERE type = 'index' AND name NOT LIKE 'sqlite_%' ORDER BY name"
        assertEquals(rows(fresh, indexes, 1), rows(migrated, indexes, 1))
    }
}
