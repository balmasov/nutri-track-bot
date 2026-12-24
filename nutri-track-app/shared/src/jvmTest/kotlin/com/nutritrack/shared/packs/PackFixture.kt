package com.nutritrack.shared.packs

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.nutritrack.shared.data.ReferenceDataWriter
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.net.PackEntry
import com.nutritrack.shared.net.PackManifest
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.Properties
import java.util.zip.GZIPOutputStream
import kotlin.time.Instant

/**
 * A pack file for tests, built **with the app's own schema** (`NutriDatabase.Schema`), so it has exactly the tables
 * and columns the app reads, plus `pack_meta` as the server writes it. The rows are written the way the server
 * writes them: `energy_dense` by the server's threshold of 250 kcal.
 */
class PackFixture(
    val kind: PackKind,
    val version: String,
    private val minAppSchemaVersion: Int = 1,
    private val nameInFile: String = kind.id,
    private val versionInFile: String = version,
    private val builtAt: Long = BUILT_AT,
) {
    /** The gzipped file as the server publishes it. */
    lateinit var bytes: ByteArray
        private set
    lateinit var entry: PackEntry
        private set

    fun build(directory: File, fill: Content.() -> Unit): PackFixture {
        val file = File(directory, "fixture-${kind.id}-$version.sqlite").also { it.delete() }
        val driver = JdbcSqliteDriver("jdbc:sqlite:${file.absolutePath}", Properties().apply { put("foreign_keys", "true") }, NutriDatabase.Schema)
        val db = NutriDatabase(driver)
        Content(db, ReferenceDataWriter(db, SERVER_ENERGY_DENSE_KCAL)).fill()
        val counts = TABLES.associateWith { table ->
            driver.executeQuery(null, "SELECT count(*) FROM $table", { c -> c.next(); app.cash.sqldelight.db.QueryResult.Value(c.getLong(0)!!) }, 0).value
        }.filterValues { it > 0 }
        val countsJson = counts.entries.joinToString(",", "{", "}") { "\"${it.key}\":${it.value}" }
        driver.execute(null, PACK_META, 0)
        driver.execute(null, "INSERT INTO pack_meta VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", 10) {
            bindString(0, nameInFile)
            bindString(1, versionInFile)
            bindLong(2, builtAt)
            bindString(3, """{"fdc_sr_legacy":"FoodData_Central_sr_legacy_food_csv_2018-04.zip"}""")
            bindString(4, countsJson)
            bindString(5, if (kind == PackKind.OFF_US) "ODbL-1.0" else "CC0-1.0")
            bindString(6, "licence-url-of-$nameInFile")
            bindString(7, if (kind == PackKind.OFF_US) "Open Database License notice" else "Public domain notice")
            bindString(8, if (kind == PackKind.OFF_US) "© Open Food Facts contributors" else "USDA FoodData Central")
            bindLong(9, minAppSchemaVersion.toLong())
        }
        driver.close()

        val plain = file.readBytes()
        file.delete()
        bytes = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(plain) } }.toByteArray()
        entry = PackEntry(
            name = kind.id, version = version, path = "/api/app/v1/packs/${kind.id}/$version.sqlite.gz",
            builtAt = Instant.fromEpochMilliseconds(builtAt).toString(), size = bytes.size.toLong(), uncompressedSize = plain.size.toLong(),
            sha256 = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) },
            rowCounts = counts, sourceReleases = mapOf("fdc_sr_legacy" to "FoodData_Central_sr_legacy_food_csv_2018-04.zip"),
            licence = if (kind == PackKind.OFF_US) "ODbL-1.0" else "CC0-1.0", licenceUrl = "licence-url-of-${kind.id}",
            licenceNotice = "notice", attribution = "attribution", minAppSchemaVersion = minAppSchemaVersion,
        )
        return this
    }

    /** This pack as one that comes inside the app: its manifest entry as the description, its file as it is. */
    fun bundled(read: suspend () -> ByteArray = { bytes }): BundledPack =
        BundledPack.of(json.encodeToString(PackEntry.serializer(), entry), read)

    class Content(val db: NutriDatabase, val foods: ReferenceDataWriter)

    companion object {
        /** `LITE_ENERGY_DENSE_KCAL` of the server: its packs mark foods from 250 kcal, the app from 400. */
        const val SERVER_ENERGY_DENSE_KCAL = 250.0
        const val BUILT_AT = 1_765_595_500_000L

        private val TABLES = listOf("food", "food_portion", "food_alias", "branded_serving", "raw_cooked_pair", "food_barcode",
            "brand_word", "off_product")

        /** As in the server's `packs/pack-schema.sql`. */
        private const val PACK_META = """CREATE TABLE pack_meta (
            name TEXT NOT NULL, version TEXT NOT NULL, built_at INTEGER NOT NULL, source_releases TEXT NOT NULL,
            row_counts TEXT NOT NULL, licence TEXT NOT NULL, licence_url TEXT NOT NULL, licence_notice TEXT NOT NULL,
            attribution TEXT NOT NULL, min_app_schema_version INTEGER NOT NULL)"""

        private val json = Json { encodeDefaults = true }

        const val GENERATED_AT = "2026-12-13T03:11:42Z"

        /** The server's answer: the list as apps from before the signature read it, and the signed list. */
        fun manifest(vararg packs: PackEntry, keys: TestPackKeys = TestPackKeys.server): String = json.encodeToString(
            PackManifest.serializer(), PackManifest(GENERATED_AT, packs.toList(), keys.sign(GENERATED_AT, packs.toList())),
        )

        /** `manifest.signed.json` of the mirror for these packs. */
        fun mirrorManifest(vararg packs: PackEntry, keys: TestPackKeys = TestPackKeys.server): String =
            TestPackKeys.toJson(keys.sign(GENERATED_AT, packs.toList()))
    }
}
