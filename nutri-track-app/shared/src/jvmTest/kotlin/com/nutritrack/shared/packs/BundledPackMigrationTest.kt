package com.nutritrack.shared.packs

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.DriverFactory
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.TestFoods
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The fourteenth migration (schema 14 → 15, `migrations/14.sqm`), run for real on the committed snapshot
 * `databases/14.db`: a phone that was in use before the basic pack came inside the app. The app that is updated
 * keeps a basic pack that is as new as its own, replaces an older one, and gives one to a phone that had none.
 */
class BundledPackMigrationTest {
    private val folder: File = Files.createTempDirectory("nutritrack-migration").toFile()
    private val work: File = Files.createTempDirectory("nutritrack-fixtures").toFile()
    private val drivers = mutableListOf<SqlDriver>()

    @AfterTest
    fun cleanUp() {
        drivers.forEach { runCatching { it.close() } }
        folder.deleteRecursively()
        work.deleteRecursively()
    }

    /** @param installedBuiltAt the basic pack this phone downloaded, by its build time; null: it has none */
    private fun version14Database(name: String, installedBuiltAt: Long?) {
        val snapshot = File(System.getProperty("nutritrack.app.root"), "shared/src/commonMain/sqldelight/databases/14.db")
        assertTrue(snapshot.isFile, "The schema snapshot of version 14 is missing: $snapshot")
        val file = File(folder, name)
        snapshot.copyTo(file)
        DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}").use { connection ->
            connection.createStatement().use { s ->
                s.execute("PRAGMA user_version = 14")
                if (installedBuiltAt != null) {
                    s.execute(
                        "INSERT INTO food (id, source, source_ref, name_en, search_name, state, kcal_100g, confidence, is_generic) " +
                            "VALUES (1, 'fdc_sr_legacy', '1', 'Rice from the download', 'rice from the download', 'raw', 365.0, 1, 1)",
                    )
                    s.execute(
                        "INSERT INTO installed_pack VALUES ('generic', 'downloaded', $installedBuiltAt, 9500, 1000, '{\"food\":1}', " +
                            "'{}', 'CC0-1.0', 'url', 'notice', 'USDA FoodData Central')",
                    )
                }
            }
        }
    }

    private fun open(name: String): SqlDriver = DriverFactory(folder.absolutePath).createDriver(name).also { drivers.add(it) }

    private fun core(driver: SqlDriver) = NutriCore(
        createDatabase(driver), null, MutableClock(), { TimeZone.UTC },
        packStorage = PackStorage(PackFiles(File(folder, "packs").absolutePath), DriverFactory()::openPack),
    )

    private fun rows(driver: SqlDriver, sql: String, columns: Int): List<List<String?>> =
        driver.executeQuery(null, sql, { cursor ->
            val result = ArrayList<List<String?>>()
            while (cursor.next().value) result.add((0 until columns).map { cursor.getString(it) })
            QueryResult.Value(result)
        }, 0).value

    private fun bundled() = PackFixture(PackKind.GENERIC, "2026-12-20.1", builtAt = BUNDLED_BUILT_AT).build(work) {
        foods.transaction {
            food(TestFoods.food(1, "Rice from the app", FoodSource.FDC_SR_LEGACY, PrepState.RAW, Nutrients(366.0, null, null, null), null))
        }
    }.bundled()

    private fun rice(driver: SqlDriver) = rows(driver, "SELECT name_en FROM food WHERE id = 1", 1).singleOrNull()?.get(0)

    @Test
    fun aPhoneWithoutTheBasicPackGetsTheOneInTheApp() = runTest {
        version14Database("old.db", installedBuiltAt = null)
        val driver = open("old.db")
        assertEquals(NutriDatabase.Schema.version.toString(), rows(driver, "PRAGMA user_version", 1).single()[0])
        assertEquals(emptyList(), rows(driver, "SELECT name FROM bundled_pack", 1))

        assertTrue(core(driver).packs.installBundled(bundled()))

        assertEquals("Rice from the app", rice(driver))
        assertEquals(listOf(listOf("generic", "2026-12-20.1")), rows(driver, "SELECT name, version FROM bundled_pack", 2))
    }

    @Test
    fun aPhoneWithAnOlderBasicPackGetsTheNewerOneOfTheApp() = runTest {
        version14Database("old.db", installedBuiltAt = BUNDLED_BUILT_AT - 1)
        val driver = open("old.db")

        assertTrue(core(driver).packs.installBundled(bundled()))

        assertEquals("Rice from the app", rice(driver))
        assertEquals(listOf(listOf("2026-12-20.1")), rows(driver, "SELECT version FROM installed_pack", 1))
    }

    @Test
    fun aPhoneWithABasicPackThatIsAsNewKeepsIt() = runTest {
        version14Database("old.db", installedBuiltAt = BUNDLED_BUILT_AT)
        val driver = open("old.db")

        assertFalse(core(driver).packs.installBundled(bundled()))

        assertEquals("Rice from the download", rice(driver))
        assertEquals(listOf(listOf("downloaded")), rows(driver, "SELECT version FROM installed_pack", 1))
        // The version is noted all the same: deleting the pack later does not bring this one in.
        assertEquals(listOf(listOf("2026-12-20.1")), rows(driver, "SELECT version FROM bundled_pack", 1))
    }

    @Test
    fun theMigratedSchemaIsTheSchemaOfANewInstall() {
        version14Database("old.db", installedBuiltAt = null)
        val migrated = open("old.db")
        val fresh = open("new.db")
        assertEquals(rows(fresh, "PRAGMA table_info(bundled_pack)", 6), rows(migrated, "PRAGMA table_info(bundled_pack)", 6))
        assertEquals(3, rows(migrated, "PRAGMA table_info(bundled_pack)", 6).size)
    }

    private companion object {
        const val BUNDLED_BUILT_AT = 1_797_736_300_000L
    }
}
