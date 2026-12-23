package com.nutritrack.shared.direct

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.app.FoodMode
import com.nutritrack.shared.data.DriverFactory
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.OffProduct
import com.nutritrack.shared.support.MutableClock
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
 * The sixteenth migration (schema 16 → 17, `migrations/16.sqm`), run for real on the committed snapshot
 * `databases/16.db`: a phone that was in use before the app could ask Open Food Facts itself.
 */
class DirectLookupMigrationTest {
    private val folder: File = Files.createTempDirectory("nutritrack-migration").toFile()
    private val drivers = mutableListOf<SqlDriver>()

    @AfterTest
    fun cleanUp() {
        drivers.forEach { runCatching { it.close() } }
        folder.deleteRecursively()
    }

    private fun version16Database(name: String, mode: String = "online") {
        val snapshot = File(System.getProperty("nutritrack.app.root"), "shared/src/commonMain/sqldelight/databases/16.db")
        assertTrue(snapshot.isFile, "The schema snapshot of version 16 is missing: $snapshot")
        val file = File(folder, name)
        snapshot.copyTo(file)
        DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}").use { connection ->
            connection.createStatement().use { s ->
                s.execute("PRAGMA user_version = 16")
                // What a phone in use has: its state row with a mode and a theme, a product our server once answered
                // with, and what it remembers about the offer of the databases.
                s.execute("INSERT INTO app_state (id, onboarded_at, food_mode, theme) VALUES (1, 1000, '$mode', 'dark')")
                s.execute(
                    "INSERT INTO off_product (code, product_name, kcal_100g, origin, fetched_at) VALUES ('70000000031', 'Test oat bites', 400.0, 'api', 5000)",
                )
                s.execute("INSERT INTO pack_offer (id, times, last_at) VALUES (1, 2, 3000)")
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
    fun anUpdatedPhoneKeepsItsDataAndGetsTheSwitchOnAndNoNoticeShown() {
        version16Database("old.db")
        val driver = open("old.db")
        // Whatever the newest schema is: later migrations run on top of this one.
        assertEquals(NutriDatabase.Schema.version.toString(), rows(driver, "PRAGMA user_version", 1).single()[0])
        assertEquals(
            listOf(listOf("1000", "online", "dark", "1", null)),
            rows(driver, "SELECT onboarded_at, food_mode, theme, direct_lookup, direct_notice_shown_at FROM app_state", 5),
        )
        assertEquals(listOf(listOf("2", "3000")), rows(driver, "SELECT times, last_at FROM pack_offer", 2))
        assertEquals(emptyList(), rows(driver, "SELECT code FROM off_direct", 1))

        val clock = MutableClock()
        val core = NutriCore(createDatabase(driver), null, clock, { TimeZone.UTC })
        val state = core.appState.get()
        assertTrue(state.directLookup, "on by default, as for a new install")
        assertNull(state.directNoticeShownAt)
        assertEquals(FoodMode.ONLINE, state.foodMode)

        // The product the phone had is an ordinary one; one that is read directly from now on is marked.
        assertFalse(assertNotNull(core.offProducts.find("70000000031")).direct)
        core.offProducts.storeDirect(OffProduct("4006381333931", "Muesli", null, Nutrients(370.0, 9.0, 6.0, 60.0), null, null, null, null, "api", null))
        assertTrue(assertNotNull(core.offProducts.find("4006381333931")).direct)
        assertEquals(listOf(listOf("4006381333931")), rows(driver, "SELECT code FROM off_direct", 1))

        // The settings work on the migrated database.
        core.appState.setDirectLookup(false)
        core.appState.markDirectNoticeShown()
        assertEquals(listOf(listOf("0", clock.now().toEpochMilliseconds().toString())), rows(driver, "SELECT direct_lookup, direct_notice_shown_at FROM app_state", 2))
    }

    @Test
    fun anOfflineOnlyPhoneStaysOfflineOnly() {
        version16Database("offline.db", mode = "offline_only")
        val core = NutriCore(createDatabase(open("offline.db")), null, MutableClock(), { TimeZone.UTC })
        assertTrue(core.appState.get().offlineOnly)
        assertFalse(core.directLookup.allowed())
    }

    @Test
    fun theMigratedSchemaIsTheSchemaOfANewInstall() {
        version16Database("old.db")
        val migrated = open("old.db")
        val fresh = open("new.db")
        for (table in listOf("app_state", "off_direct", "off_product")) {
            assertEquals(rows(fresh, "PRAGMA table_info($table)", 6), rows(migrated, "PRAGMA table_info($table)", 6), table)
        }
        assertEquals(2, rows(migrated, "PRAGMA table_info(off_direct)", 6).size)
        assertEquals(
            listOf("direct_lookup", "direct_notice_shown_at"),
            rows(migrated, "PRAGMA table_info(app_state)", 6).map { it[1] }.takeLast(2),
        )
    }
}
