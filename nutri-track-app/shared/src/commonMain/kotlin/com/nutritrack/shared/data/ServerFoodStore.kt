package com.nutritrack.shared.data

import com.nutritrack.shared.barcode.UserProductService
import com.nutritrack.shared.db.Food
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.db.Off_product
import com.nutritrack.shared.food.model.Gtin
import com.nutritrack.shared.food.search.SearchQuery
import com.nutritrack.shared.lite.EnergyDensity
import com.nutritrack.shared.net.ApiFood
import com.nutritrack.shared.net.ApiFoodDetail
import com.nutritrack.shared.net.ApiOffProduct
import kotlin.coroutines.cancellation.CancellationException

/**
 * A row from the server that is not stored: it would change what an existing local food is, or the local tables
 * do not take it (a value the app's schema does not allow, for example from a newer server).
 */
class ServerDataException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Stores rows that came from our server in the local tables (cache-on-use): a food with its portions, label
 * serving, aliases, barcodes and raw/cooked pairs, or an Open Food Facts product.
 *
 * - Server ids are used as they are; they are below [UserProductService.USER_ID_BASE], where the user's own
 *   products start.
 * - A food the phone has under another id than the server names it by (the same `source` and `source_ref`, taken
 *   earlier from a database that numbered it differently) moves to the server's id, with everything that points
 *   at it ([FoodIdMover]); nothing is asked and nothing is shown. When that id is another food's here, nothing
 *   moves: the answer is not stored, and a line goes to [Diagnostics].
 * - A food row is updated in place or inserted, never replaced, so nothing that refers to it is touched.
 * - Child rows have no stable ids: the food's child rows are deleted and written again.
 * - `energy_dense` is computed here with the app's threshold; the server's flag uses the server's own.
 * - The numbers are stored as they came; `null` stays `null`.
 * - Every failure to store is a [ServerDataException] and leaves the tables as they were: an answer the phone
 *   cannot keep is "not loaded" for the screens, never a crash.
 */
class ServerFoodStore(
    private val db: NutriDatabase,
    private val energyDenseKcal: Double = EnergyDensity.DEFAULT_KCAL,
    private val diagnostics: Diagnostics = Diagnostics.None,
) {
    private val q get() = db.foodQueries

    /** Ids a note was written about since the app started: one line per food, however often it is asked for. */
    private val noted = HashSet<Long>()

    /** What the phone has of a reference food. */
    enum class Local {
        MISSING,

        /** Only the food row: it came as the other food of a raw/cooked pair or from a search result. */
        STUB,

        /** On the phone but switched off (its pack was deleted, or the source dropped it). */
        INACTIVE,
        COMPLETE,
    }

    fun local(foodId: Long): Local {
        val row = q.foodIdentity(foodId).executeAsOneOrNull() ?: return Local.MISSING
        return when {
            db.packQueries.isStub(foodId).executeAsOne() -> Local.STUB
            row.active == 0L -> Local.INACTIVE
            else -> Local.COMPLETE
        }
    }

    /** Of [ids], those that are on this phone and active. */
    fun onDevice(ids: Collection<Long>): Set<Long> =
        ids.chunked(CHUNK).flatMapTo(HashSet()) { q.activeFoodIds(it).executeAsList() }

    /**
     * Stores the food of [detail] completely; the other foods of its raw/cooked pairs are stored as bare rows
     * unless they are already here.
     *
     * @return the food's id
     */
    fun store(detail: ApiFoodDetail): Long = storing { db.transactionWithResult { write(detail) } }

    /** Inside a transaction: the food row, then its child rows anew. */
    private fun write(detail: ApiFoodDetail): Long {
        val id = detail.food.id
        for (other in detail.pair_foods) {
            if (other.id != id && upsert(other)) db.packQueries.addStub(other.id)
        }
        upsert(detail.food)
        db.packQueries.removeStub(id)
        q.setSupersededBy(detail.food.superseded_by ?: NO_FOOD, id)

        q.deletePortionsOf(id)
        for (p in detail.food_portion) {
            if (p.food_id == id) q.insertPortion(id, p.description, p.gram_weight, p.is_default, p.seq)
        }
        q.deleteBrandedServingOf(id)
        detail.branded_serving?.takeIf { it.food_id == id }?.let {
            q.insertBrandedServing(id, it.serving_size, it.serving_unit, it.household_text, it.kcal, it.protein, it.fat,
                it.carbs, it.package_size)
        }
        q.deleteAliasesOf(id)
        for (a in detail.food_alias) {
            if (a.food_id == id) q.insertAlias(id, a.lang, SearchQuery.normalize(a.alias))
        }
        q.deleteBarcodesOf(id)
        for (b in detail.food_barcode) {
            val gtin = Gtin.normalize(b.gtin)
            if (b.food_id == id && gtin != null) q.insertBarcode(gtin, id)
        }
        q.deletePairsOf(id)
        for (p in detail.raw_cooked_pair) {
            if (p.raw_food_id == id || p.cooked_food_id == id) {
                q.insertPairIfFoodsExist(p.raw_food_id, p.cooked_food_id, p.method, p.yield_factor, p.source)
            }
        }
        return id
    }

    /** Links a barcode the server answered with to its food, whether or not the food's own list names it. */
    fun linkBarcode(gtin: String, foodId: Long) = storing {
        q.insertBarcode(gtin, foodId)
    }

    /**
     * Stores a food row alone (a search result whose detail could not be fetched). A food that is already here
     * gets the row's values and stays what it was: complete stays complete.
     */
    fun storeStub(food: ApiFood) = storing {
        db.transaction {
            if (upsert(food)) db.packQueries.addStub(food.id)
        }
    }

    /** Stores an Open Food Facts product as the server sent it (`off_product`, apart from the FDC foods). */
    fun store(product: ApiOffProduct): String = storing {
        val code = Gtin.normalize(product.code) ?: throw ServerDataException("Not a barcode: ${product.code}")
        db.offQueries.upsertOffProduct(
            Off_product(
                code, product.product_name, product.brands, product.kcal_100g, product.protein_100g, product.fat_100g,
                product.carbs_100g, product.fiber_100g, product.sugars_100g, product.sodium_mg_100g, product.serving_size,
                product.serving_quantity, product.countries_tags, product.last_modified_t, product.origin,
                product.package_quantity, product.fetched_at,
            ),
        )
        code
    }

    /** Runs a write; what the database refuses (a CHECK, a UNIQUE or a foreign key) becomes a [ServerDataException]. */
    private inline fun <T> storing(write: () -> T): T = try {
        write()
    } catch (e: ServerDataException) {
        throw e
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        throw ServerDataException("The local tables do not take the server's row: ${e.message}", e)
    }

    /**
     * Updates the local row with this id, or inserts the food; a food that is here under another id moves to this
     * one first. `superseded_by` is not written here. Call inside a transaction.
     *
     * @return true when the food was not on the phone before
     */
    internal fun upsert(food: ApiFood): Boolean {
        check(food)
        val existing = q.foodIdentity(food.id).executeAsOneOrNull()
        if (existing == null) {
            val elsewhere = q.foodIdBySourceRef(food.source, food.source_ref).executeAsOneOrNull()
            if (elsewhere == null) {
                q.insertFood(row(food, energyDenseKcal))
                return true
            }
            FoodIdMover(db).move(elsewhere, food.id)
            update(q, food, energyDenseKcal)
            return false
        }
        if (existing.source != food.source || existing.source_ref != food.source_ref) {
            if (noted.add(food.id)) {
                diagnostics.note("A server answer names food ${food.id}, which is another food on this phone " +
                    "(${existing.source} ${existing.source_ref} here, ${food.source} ${food.source_ref} there). " +
                    "Both stay as they are; the answer was not stored.")
            }
            throw ServerDataException("Food ${food.id} is ${existing.source} ${existing.source_ref} here, " +
                "the server says ${food.source} ${food.source_ref}")
        }
        update(q, food, energyDenseKcal)
        return false
    }

    companion object {
        private const val CHUNK = 500

        /** No food has this id, so `setSupersededBy` stores NULL. */
        internal const val NO_FOOD = -1L

        /** The sources our server sends: FDC reference foods only. */
        val REFERENCE_SOURCES = setOf("fdc_foundation", "fdc_sr_legacy", "fdc_fndds", "fdc_branded")

        internal fun check(food: ApiFood) {
            if (food.id <= 0 || food.id >= UserProductService.USER_ID_BASE) {
                throw ServerDataException("Food id ${food.id} is outside the range of reference foods")
            }
            if (food.source !in REFERENCE_SOURCES) throw ServerDataException("Not a reference food: ${food.source}")
        }

        /** The local row of a server food: the app's own energy-dense flag, `superseded_by` left for later. */
        internal fun row(food: ApiFood, energyDenseKcal: Double) = Food(
            id = food.id, source = food.source, source_ref = food.source_ref, name_en = food.name_en, brand = food.brand,
            search_name = food.search_name, state = food.state, cooking_method = food.cooking_method,
            basis_unit = food.basis_unit, kcal_100g = food.kcal_100g, protein_100g = food.protein_100g,
            fat_100g = food.fat_100g, carbs_100g = food.carbs_100g, fiber_100g = food.fiber_100g,
            sugars_100g = food.sugars_100g, sodium_mg_100g = food.sodium_mg_100g, water_100g = food.water_100g,
            energy_nutrient_id = food.energy_nutrient_id, confidence = food.confidence, is_generic = food.is_generic,
            energy_dense = EnergyDensity.energyDense(food.kcal_100g, energyDenseKcal).toLong(),
            superseded_by = null, active = food.active,
        )

        internal fun update(q: com.nutritrack.shared.db.FoodQueries, food: ApiFood, energyDenseKcal: Double) {
            q.updateServerFood(
                name_en = food.name_en, brand = food.brand, search_name = food.search_name, state = food.state,
                cooking_method = food.cooking_method, basis_unit = food.basis_unit, kcal_100g = food.kcal_100g,
                protein_100g = food.protein_100g, fat_100g = food.fat_100g, carbs_100g = food.carbs_100g,
                fiber_100g = food.fiber_100g, sugars_100g = food.sugars_100g, sodium_mg_100g = food.sodium_mg_100g,
                water_100g = food.water_100g, energy_nutrient_id = food.energy_nutrient_id, confidence = food.confidence,
                is_generic = food.is_generic,
                energy_dense = EnergyDensity.energyDense(food.kcal_100g, energyDenseKcal).toLong(), active = food.active,
                id = food.id,
            )
        }
    }
}
