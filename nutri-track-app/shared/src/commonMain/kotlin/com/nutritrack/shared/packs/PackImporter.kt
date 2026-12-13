package com.nutritrack.shared.packs

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.barcode.UserProductService
import com.nutritrack.shared.data.toLong
import com.nutritrack.shared.db.Installed_pack
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.lite.EnergyDensity
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlin.time.Clock

/** The `pack_meta` row of a pack file: what the file is. */
internal data class PackMeta(
    val name: String,
    val version: String,
    val builtAt: Long,
    val sourceReleases: String,
    val rowCounts: String,
    val licence: String,
    val licenceUrl: String,
    val licenceNotice: String,
    val attribution: String,
    val minAppSchemaVersion: Long,
)

/**
 * Imports an unpacked pack file into the local food tables, in **one transaction**: when anything fails, or the
 * app dies half way, the foods that were on the phone before are all still there.
 *
 * The pack is read through a connection of its own and written row by row. (Attaching the file to the app's
 * connection would be faster, but the Android driver's connection pool gives no way to attach on the connection
 * the transaction runs on, and SQLite before 3.21, Android 8, cannot attach inside a transaction.)
 *
 * A food pack (`generic`, `branded`) is a snapshot of its sources:
 * - a food is updated in place by id, or inserted; it is never replaced, so diary entries, recipes and saved
 *   meals that point at it are untouched;
 * - local foods of the pack's sources that the pack does not have are switched off (`active = 0`), not deleted;
 * - portions, aliases, label servings, barcodes and raw/cooked pairs of those sources are written anew (they have
 *   no stable ids);
 * - `energy_dense` is computed with the app's own threshold; the pack carries the server's.
 *
 * The Open Food Facts pack is upserted into `off_product` by barcode.
 */
internal class PackImporter(
    private val db: NutriDatabase,
    private val clock: Clock,
    private val energyDenseKcal: Double,
    private val schemaVersion: Long,
) {
    private val q get() = db.foodQueries

    /**
     * @param pack       the pack file, opened for reading
     * @param size       bytes of the downloaded file, kept for the screen
     * @param version    the version the manifest promised; null: any
     * @param onProgress rows written so far and the pack's row count (0 when the pack does not say)
     * @param cancelled  checked between pages; true rolls the import back
     */
    fun import(
        kind: PackKind,
        pack: SqlDriver,
        size: Long,
        version: String?,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
        cancelled: () -> Boolean = { false },
    ) {
        val meta = meta(pack)
        if (meta.name != kind.id || (version != null && meta.version != version)) {
            throw PackException(PackFailure.DAMAGED, "Expected ${kind.id} $version, the file is ${meta.name} ${meta.version}")
        }
        if (meta.minAppSchemaVersion > schemaVersion) {
            throw PackException(PackFailure.NEEDS_NEWER_APP, "The pack needs schema ${meta.minAppSchemaVersion}, the app has $schemaVersion")
        }
        val counts = rowCounts(meta.rowCounts)
        val progress = Progress(tablesOf(kind).sumOf { counts[it] ?: 0L }, onProgress, cancelled)
        val rows = NutriDatabase(pack)
        db.transaction {
            if (kind == PackKind.OFF_US) importOff(rows, progress) else importFoods(kind, rows, progress)
            db.packQueries.saveInstalledPack(
                Installed_pack(
                    kind.id, meta.version, meta.builtAt, clock.now().toEpochMilliseconds(), size, meta.rowCounts,
                    meta.sourceReleases, meta.licence, meta.licenceUrl, meta.licenceNotice, meta.attribution,
                ),
            )
        }
    }

    /**
     * Removes a pack: its foods that nothing of the user's refers to are deleted (with their child rows), the rest
     * are switched off. Open Food Facts products have no such switch: the referenced ones stay as they are.
     */
    fun remove(kind: PackKind) = db.transaction {
        if (kind == PackKind.OFF_US) {
            db.offQueries.deleteUnreferencedOffProducts()
        } else {
            q.deleteUnreferencedFoodsOfSources(kind.sources)
            q.deactivateSources(kind.sources)
            if (kind == PackKind.GENERIC) q.deleteBrandWords()
        }
        db.packQueries.deleteInstalledPack(kind.id)
    }

    /** Index of [id] in the ascending [ids], negative when it is not there (`LongArray.binarySearch` is JVM-only). */
    private fun indexOf(ids: LongArray, id: Long): Int {
        var low = 0
        var high = ids.size - 1
        while (low <= high) {
            val mid = (low + high) ushr 1
            val value = ids[mid]
            when {
                value < id -> low = mid + 1
                value > id -> high = mid - 1
                else -> return mid
            }
        }
        return -(low + 1)
    }

    private fun importFoods(kind: PackKind, pack: NutriDatabase, progress: Progress) {
        val sources = kind.sources
        val p = pack.packQueries
        val existing = q.foodIdsOfSources(sources).executeAsList().toLongArray() // ordered by id
        val inPack = BooleanArray(existing.size)

        q.deletePortionsOfSources(sources)
        q.deleteAliasesOfSources(sources)
        q.deleteBarcodesOfSources(sources)
        q.deleteBrandedServingsOfSources(sources)
        q.deletePairsOfSources(sources)
        q.clearSupersededOfSources(sources)
        db.packQueries.removeStubsOfSources(sources)

        val superseded = ArrayList<Long>() // food id, superseding food id, …: set once every food is stored
        var after = 0L
        while (true) {
            val page = p.packFoods(after, PAGE).executeAsList()
            if (page.isEmpty()) break
            // In chunks: a page has more ids than one statement may take (see CHUNK).
            val known = page.filter { indexOf(existing, it.id) >= 0 }.map { it.id }
            val identities = known.chunked(CHUNK).flatMap { q.foodIdentities(it).executeAsList() }.associateBy { it.id }
            val unknown = page.filter { indexOf(existing, it.id) < 0 }.map { it.id }
            val taken = unknown.chunked(CHUNK).flatMap { q.existingFoodIds(it).executeAsList() }
            if (taken.isNotEmpty()) throw conflict("food ${taken[0]} is of another source on this phone")
            for (food in page) {
                if (food.source !in sources) throw PackException(PackFailure.DAMAGED, "A ${food.source} food in pack ${kind.id}")
                if (food.id <= 0 || food.id >= UserProductService.USER_ID_BASE) {
                    throw PackException(PackFailure.DAMAGED, "Food id ${food.id} is outside the range of reference foods")
                }
                val dense = EnergyDensity.energyDense(food.kcal_100g, energyDenseKcal).toLong()
                val index = indexOf(existing, food.id)
                if (index >= 0) {
                    val here = identities.getValue(food.id)
                    if (here.source != food.source || here.source_ref != food.source_ref) {
                        throw conflict("food ${food.id} is ${here.source} ${here.source_ref} here, ${food.source} ${food.source_ref} in the pack")
                    }
                    q.updateServerFood(
                        name_en = food.name_en, brand = food.brand, search_name = food.search_name, state = food.state,
                        cooking_method = food.cooking_method, basis_unit = food.basis_unit, kcal_100g = food.kcal_100g,
                        protein_100g = food.protein_100g, fat_100g = food.fat_100g, carbs_100g = food.carbs_100g,
                        fiber_100g = food.fiber_100g, sugars_100g = food.sugars_100g, sodium_mg_100g = food.sodium_mg_100g,
                        water_100g = food.water_100g, energy_nutrient_id = food.energy_nutrient_id,
                        confidence = food.confidence, is_generic = food.is_generic, energy_dense = dense,
                        active = food.active, id = food.id,
                    )
                    inPack[index] = true
                } else {
                    q.insertFood(food.copy(energy_dense = dense, superseded_by = null))
                }
                food.superseded_by?.let {
                    superseded.add(food.id)
                    superseded.add(it)
                }
            }
            after = page.last().id
            progress.add(page.size)
        }

        existing.filterIndexed { i, _ -> !inPack[i] }.chunked(CHUNK).forEach { q.deactivateFoods(it) }
        for (i in superseded.indices step 2) q.setSupersededBy(superseded[i + 1], superseded[i])

        pages({ p.packPortions(it, PAGE).executeAsList() }, { it.id }, progress) {
            q.insertPortion(it.food_id, it.description, it.gram_weight, it.is_default, it.seq)
        }
        pages({ p.packAliases(it, PAGE).executeAsList() }, { it.id }, progress) { q.insertAlias(it.food_id, it.lang, it.alias) }
        pages({ p.packBrandedServings(it, PAGE).executeAsList() }, { it.food_id }, progress) {
            q.insertBrandedServing(it.food_id, it.serving_size, it.serving_unit, it.household_text, it.kcal, it.protein,
                it.fat, it.carbs, it.package_size)
        }
        pages({ p.packPairs(it, PAGE).executeAsList() }, { it.id }, progress) {
            q.insertPairIfFoodsExist(it.raw_food_id, it.cooked_food_id, it.method, it.yield_factor, it.source)
        }
        textPages({ p.packBarcodes(it, PAGE).executeAsList() }, { it.gtin }, progress) { q.insertBarcode(it.gtin, it.food_id) }
        if (kind == PackKind.GENERIC) {
            q.deleteBrandWords()
            textPages({ p.packBrandWords(it, PAGE).executeAsList() }, { it }, progress) { q.insertBrandWord(it) }
        }
    }

    private fun importOff(pack: NutriDatabase, progress: Progress) {
        textPages({ pack.packQueries.packOffProducts(it, PAGE).executeAsList() }, { it.code }, progress) {
            db.offQueries.upsertOffProduct(it)
        }
    }

    /** Walks a table of the pack in pages ordered by a numeric key. */
    private inline fun <T> pages(page: (Long) -> List<T>, key: (T) -> Long, progress: Progress, write: (T) -> Unit) {
        var after = Long.MIN_VALUE
        while (true) {
            val rows = page(after)
            if (rows.isEmpty()) return
            rows.forEach(write)
            after = key(rows.last())
            progress.add(rows.size)
        }
    }

    /** Walks a table of the pack in pages ordered by a text key. */
    private inline fun <T> textPages(page: (String) -> List<T>, key: (T) -> String, progress: Progress, write: (T) -> Unit) {
        var after = ""
        while (true) {
            val rows = page(after)
            if (rows.isEmpty()) return
            rows.forEach(write)
            after = key(rows.last())
            progress.add(rows.size)
        }
    }

    private fun conflict(what: String) =
        PackException(PackFailure.STORAGE, "The pack does not fit the foods on this phone: $what")

    private class Progress(private val total: Long, private val report: (Long, Long) -> Unit, private val cancelled: () -> Boolean) {
        private var done = 0L

        fun add(rows: Int) {
            if (cancelled()) throw CancellationException("The import was cancelled")
            done += rows
            report(done, total)
        }
    }

    companion object {
        /** Rows read from the pack at a time. */
        private const val PAGE = 1000L

        /**
         * Ids given to one statement. SQLite before 3.32 (Android 8 to 11) takes at most 999 host parameters. The
         * desktop SQLite of the tests takes 32 766, so the test database is opened with the limit of 999.
         */
        internal const val CHUNK = 500

        private val FOOD_TABLES = listOf("food", "food_portion", "food_alias", "branded_serving", "raw_cooked_pair", "food_barcode")

        /** The tables of a pack file that [kind] is imported from. */
        fun tablesOf(kind: PackKind): List<String> = when (kind) {
            PackKind.GENERIC -> FOOD_TABLES + "brand_word"
            PackKind.BRANDED -> FOOD_TABLES
            PackKind.OFF_US -> listOf("off_product")
        }

        private val COUNTS = MapSerializer(String.serializer(), Long.serializer())

        /** A JSON object of numbers per name; an unreadable one counts as empty. */
        fun rowCounts(json: String): Map<String, Long> = runCatching { Json.decodeFromString(COUNTS, json) }.getOrDefault(emptyMap())

        /** Reads `pack_meta`; a file without it is not a pack. */
        fun meta(pack: SqlDriver): PackMeta = try {
            pack.executeQuery(
                null,
                "SELECT name, version, built_at, source_releases, row_counts, licence, licence_url, licence_notice, " +
                    "attribution, min_app_schema_version FROM pack_meta LIMIT 1",
                { cursor ->
                    QueryResult.Value(
                        if (cursor.next().value) {
                            PackMeta(
                                cursor.getString(0)!!, cursor.getString(1)!!, cursor.getLong(2)!!, cursor.getString(3)!!,
                                cursor.getString(4)!!, cursor.getString(5)!!, cursor.getString(6)!!, cursor.getString(7)!!,
                                cursor.getString(8)!!, cursor.getLong(9)!!,
                            )
                        } else {
                            null
                        },
                    )
                },
                0,
            ).value
        } catch (e: Exception) {
            throw PackException(PackFailure.DAMAGED, "The file is not a pack", e)
        } ?: throw PackException(PackFailure.DAMAGED, "The pack does not say what it is")
    }
}
