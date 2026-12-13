package com.nutritrack.shared.contract

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.nutritrack.shared.packs.PackImporter
import com.nutritrack.shared.packs.PackKind
import com.nutritrack.shared.support.inMemoryDriver
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * An offline pack is a SQLite file with the app's reference-food tables; the server builds it from its one copy of
 * the schema (`nutri-track-bot/src/main/resources/packs/pack-schema.sql`). This is the app's half of the drift
 * check (the server's `PackSchemaTest` is the other): the tables the importer reads must be, column by column,
 * the tables of the app's own database.
 *
 * Skipped when the server part is not in the checkout (see [ServerFiles]).
 */
class PackSchemaDriftTest {
    private fun rows(driver: SqlDriver, sql: String, columns: Int): List<List<String?>> =
        driver.executeQuery(null, sql, { cursor ->
            val result = ArrayList<List<String?>>()
            while (cursor.next().value) result.add((0 until columns).map { cursor.getString(it) })
            QueryResult.Value(result)
        }, 0).value

    /** A database made from the server's schema file. */
    private fun packDatabase(): SqlDriver {
        val sql = ServerFiles.packSchema().readLines().joinToString("\n") { it.substringBefore("--") }
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        sql.split(';').map { it.trim() }.filter { it.isNotEmpty() }.forEach { driver.execute(null, it, 0) }
        return driver
    }

    @Test
    fun everyTableOfAPackIsTheAppsTable() {
        val pack = packDatabase()
        val app = inMemoryDriver()
        val tables = PackKind.entries.flatMap(PackImporter::tablesOf).distinct()
        assertEquals(
            (tables + "pack_meta").sorted(),
            rows(pack, "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' ORDER BY name", 1).map { it[0] },
            "the tables of a pack",
        )
        for (table in tables) {
            // cid, name, type, notnull, default, pk: names, order and types, as the importer reads them by position
            assertEquals(rows(app, "PRAGMA table_info($table)", 6), rows(pack, "PRAGMA table_info($table)", 6), table)
        }
        pack.close()
        app.close()
    }

    @Test
    fun packMetaHasWhatTheImporterReads() {
        val pack = packDatabase()
        assertEquals(
            listOf("name", "version", "built_at", "source_releases", "row_counts", "licence", "licence_url", "licence_notice",
                "attribution", "min_app_schema_version"),
            rows(pack, "PRAGMA table_info(pack_meta)", 2).map { it[1] },
        )
        // And the importer really reads a row of it.
        pack.execute(
            null,
            "INSERT INTO pack_meta VALUES ('generic', '2026-12-13.1', 1765595500000, '{}', '{\"food\":2}', 'CC0-1.0', 'url', 'notice', 'USDA', 1)",
            0,
        )
        val meta = PackImporter.meta(pack)
        assertEquals("generic", meta.name)
        assertEquals("2026-12-13.1", meta.version)
        assertEquals(1765595500000, meta.builtAt)
        assertEquals(1L, meta.minAppSchemaVersion)
        assertEquals(mapOf("food" to 2L), PackImporter.rowCounts(meta.rowCounts))
        pack.close()
    }
}
