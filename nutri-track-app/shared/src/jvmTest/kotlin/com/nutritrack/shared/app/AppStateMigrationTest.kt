package com.nutritrack.shared.app

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.barcode.BarcodeLookupService
import com.nutritrack.shared.data.DriverFactory
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.packs.PacksState
import com.nutritrack.shared.support.FakeServer
import com.nutritrack.shared.support.MutableClock
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * The first migration of the app's database (schema 1 → 2, `migrations/1.sqm`), run for real: a database as stage 1
 * of the app left it (the committed snapshot `databases/1.db` plus data) is opened by the driver of today.
 */
class AppStateMigrationTest {
    private val folder: File = Files.createTempDirectory("nutritrack-migration").toFile()
    private val drivers = mutableListOf<SqlDriver>()

    @AfterTest
    fun cleanUp() {
        drivers.forEach { runCatching { it.close() } }
        folder.deleteRecursively()
    }

    /** A stage 1 database file with one food, one diary entry, a remembered barcode and, if given, the app state. */
    private fun stage1Database(name: String, offLookupEnabled: Int?) {
        val snapshot = File(System.getProperty("nutritrack.app.root"), "shared/src/commonMain/sqldelight/databases/1.db")
        assertTrue(snapshot.isFile, "The schema snapshot of version 1 is missing: $snapshot")
        val file = File(folder, name)
        snapshot.copyTo(file)
        DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}").use { connection ->
            connection.createStatement().use { s ->
                s.execute("PRAGMA user_version = 1")
                if (offLookupEnabled != null) {
                    s.execute(
                        "INSERT INTO app_state (id, onboarded_at, goal_prompted_at, off_notice_shown_at, off_lookup_enabled, " +
                            "theme, offsite_offered_at) VALUES (1, 1000, 2000, 3000, $offLookupEnabled, 'dark', 4000)",
                    )
                }
                s.execute(
                    "INSERT INTO food (id, source, source_ref, name_en, search_name, state, kcal_100g, confidence, is_generic) " +
                        "VALUES (2, 'fdc_sr_legacy', '168878', 'Rice, white, cooked', 'rice white cooked', 'cooked', 130.0, 4, 1)",
                )
                s.execute(
                    "INSERT INTO diary_entry (id, local_date, meal, food_id, description, grams, kcal, source, batch_id, created_at) " +
                        "VALUES (1, '2026-12-01', 'lunch', 2, 'Rice, white, cooked', 150.0, 195.0, 'fdc_sr_legacy', 1, 5000)",
                )
                s.execute(
                    "INSERT INTO barcode_request (gtin, first_requested_at, last_requested_at, request_count, off_live_checked_at) " +
                        "VALUES ('4006381333931', 1, 2, 3, 2)",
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

    private fun names(driver: SqlDriver, type: String): List<String> =
        rows(driver, "SELECT name FROM sqlite_master WHERE type = '$type' AND name NOT LIKE 'sqlite_%' ORDER BY name", 1).map { it[0]!! }

    @Test
    fun aUserWhoHadTheBarcodeLookupOnStaysOnline() {
        stage1Database("on.db", offLookupEnabled = 1)
        val core = NutriCore(createDatabase(open("on.db")))
        val state = core.appState.get()
        assertEquals(FoodMode.ONLINE, state.foodMode)
        // everything else of the row came across
        assertEquals(Instant.fromEpochMilliseconds(1000), state.onboardedAt)
        assertEquals(Instant.fromEpochMilliseconds(2000), state.goalPromptedAt)
        assertEquals(Instant.fromEpochMilliseconds(3000), state.offNoticeShownAt)
        assertEquals(ThemeSetting.DARK, state.theme)
        assertEquals(Instant.fromEpochMilliseconds(4000), state.offsiteOfferedAt)
    }

    @Test
    fun aUserWhoHadTheBarcodeLookupOffStartsInOfflineOnlyMode() {
        stage1Database("off.db", offLookupEnabled = 0)
        val core = NutriCore(createDatabase(open("off.db")))
        assertEquals(FoodMode.OFFLINE_ONLY, core.appState.get().foodMode)
        assertEquals(ThemeSetting.DARK, core.appState.get().theme)
        core.appState.setFoodMode(FoodMode.ONLINE) // and the new column takes both values
        assertEquals(FoodMode.ONLINE, core.appState.get().foodMode)
    }

    @Test
    fun aDatabaseWithoutAnAppStateRowGetsTheDefault() {
        stage1Database("fresh.db", offLookupEnabled = null)
        val core = NutriCore(createDatabase(open("fresh.db")))
        assertEquals(AppState.DEFAULT, core.appState.get())
        core.appState.setFoodMode(FoodMode.OFFLINE_ONLY)
        assertTrue(core.appState.get().offlineOnly)
    }

    @Test
    fun theUsersDataIsKeptAndTheNewTablesWork() = runTest {
        stage1Database("data.db", offLookupEnabled = 1)
        val driver = open("data.db")
        // Every migration since stage 1 has run (1.sqm of this stage, and those that came after it).
        assertEquals(NutriDatabase.Schema.version.toString(), rows(driver, "PRAGMA user_version", 1).single()[0])
        assertEquals(emptyList(), rows(driver, "PRAGMA foreign_key_check", 4))

        val server = FakeServer()
        val core = NutriCore(createDatabase(driver), server.access(), MutableClock())
        assertEquals("Rice, white, cooked", core.foods.findById(2)?.name)
        val entry = core.diary.day(LocalDate.parse("2026-12-01")).single()
        assertEquals(2, entry.foodId)
        assertEquals(195.0, entry.kcal)

        // The barcode cache starts empty: the barcode the old app gave up on is asked from our server.
        assertEquals("0", rows(driver, "SELECT count(*) FROM barcode_request", 1).single()[0])
        assertIs<BarcodeLookupService.NotFound>(core.barcodes.lookup("4006381333931"))
        assertEquals(listOf("/api/app/v1/barcodes/4006381333931"), server.paths)
        assertEquals("1", rows(driver, "SELECT count(*) FROM barcode_request WHERE server_unknown_at IS NOT NULL", 1).single()[0])

        // Pack tables and food stubs.
        assertEquals(PacksState.EMPTY.packs, core.packs.refresh().packs)
        core.packs.setWifiOnly(com.nutritrack.shared.packs.PackKind.GENERIC, true)
        assertTrue(core.packs.refresh().packs.first().wifiOnly)
        core.serverFoods.storeStub(FakeServer.food(30, "Lentils, raw", 352.0))
        assertEquals(com.nutritrack.shared.data.ServerFoodStore.Local.STUB, core.serverFoods.local(30))
    }

    @Test
    fun theMigratedSchemaIsTheSchemaOfANewInstall() {
        stage1Database("old.db", offLookupEnabled = 0)
        val migrated = open("old.db")
        val fresh = open("new.db") // created by the schema of today
        assertEquals(NutriDatabase.Schema.version.toString(), rows(fresh, "PRAGMA user_version", 1).single()[0])

        val tables = names(fresh, "table")
        assertEquals(tables, names(migrated, "table"))
        assertTrue(tables.containsAll(listOf("installed_pack", "pack_setting", "pack_manifest", "food_stub")))
        for (table in tables) {
            // cid, name, type, notnull, default, pk
            assertEquals(rows(fresh, "PRAGMA table_info($table)", 6), rows(migrated, "PRAGMA table_info($table)", 6), table)
            // referenced table, from, to, on update, on delete
            val keys = "SELECT \"table\", \"from\", \"to\", on_update, on_delete FROM pragma_foreign_key_list('$table') ORDER BY 1, 2"
            assertEquals(rows(fresh, keys, 5), rows(migrated, keys, 5), "foreign keys of $table")
        }
        val indexes = names(fresh, "index")
        assertEquals(indexes, names(migrated, "index"))
        assertTrue(
            indexes.containsAll(
                listOf("idx_food_superseded", "idx_food_barcode_food", "idx_food_barcode_user_food", "idx_saved_meal_item_food",
                    "idx_diary_entry_food", "idx_recipe_ingredient_food"),
            ),
        )
        for (index in indexes) {
            val columns = "SELECT name FROM pragma_index_info('$index') ORDER BY seqno"
            assertEquals(rows(fresh, columns, 1), rows(migrated, columns, 1), index)
        }
        assertEquals(names(fresh, "trigger"), names(migrated, "trigger"))
        // The CHECK of the new column is there too: it is not in table_info.
        val check = runCatching { migrated.execute(null, "UPDATE app_state SET food_mode = 'mesh'", 0).value }
        assertTrue(check.isFailure, "food_mode accepts any text")
    }

    @Test
    fun openingAgainDoesNotMigrateTwice() {
        stage1Database("twice.db", offLookupEnabled = 0)
        val first = open("twice.db")
        NutriCore(createDatabase(first)).appState.setFoodMode(FoodMode.ONLINE)
        first.close()
        val again = NutriCore(createDatabase(open("twice.db")))
        assertEquals(FoodMode.ONLINE, again.appState.get().foodMode)
        assertEquals("Rice, white, cooked", again.foods.findById(2)?.name)
    }
}
