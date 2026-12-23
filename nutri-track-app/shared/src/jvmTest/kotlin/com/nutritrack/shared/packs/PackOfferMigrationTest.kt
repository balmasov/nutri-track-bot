package com.nutritrack.shared.packs

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.DriverFactory
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.support.MutableClock
import kotlinx.datetime.TimeZone
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The fifteenth migration (schema 15 → 16, `migrations/15.sqm`), run for real on the committed snapshot
 * `databases/15.db`: a phone that was in use before the app remembered its offers of the databases.
 */
class PackOfferMigrationTest {
    private val folder: File = Files.createTempDirectory("nutritrack-migration").toFile()
    private val drivers = mutableListOf<SqlDriver>()

    @AfterTest
    fun cleanUp() {
        drivers.forEach { runCatching { it.close() } }
        folder.deleteRecursively()
    }

    private fun version15Database(name: String) {
        val snapshot = File(System.getProperty("nutritrack.app.root"), "shared/src/commonMain/sqldelight/databases/15.db")
        assertTrue(snapshot.isFile, "The schema snapshot of version 15 is missing: $snapshot")
        val file = File(folder, name)
        snapshot.copyTo(file)
        DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}").use { connection ->
            connection.createStatement().use { s ->
                s.execute("PRAGMA user_version = 15")
                // What a phone in use has: its state row, and the basic pack that came inside the app.
                s.execute("INSERT INTO app_state (id, onboarded_at) VALUES (1, 1000)")
                s.execute("INSERT INTO bundled_pack VALUES ('generic', '2026-12-23.1', 2000)")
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
    fun anUpdatedPhoneKeepsItsDataAndStartsWithNoOfferMade() {
        version15Database("old.db")
        val driver = open("old.db")
        assertEquals("16", rows(driver, "PRAGMA user_version", 1).single()[0])
        assertEquals(NutriDatabase.Schema.version.toString(), rows(driver, "PRAGMA user_version", 1).single()[0])
        assertEquals(listOf(listOf("1000")), rows(driver, "SELECT onboarded_at FROM app_state", 1))
        assertEquals(listOf(listOf("generic", "2026-12-23.1")), rows(driver, "SELECT name, version FROM bundled_pack", 2))
        assertEquals(emptyList(), rows(driver, "SELECT id FROM pack_offer", 1))

        // The memory works on the migrated database: the first scan is offered once.
        val clock = MutableClock()
        val core = NutriCore(createDatabase(driver), null, clock, { TimeZone.UTC })
        val offers = PackOffers(core.database, clock, { true }, { false })
        assertEquals(PackOfferMemory(), offers.memory())
        assertTrue(offers.onFirstScan())
        assertEquals(PackOfferMemory(1, clock.now(), clock.now()), offers.memory())
        assertEquals(listOf(listOf("1", "1")), rows(driver, "SELECT id, times FROM pack_offer", 2))
    }

    @Test
    fun theMigratedSchemaIsTheSchemaOfANewInstall() {
        version15Database("old.db")
        val migrated = open("old.db")
        val fresh = open("new.db")
        assertEquals(rows(fresh, "PRAGMA table_info(pack_offer)", 6), rows(migrated, "PRAGMA table_info(pack_offer)", 6))
        assertEquals(4, rows(migrated, "PRAGMA table_info(pack_offer)", 6).size)
        // Only one row can exist.
        migrated.execute(null, "INSERT INTO pack_offer (id) VALUES (1)", 0)
        assertTrue(runCatching { migrated.execute(null, "INSERT INTO pack_offer (id) VALUES (2)", 0) }.isFailure)
    }
}
