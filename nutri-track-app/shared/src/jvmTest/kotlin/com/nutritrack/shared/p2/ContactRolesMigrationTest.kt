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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The nineteenth migration (schema 19 → 20, `migrations/19.sqm`), run for real on the committed snapshot
 * `databases/19.db` with foreign keys on, as on a phone: the contacts become connections (a phone and its role),
 * and everything that hung on a contact is still there afterwards.
 */
class ContactRolesMigrationTest {
    private val folder: File = Files.createTempDirectory("nutritrack-migration").toFile()
    private val drivers = mutableListOf<SqlDriver>()

    @AfterTest
    fun cleanUp() {
        drivers.forEach { runCatching { it.close() } }
        folder.deleteRecursively()
    }

    private fun key(n: Int) = "X'" + n.toString(16).padStart(2, '0').repeat(32) + "'"

    /**
     * A phone of before: a coach with two students whose days it holds, and itself the student of another coach, to
     * whom it sent its own days. One plans answer and three waiting messages.
     */
    private fun version19Database(name: String) {
        val snapshot = File(System.getProperty("nutritrack.app.root"), "shared/src/commonMain/sqldelight/databases/19.db")
        assertTrue(snapshot.isFile, "The schema snapshot of version 19 is missing: $snapshot")
        val file = File(folder, name)
        snapshot.copyTo(file)
        DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}").use { connection ->
            connection.createStatement().use { s ->
                s.execute("PRAGMA foreign_keys = ON")
                s.execute("PRAGMA user_version = 19")
                s.execute("INSERT INTO app_state (id, onboarded_at, food_mode, theme) VALUES (1, 1000, 'online', 'dark')")
                fun contact(id: String, role: String, who: String, level: String, state: String, n: Int) = s.execute(
                    "INSERT INTO p2_contact (device_id, role, name, sign_key, box_key, level, recipes, state, since, state_at, " +
                        "state_sent, last_received_at, last_sent_at, invite_id) VALUES ('$id', '$role', '$who', ${key(n)}, " +
                        "${key(n + 1)}, '$level', 0, '$state', 100, 200, 300, 400, 500, 'inv-$id')",
                )
                contact("anna", "student", "Anna", "full", "active", 1)
                contact("boris", "student", "Boris", "totals", "stopped", 3)
                contact("olga", "coach", "Olga", "totals", "active", 5)
                for ((id, date, kcal, items) in listOf(
                    listOf("anna", "2026-12-20", "1500.0", "1"), listOf("anna", "2026-12-21", "1700.0", "1"), listOf("boris", "2026-12-21", "2100.0", "0"),
                )) {
                    s.execute(
                        "INSERT INTO p2_student_day (device_id, local_date, kcal, protein, fat, carbs, incomplete, entries, has_items, sent_at, " +
                            "received_at) VALUES ('$id', '$date', $kcal, 90.0, 50.0, 160.0, 0, 2, $items, 600, 700)",
                    )
                }
                for ((date, seq, food) in listOf(listOf("2026-12-20", "0", "Oatmeal"), listOf("2026-12-20", "1", "Soup"), listOf("2026-12-21", "0", "Rice"))) {
                    s.execute(
                        "INSERT INTO p2_student_item (device_id, local_date, seq, meal, name, grams, kcal, protein, fat, carbs, logged_at) " +
                            "VALUES ('anna', '$date', $seq, 'lunch', '$food', 200.0, 300.0, 10.0, 5.0, 40.0, 650)",
                    )
                }
                s.execute("INSERT INTO p2_plans_answer (device_id, answered_at, pending) VALUES ('anna', 800, 1)")
                s.execute("INSERT INTO p2_day_sent (device_id, local_date, digest, sent_at) VALUES ('olga', '2026-12-20', 'd1', 900)")
                s.execute("INSERT INTO p2_day_sent (device_id, local_date, digest, sent_at) VALUES ('olga', '2026-12-21', 'd2', 901)")
                for ((id, to, type) in listOf(listOf("m1", "anna", "plan"), listOf("m2", "olga", "day_sync"), listOf("m3", "my-tablet", "own_rows"))) {
                    s.execute(
                        "INSERT INTO p2_outbox (message_id, recipient, type, wire, created_at, next_attempt_at) VALUES ('$id', '$to', '$type', X'00', 1, 1)",
                    )
                }
                s.execute(
                    "INSERT INTO p2_plan (plan_id, contact_id, role, name, draft_version, sent_version, sent_at, received_version, received_at, " +
                        "created_at, updated_at) VALUES ('p1', 'anna', 'coach', 'December', NULL, 1, 10, 1, 11, 9, 10)",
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
    fun everyContactKeepsItsRoleAndWhatHungOnIt() {
        version19Database("old.db")
        val driver = open("old.db")
        assertEquals(NutriDatabase.Schema.version.toString(), rows(driver, "PRAGMA user_version", 1).single()[0])
        assertTrue(NutriDatabase.Schema.version >= 20)
        assertTrue(rows(driver, "PRAGMA foreign_key_check", 1).isEmpty(), "no row points at nothing")

        assertEquals(
            listOf(
                listOf("anna", "student", "Anna", "full", "active", "100", "200", "300", "400", "500", "inv-anna", "plans_only", "0"),
                listOf("boris", "student", "Boris", "totals", "stopped", "100", "200", "300", "400", "500", "inv-boris", "plans_only", "0"),
                listOf("olga", "coach", "Olga", "totals", "active", "100", "200", "300", "400", "500", "inv-olga", "plans_only", "0"),
            ),
            rows(
                driver,
                "SELECT device_id, role, name, level, state, since, state_at, state_sent, last_received_at, last_sent_at, invite_id, " +
                    "coach_level, coach_level_sent FROM p2_contact ORDER BY device_id",
                13,
            ),
        )
        assertEquals("0101", rows(driver, "SELECT hex(substr(sign_key, 1, 2)) FROM p2_contact WHERE device_id = 'anna'", 1).single()[0])
        assertEquals(
            listOf(
                listOf("anna", "student", "2026-12-20", "1500.0", "1", "600", "700"),
                listOf("anna", "student", "2026-12-21", "1700.0", "1", "600", "700"),
                listOf("boris", "student", "2026-12-21", "2100.0", "0", "600", "700"),
            ),
            rows(driver, "SELECT device_id, role, local_date, kcal, has_items, sent_at, received_at FROM p2_student_day ORDER BY device_id, local_date", 7),
        )
        assertEquals(
            listOf(listOf("anna", "student", "2026-12-20", "0", "Oatmeal"), listOf("anna", "student", "2026-12-20", "1", "Soup"), listOf("anna", "student", "2026-12-21", "0", "Rice")),
            rows(driver, "SELECT device_id, role, local_date, seq, name FROM p2_student_item ORDER BY local_date, seq", 5),
        )
        assertEquals(listOf(listOf("anna", "student", "800", "1")), rows(driver, "SELECT device_id, role, answered_at, pending FROM p2_plans_answer", 4))
        // What this phone sent its coach is remembered, so the next sync is not a complete one.
        assertEquals(
            listOf(listOf("olga", "coach", "2026-12-20", "d1", "900"), listOf("olga", "coach", "2026-12-21", "d2", "901")),
            rows(driver, "SELECT device_id, role, local_date, digest, sent_at FROM p2_day_sent ORDER BY local_date", 5),
        )
        // A waiting message belongs to the one connection its recipient had; one for an own phone to none.
        assertEquals(
            listOf(listOf("m1", "student"), listOf("m2", "coach"), listOf("m3", null)),
            rows(driver, "SELECT message_id, role FROM p2_outbox ORDER BY message_id", 2),
        )
        for (table in listOf("p2_student_item_old", "p2_student_day_old", "p2_plans_answer_old", "p2_contact_new", "p2_day_sent_new")) {
            assertEquals("0", rows(driver, "SELECT count(*) FROM sqlite_master WHERE name = '$table'", 1).single()[0], table)
        }
    }

    @Test
    fun theAppWorksOnTheMigratedContacts() {
        version19Database("old.db")
        val driver = open("old.db")
        val core = NutriCore(createDatabase(driver), null, MutableClock(), { TimeZone.UTC })

        assertEquals(listOf("Anna", "Boris", "Olga"), core.p2.sync.contacts().map { it.name })
        val anna = assertNotNull(core.p2.sync.contact("anna", ContactRole.STUDENT))
        assertEquals(AccessLevel.FULL, anna.level)
        assertEquals(AccessLevel.PLANS_ONLY, anna.coachLevel, "nothing of the coach's own diary is shared after the update")
        assertNull(core.p2.sync.contact("anna", ContactRole.COACH))
        assertEquals("Olga", core.p2.sharing.coach()?.name)
        val day = assertNotNull(core.p2.days.day("anna", LocalDate(2026, 12, 20)))
        assertEquals(listOf("Oatmeal", "Soup"), day.items?.map { it.name })
        assertEquals(2, core.p2.days.days("anna").size)
        assertNull(core.p2.days.day("boris", LocalDate(2026, 12, 21))?.items)
        assertEquals("p1", core.database.p2Queries.coachPlans("anna").executeAsList().single().plan_id)

        // The same phone can now be added in the other role, which the old key refused.
        val q = core.database.p2Queries
        q.upsertContact("anna", "coach", "Anna", ByteArray(32) { 1 }, ByteArray(32) { 2 }, "totals", 0, "active", 1, 1, 0, null, null, null)
        assertEquals(listOf(ContactRole.COACH, ContactRole.STUDENT), core.p2.sync.connections("anna").map { it.role })
        // Deleting a connection takes its days along (the foreign keys came back with the tables) and only its own.
        q.deleteContact("anna", "student")
        assertTrue(rows(driver, "SELECT 1 FROM p2_student_day WHERE device_id = 'anna'", 1).isEmpty())
        assertTrue(rows(driver, "SELECT 1 FROM p2_student_item WHERE device_id = 'anna'", 1).isEmpty())
        assertTrue(rows(driver, "SELECT 1 FROM p2_plans_answer", 1).isEmpty())
        assertEquals(1, rows(driver, "SELECT 1 FROM p2_student_day WHERE device_id = 'boris'", 1).size)
        assertEquals(listOf(ContactRole.COACH), core.p2.sync.connections("anna").map { it.role })
    }

    @Test
    fun aPhoneWithoutCoachFeaturesMigratesToo() {
        val snapshot = File(System.getProperty("nutritrack.app.root"), "shared/src/commonMain/sqldelight/databases/19.db")
        val file = File(folder, "plain.db")
        snapshot.copyTo(file)
        DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}").use { c -> c.createStatement().use { it.execute("PRAGMA user_version = 19") } }
        val driver = open("plain.db")
        assertEquals(NutriDatabase.Schema.version.toString(), rows(driver, "PRAGMA user_version", 1).single()[0])
        for (table in listOf("p2_contact", "p2_student_day", "p2_student_item", "p2_plans_answer", "p2_day_sent", "p2_outbox")) {
            assertEquals("0", rows(driver, "SELECT count(*) FROM $table", 1).single()[0], table)
        }
    }
}
