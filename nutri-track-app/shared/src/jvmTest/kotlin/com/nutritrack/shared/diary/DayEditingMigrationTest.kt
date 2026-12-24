package com.nutritrack.shared.diary

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.DriverFactory
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.diary.DiaryService.EntryEdit
import com.nutritrack.shared.diary.input.ParsedInput
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.support.MutableClock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The seventeenth migration (schema 17 → 18, `migrations/17.sqm`), run for real on the committed snapshot
 * `databases/17.db`: a diary that was kept before entries had a name of their own.
 */
class DayEditingMigrationTest {
    private val folder: File = Files.createTempDirectory("nutritrack-migration").toFile()
    private val drivers = mutableListOf<SqlDriver>()
    private val uuid = Regex("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")

    @AfterTest
    fun cleanUp() {
        drivers.forEach { runCatching { it.close() } }
        folder.deleteRecursively()
    }

    private fun version17Database(name: String, entries: Int = 3) {
        val snapshot = File(System.getProperty("nutritrack.app.root"), "shared/src/commonMain/sqldelight/databases/17.db")
        assertTrue(snapshot.isFile, "The schema snapshot of version 17 is missing: $snapshot")
        val file = File(folder, name)
        snapshot.copyTo(file)
        DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}").use { connection ->
            connection.createStatement().use { s ->
                s.execute("PRAGMA user_version = 17")
                s.execute("INSERT INTO app_state (id, onboarded_at, food_mode, theme) VALUES (1, 1000, 'online', 'dark')")
                for (i in 1..entries) {
                    // A food, a weighed one, a quick add and a deleted one, as a diary in use has them.
                    val deleted = if (i % 4 == 0) "9000" else "NULL"
                    s.execute(
                        "INSERT INTO diary_entry (id, local_date, meal, description, grams, kcal, protein, fat, carbs, source, batch_id, " +
                            "created_at, deleted_at, amount_unit) VALUES ($i, '2026-12-0${1 + i % 2}', 'lunch', 'Food $i', ${100 + i}.0, " +
                            "${200 + i}.0, 10.0, 5.0, 30.0, 'user', $i, ${5000 + i}, $deleted, 'g')",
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
    fun everyEntryThereIsGetsANameOfItsOwnAndNothingElseChanges() {
        version17Database("old.db", entries = 40)
        val driver = open("old.db")
        // Whatever the newest schema is: later migrations run on top of this one.
        assertEquals(NutriDatabase.Schema.version.toString(), rows(driver, "PRAGMA user_version", 1).single()[0])

        val entries = rows(driver, "SELECT id, uid, author, edited, description, grams, kcal, deleted_at FROM diary_entry ORDER BY id", 8)
        assertEquals(40, entries.size)
        for (e in entries) {
            assertTrue(uuid.matches(assertNotNull(e[1])), "not a UUID: ${e[1]}")
            assertNull(e[2], "the user's own")
            assertEquals("0", e[3], "nothing was typed by hand")
        }
        assertEquals(40, entries.map { it[1] }.toSet().size, "one name each, the deleted ones too")
        assertEquals(listOf("1", "Food 1", "101.0", "201.0", null), entries[0].let { listOf(it[0], it[4], it[5], it[6], it[7]) })
        assertEquals("9000", entries[3][7])

        // The diary works on the migrated database: an entry is found by its name, edited, and a new one gets a name.
        val core = NutriCore(createDatabase(driver), null, MutableClock(), { TimeZone.UTC })
        val day = core.diary.day(LocalDate(2026, 12, 2))
        assertEquals(20, day.size) // the odd ids; the deleted ones are among the even
        val first = day.first()
        assertEquals(entries[0][1], first.uid)
        assertEquals(first, core.diary.byUid(first.uid)?.first)
        assertEquals(true, core.diary.byUid(assertNotNull(entries[3][1]))?.second, "a deleted entry is found as deleted")
        assertNotNull(core.diary.edit(first.id, EntryEdit(values = Nutrients(111.0, 1.0, 2.0, 3.0), meal = Meal.DINNER)))
        val edited = assertNotNull(core.diary.entry(first.id))
        assertEquals(111.0, edited.kcal)
        assertEquals(Meal.DINNER, edited.meal)
        assertFalse(edited.edited, "its food is not on the phone any more: there are no values of a food to differ from")
        assertEquals(first.uid, edited.uid)
        assertEquals(first, core.diary.revert(first))
        val logged = core.diary.logQuickAdd(ParsedInput.QuickAdd(350.0, null, null, null), Meal.SNACK).entries.single()
        assertTrue(uuid.matches(logged.uid))
        assertFalse(logged.uid in entries.map { it[1] })
    }

    @Test
    fun anEmptyDiaryMigratesToo() {
        version17Database("empty.db", entries = 0)
        val driver = open("empty.db")
        assertEquals(emptyList(), rows(driver, "SELECT uid FROM diary_entry", 1))
        assertEquals(NutriDatabase.Schema.version.toString(), rows(driver, "PRAGMA user_version", 1).single()[0])
    }

    @Test
    fun theMigratedSchemaIsTheSchemaOfANewInstall() {
        version17Database("old.db")
        val migrated = open("old.db")
        val fresh = open("new.db")
        assertEquals(rows(fresh, "PRAGMA table_info(diary_entry)", 6), rows(migrated, "PRAGMA table_info(diary_entry)", 6))
        // Later migrations add their columns after these three.
        val columns = rows(migrated, "PRAGMA table_info(diary_entry)", 6).map { it[1] }
        assertEquals(listOf("uid", "author", "edited"), columns.subList(columns.indexOf("uid"), columns.indexOf("uid") + 3))
        val indexes = "SELECT name, sql FROM sqlite_master WHERE type = 'index' AND tbl_name = 'diary_entry' AND sql IS NOT NULL ORDER BY name"
        assertEquals(rows(fresh, indexes, 2), rows(migrated, indexes, 2))
        assertTrue(rows(migrated, indexes, 2).any { it[0] == "idx_diary_entry_uid" })
    }
}
