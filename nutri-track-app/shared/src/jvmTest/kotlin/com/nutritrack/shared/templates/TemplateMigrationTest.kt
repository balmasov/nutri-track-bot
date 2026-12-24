package com.nutritrack.shared.templates

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.DriverFactory
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.templates.TemplateSchedule.Weeks
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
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
 * The eighteenth migration (schema 18 → 19, `migrations/18.sqm`), run for real on the committed snapshot
 * `databases/18.db`: a diary kept before there were day templates.
 */
class TemplateMigrationTest {
    private val folder: File = Files.createTempDirectory("nutritrack-migration").toFile()
    private val drivers = mutableListOf<SqlDriver>()

    @AfterTest
    fun cleanUp() {
        drivers.forEach { runCatching { it.close() } }
        folder.deleteRecursively()
    }

    private fun version18Database(name: String, entries: Int) {
        val snapshot = File(System.getProperty("nutritrack.app.root"), "shared/src/commonMain/sqldelight/databases/18.db")
        assertTrue(snapshot.isFile, "The schema snapshot of version 18 is missing: $snapshot")
        val file = File(folder, name)
        snapshot.copyTo(file)
        DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}").use { connection ->
            connection.createStatement().use { s ->
                s.execute("PRAGMA user_version = 18")
                s.execute("INSERT INTO app_state (id, onboarded_at, food_mode, theme) VALUES (1, 1000, 'online', 'dark')")
                for (i in 1..entries) {
                    val deleted = if (i % 4 == 0) "9000" else "NULL"
                    s.execute(
                        "INSERT INTO diary_entry (id, local_date, meal, description, grams, kcal, protein, fat, carbs, source, batch_id, " +
                            "created_at, deleted_at, amount_unit, uid, author, edited) VALUES ($i, '2026-12-0${1 + i % 2}', 'lunch', " +
                            "'Food $i', ${100 + i}.0, ${200 + i}.0, 10.0, 5.0, 30.0, 'user', $i, ${5000 + i}, $deleted, 'g', " +
                            "'00000000-0000-4000-8000-${i.toString().padStart(12, '0')}', NULL, ${i % 2})",
                    )
                }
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
    fun theDiaryStaysAsItWasAndTemplatesWorkOnIt() {
        version18Database("old.db", entries = 40)
        val driver = open("old.db")
        assertEquals(NutriDatabase.Schema.version.toString(), rows(driver, "PRAGMA user_version", 1).single()[0])
        assertTrue(NutriDatabase.Schema.version >= 19)

        val entries = rows(driver, "SELECT id, uid, edited, description, grams, kcal, deleted_at, batch_uid FROM diary_entry ORDER BY id", 8)
        assertEquals(40, entries.size)
        assertEquals(listOf("1", "00000000-0000-4000-8000-000000000001", "1", "Food 1", "101.0", "201.0", null, null), entries[0])
        assertEquals("9000", entries[3][6])
        assertTrue(entries.all { it[7] == null }, "nothing of before was written by a template")
        for (table in listOf("day_template", "day_template_item", "template_apply")) {
            assertEquals("0", rows(driver, "SELECT count(*) FROM $table", 1).single()[0], table)
        }

        // A day of before is saved as a template and applied.
        val core = NutriCore(createDatabase(driver), null, MutableClock(), { TimeZone.UTC })
        val day = core.diary.day(LocalDate(2026, 12, 2))
        assertEquals(20, day.size)
        val saved = assertNotNull(core.templates.saveDay(LocalDate(2026, 12, 2), "A day of before", null))
        assertEquals(20, saved.items.size)
        assertEquals(day.map { it.description }, saved.items.map { it.description })
        assertTrue(saved.items.first().edited)
        val applied = assertNotNull(core.templates.apply(saved.id, Weeks(setOf(DayOfWeek.MONDAY), LocalDate(2026, 12, 23), 4), replace = false))
        assertEquals(80, applied.entries)
        assertEquals(20, core.diary.day(LocalDate(2026, 12, 28)).size)
        assertNull(core.diary.day(LocalDate(2026, 12, 2)).first().batchUid)
        core.templates.undo(applied)
        assertEquals(emptyList(), core.diary.day(LocalDate(2026, 12, 28)))
        assertEquals(day, core.diary.day(LocalDate(2026, 12, 2)))
    }

    @Test
    fun theMigratedSchemaIsTheSchemaOfANewInstall() {
        version18Database("old.db", entries = 3)
        val migrated = open("old.db")
        val fresh = open("new.db")
        for (table in listOf("diary_entry", "day_template", "day_template_item", "template_apply")) {
            assertEquals(rows(fresh, "PRAGMA table_info($table)", 6), rows(migrated, "PRAGMA table_info($table)", 6), table)
            assertTrue(rows(migrated, "PRAGMA table_info($table)", 6).isNotEmpty(), table)
            val keys = "PRAGMA foreign_key_list($table)"
            assertEquals(rows(fresh, keys, 8), rows(migrated, keys, 8), table)
            val indexes = "SELECT name, sql FROM sqlite_master WHERE type = 'index' AND tbl_name = '$table' AND sql IS NOT NULL ORDER BY name"
            assertEquals(rows(fresh, indexes, 2), rows(migrated, indexes, 2), table)
        }
        // The last two columns: the one of this migration, and the one part 4 added after it.
        assertEquals(listOf("batch_uid", "added_by"), rows(migrated, "PRAGMA table_info(diary_entry)", 6).takeLast(2).map { it[1] })
        val indexes = rows(migrated, "SELECT name FROM sqlite_master WHERE type = 'index' ORDER BY name", 1).map { it[0] }
        for (index in listOf("idx_diary_entry_batch_uid", "idx_day_template_item_template", "idx_day_template_item_food", "idx_template_apply_template")) {
            assertTrue(index in indexes, index)
        }
    }

    @Test
    fun deletingATemplateTakesItsItemsAndHistoryWithIt() {
        version18Database("old.db", entries = 3)
        val driver = open("old.db")
        val core = NutriCore(createDatabase(driver), null, MutableClock(), { TimeZone.UTC })
        val saved = assertNotNull(core.templates.saveDay(LocalDate(2026, 12, 2), "Day", null))
        assertNotNull(core.templates.apply(saved.id, TemplateSchedule.Dates(LocalDate(2026, 12, 30)), replace = false))
        assertNotNull(core.templates.delete(saved.id))
        for (table in listOf("day_template", "day_template_item", "template_apply")) {
            assertEquals("0", rows(driver, "SELECT count(*) FROM $table", 1).single()[0], table)
        }
        // Entries 1 and 3 of the fixture are on Dec 2: the two it wrote stay in the diary.
        assertEquals(2, core.diary.day(LocalDate(2026, 12, 30)).size)
    }
}
