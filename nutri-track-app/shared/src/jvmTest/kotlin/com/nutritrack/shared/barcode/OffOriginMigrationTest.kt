package com.nutritrack.shared.barcode

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.DriverFactory
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.support.MutableClock
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The seventh migration (schema 7 → 8, `migrations/7.sqm`), run for real on the committed snapshot `databases/7.db`:
 * a product typed from its label before keeps its barcode and has no origin (it is not from Open Food Facts).
 */
class OffOriginMigrationTest {
    private val folder: File = Files.createTempDirectory("nutritrack-migration").toFile()
    private val drivers = mutableListOf<SqlDriver>()

    @AfterTest
    fun cleanUp() {
        drivers.forEach { runCatching { it.close() } }
        folder.deleteRecursively()
    }

    private fun version7Database(name: String) {
        val snapshot = File(System.getProperty("nutritrack.app.root"), "shared/src/commonMain/sqldelight/databases/7.db")
        assertTrue(snapshot.isFile, "The schema snapshot of version 7 is missing: $snapshot")
        val file = File(folder, name)
        snapshot.copyTo(file)
        DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}").use { connection ->
            connection.createStatement().use { s ->
                s.execute("PRAGMA user_version = 7")
                s.execute(
                    "INSERT INTO food (id, source, source_ref, name_en, search_name, state, kcal_100g, confidence, is_generic) " +
                        "VALUES (1000000000000, 'user', 'user:1000000000000', 'Trail mix', 'trail mix', 'as_sold', 480.0, 1, 0)",
                )
                s.execute("INSERT INTO food_barcode_user (gtin, food_id, user_confirmed, created_at) VALUES ('0012345678905', 1000000000000, 0, 9500)")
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
    fun aProductTypedFromItsLabelHasNoOrigin() {
        version7Database("old.db")
        val driver = open("old.db")
        assertEquals(NutriDatabase.Schema.version.toString(), rows(driver, "PRAGMA user_version", 1).single()[0])
        assertEquals(listOf(listOf("0012345678905", null)), rows(driver, "SELECT gtin, origin FROM food_barcode_user", 2))
        val mine = NutriCore(createDatabase(driver), null, MutableClock()).myProducts.list().single()
        assertEquals("0012345678905", mine.gtin)
        assertFalse(mine.fromOpenFoodFacts)
    }

    @Test
    fun theMigratedSchemaIsTheSchemaOfANewInstall() {
        version7Database("old.db")
        val migrated = open("old.db")
        val fresh = open("new.db")
        assertEquals(rows(fresh, "PRAGMA table_info(food_barcode_user)", 6), rows(migrated, "PRAGMA table_info(food_barcode_user)", 6))
    }
}
