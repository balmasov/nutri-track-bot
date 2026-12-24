package com.nutritrack.shared.p2

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.DriverFactory
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.p2.envelope.AccessLevel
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
 * The twentieth migration (schema 20 → 21, `migrations/20.sqm`, S5-03 part 4), run for real on the committed
 * snapshot `databases/20.db` with foreign keys on, as on a phone: nothing of before changes, nobody may edit
 * anybody's diary after the update, and the new tables are there and empty.
 */
class DiaryEditMigrationTest {
    private val folder: File = Files.createTempDirectory("nutritrack-migration").toFile()
    private val drivers = mutableListOf<SqlDriver>()

    @AfterTest
    fun cleanUp() {
        drivers.forEach { runCatching { it.close() } }
        folder.deleteRecursively()
    }

    private fun key(n: Int) = "X'" + n.toString(16).padStart(2, '0').repeat(32) + "'"

    /** A phone of before: a coach with a student who shares the full diary, itself the student of another coach. */
    private fun version20Database(name: String) {
        val snapshot = File(System.getProperty("nutritrack.app.root"), "shared/src/commonMain/sqldelight/databases/20.db")
        assertTrue(snapshot.isFile, "The schema snapshot of version 20 is missing: $snapshot")
        val file = File(folder, name)
        snapshot.copyTo(file)
        DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}").use { connection ->
            connection.createStatement().use { s ->
                s.execute("PRAGMA foreign_keys = ON")
                s.execute("PRAGMA user_version = 20")
                s.execute("INSERT INTO app_state (id, onboarded_at, food_mode, theme) VALUES (1, 1000, 'online', 'dark')")
                fun contact(id: String, role: String, who: String, level: String, n: Int) = s.execute(
                    "INSERT INTO p2_contact (device_id, role, name, sign_key, box_key, level, recipes, state, since, state_at, " +
                        "state_sent, last_received_at, last_sent_at, invite_id, coach_level, coach_level_sent) VALUES ('$id', '$role', '$who', " +
                        "${key(n)}, ${key(n + 1)}, '$level', 0, 'active', 100, 200, 300, 400, 500, 'inv-$id', 'totals', 7)",
                )
                contact("anna", "student", "Anna", "full", 1)
                contact("olga", "coach", "Olga", "full", 3)
                s.execute(
                    "INSERT INTO p2_student_day (device_id, role, local_date, kcal, protein, fat, carbs, incomplete, entries, has_items, sent_at, " +
                        "received_at) VALUES ('anna', 'student', '2026-12-20', 1500.0, 90.0, 50.0, 160.0, 0, 2, 1, 600, 700)",
                )
                for ((seq, food) in listOf("0" to "Oatmeal", "1" to "Soup")) {
                    s.execute(
                        "INSERT INTO p2_student_item (device_id, role, local_date, seq, meal, name, grams, kcal, protein, fat, carbs, logged_at) " +
                            "VALUES ('anna', 'student', '2026-12-20', $seq, 'lunch', '$food', 200.0, 300.0, 10.0, 5.0, 40.0, 650)",
                    )
                }
                s.execute(
                    "INSERT INTO diary_entry (id, local_date, meal, description, grams, kcal, protein, fat, carbs, source, batch_id, created_at, " +
                        "amount_unit, uid, author, edited, batch_uid) VALUES (1, '2026-12-20', 'lunch', 'Rice', 150.0, 195.0, 4.0, 0.4, 42.0, " +
                        "'user', 1, 1000, 'g', '11111111-2222-3333-4444-555555555555', NULL, 1, 'b-1')",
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
    fun nothingOfBeforeChangesAndNobodyMayEdit() {
        version20Database("old.db")
        val driver = open("old.db")
        assertEquals(NutriDatabase.Schema.version.toString(), rows(driver, "PRAGMA user_version", 1).single()[0])
        assertTrue(NutriDatabase.Schema.version >= 21)
        assertTrue(rows(driver, "PRAGMA foreign_key_check", 1).isEmpty(), "no row points at nothing")

        assertEquals(
            listOf(
                listOf("anna", "student", "Anna", "full", "active", "inv-anna", "totals", "7", "0"),
                listOf("olga", "coach", "Olga", "full", "active", "inv-olga", "totals", "7", "0"),
            ),
            rows(driver, "SELECT device_id, role, name, level, state, invite_id, coach_level, coach_level_sent, can_edit FROM p2_contact ORDER BY device_id", 9),
        )
        assertEquals(
            listOf(listOf("0", "Oatmeal", "300.0", null), listOf("1", "Soup", "300.0", null)),
            rows(driver, "SELECT seq, name, kcal, entry_uid FROM p2_student_item ORDER BY seq", 4),
        )
        assertEquals(
            listOf(listOf("1", "Rice", "150.0", "195.0", "11111111-2222-3333-4444-555555555555", null, "1", "b-1", null)),
            rows(driver, "SELECT id, description, grams, kcal, uid, author, edited, batch_uid, added_by FROM diary_entry", 9),
        )
        for (table in listOf("p2_edit_sent", "p2_edit_group", "p2_edit_applied")) {
            assertEquals("0", rows(driver, "SELECT count(*) FROM $table", 1).single()[0], table)
        }
        for (index in listOf("idx_p2_edit_sent_day", "idx_p2_edit_sent_batch", "idx_p2_edit_applied_day", "idx_p2_edit_applied_batch")) {
            assertEquals("1", rows(driver, "SELECT count(*) FROM sqlite_master WHERE type = 'index' AND name = '$index'", 1).single()[0], index)
        }
    }

    @Test
    fun theAppWorksOnTheMigratedData() {
        version20Database("old.db")
        val driver = open("old.db")
        val core = NutriCore(createDatabase(driver), null, MutableClock(), { TimeZone.UTC })

        val anna = assertNotNull(core.p2.sync.contact("anna", ContactRole.STUDENT))
        assertEquals(AccessLevel.FULL, anna.level)
        assertFalse(anna.mayEdit, "the full diary alone does not allow editing")
        assertFalse(assertNotNull(core.p2.sharing.coach()).mayEdit)
        // The student's day shows as before; its entries have no names here, so nothing can be changed.
        val day = assertNotNull(core.p2.edits.day("anna", LocalDate(2026, 12, 20)))
        assertEquals(listOf("Oatmeal", "Soup"), day.lines.map { it.entry.description })
        assertTrue(day.lines.all { it.entry.uid.isEmpty() && !it.sending })
        assertNull(core.p2.edits.delete("anna", day.lines.map { it.entry }))
        val own = core.diary.day(LocalDate(2026, 12, 20)).single()
        assertNull(own.addedBy)
        assertTrue(own.edited)

        // When the student allows it later, a change is kept until it is sent, and goes with the contact.
        val q = core.database.p2Queries
        q.setCanEdit(1, "anna", "student")
        assertTrue(assertNotNull(core.p2.sync.contact("anna", ContactRole.STUDENT)).mayEdit)
        assertNotNull(core.p2.edits.save("anna", core.p2.edits.newEntry(LocalDate(2026, 12, 20), com.nutritrack.shared.diary.model.Meal.DINNER),
            com.nutritrack.shared.diary.DiaryService.EntryEdit(values = com.nutritrack.shared.food.model.Nutrients(100.0, null, null, null))))
        assertEquals("1", rows(driver, "SELECT count(*) FROM p2_edit_sent WHERE student_id = 'anna' AND state = 'staged'", 1).single()[0])
        q.deleteContact("anna", "student")
        assertEquals("0", rows(driver, "SELECT count(*) FROM p2_edit_sent", 1).single()[0])
    }
}
