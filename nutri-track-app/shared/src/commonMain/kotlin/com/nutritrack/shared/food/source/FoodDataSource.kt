package com.nutritrack.shared.food.source

import com.nutritrack.shared.data.FoodRepository
import com.nutritrack.shared.data.OffProductRepository
import com.nutritrack.shared.data.ServerDataException
import com.nutritrack.shared.data.ServerFoodStore
import com.nutritrack.shared.food.model.FoodItem
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Gtin
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.OffProduct
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.food.search.FoodSearchResult
import com.nutritrack.shared.food.search.FoodSearchService
import com.nutritrack.shared.net.ApiFood
import com.nutritrack.shared.net.BarcodeReply
import com.nutritrack.shared.net.FoodApi
import com.nutritrack.shared.net.RemoteException
import kotlin.concurrent.Volatile
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * A search request.
 *
 * @param lang language of the app's interface, `en` or `ru`; queries in both languages are understood either way
 */
data class FoodQuery(val text: String, val limit: Int, val lang: String = "en")

/** What a barcode stands for. */
sealed interface BarcodeHit {
    /** A food of the reference database (FDC Branded). */
    data class Reference(val food: FoodItem) : BarcodeHit

    /** A product the user added from its label. */
    data class UserProduct(val food: FoodItem) : BarcodeHit

    /** An Open Food Facts product (ODbL, kept apart). */
    data class Off(val product: OffProduct) : BarcodeHit
}

/**
 * A place foods are found in: this phone ([LocalFoodSource]) or our server ([RemoteFoodSource]). Search
 * ([FoodSearchCoordinator]) and the barcode lookup go through it, so the online/offline mode is decided in one
 * place for both.
 */
interface FoodDataSource {
    /** Results for the query, best first. */
    suspend fun search(query: FoodQuery): List<FoodSearchResult>

    /**
     * The product with this barcode, null when the source does not know it.
     *
     * @param code   digits to look up
     * @param exact  true: [code] is a normalized GTIN and only it is looked up; false: digits as typed, where an
     *               8-digit code may also be a UPC-E
     */
    suspend fun barcode(code: String, exact: Boolean): Found?

    /** @param gtin the normalized GTIN that matched */
    data class Found(val gtin: String, val hit: BarcodeHit)
}

/**
 * The foods on this phone: the user's recipes and products, foods cached from the server and installed packs.
 * Never touches the network.
 */
class LocalFoodSource(
    private val search: FoodSearchService,
    private val foods: FoodRepository,
    private val offProducts: OffProductRepository,
) : FoodDataSource {
    override suspend fun search(query: FoodQuery): List<FoodSearchResult> = search.search(query.text, query.limit)

    /**
     * Order: the user's own products, FDC Branded barcodes, Open Food Facts products. The user's own come first
     * because the user typed them from the package in hand, also when the database had values that looked wrong
     * ("Enter from label" in the scanner): the next scan must find what they typed.
     */
    override suspend fun barcode(code: String, exact: Boolean): FoodDataSource.Found? {
        val candidates = if (exact) listOf(code) else Gtin.candidates(code)
        for (gtin in candidates) {
            foods.findUserProduct(gtin)?.let { return FoodDataSource.Found(gtin, BarcodeHit.UserProduct(it)) }
            foods.findByBarcode(gtin)?.let { return FoodDataSource.Found(gtin, BarcodeHit.Reference(it)) }
            offProducts.find(gtin)?.let { return FoodDataSource.Found(gtin, BarcodeHit.Off(it)) }
        }
        return null
    }
}

/**
 * Our server (`/api/app/v1`). Every call fails with a [RemoteException] when the server gives no answer, and in
 * offline-only mode before anything is sent.
 *
 * Cache-on-use: a food the user opens or logs is stored on the phone with everything the server knows about it
 * ([cache]), and so is every barcode answer, so the diary, Recent, recipes and the offline mode work without the
 * server afterwards.
 */
class RemoteFoodSource(
    private val api: FoodApi,
    private val store: ServerFoodStore,
    private val foods: FoodRepository,
    private val offProducts: OffProductRepository,
    private val refreshTimeout: Duration = REFRESH_TIMEOUT,
) : FoodDataSource {
    /** Rows of the last search answer: what the user can tap next. */
    @Volatile
    private var lastAnswer: Map<Long, ApiFood> = emptyMap()

    /**
     * Foods on the phone that the server was asked about since the app started and could not make complete (it
     * does not have them, or has them switched off): they are not asked for again on every opening.
     */
    @Volatile
    private var settled: Set<Long> = emptySet()

    override suspend fun search(query: FoodQuery): List<FoodSearchResult> {
        val text = query.text.trim().take(FoodApi.MAX_QUERY_LENGTH)
        if (text.length < FoodApi.MIN_QUERY_LENGTH) return emptyList()
        val rows = api.search(text, query.lang, query.limit.coerceIn(1, FoodApi.MAX_LIMIT))
            .filter { runCatching { ServerFoodStore.check(it) }.isSuccess }
        lastAnswer = rows.associateBy { it.id }
        return rows.map(::result)
    }

    override suspend fun barcode(code: String, exact: Boolean): FoodDataSource.Found? {
        // The server takes 8 or 12 to 14 digits; a normalized GTIN has lost its leading zeros.
        val digits = if (exact) Gtin.toEan13(code) else code
        val response = when (val reply = api.barcode(digits)) {
            is BarcodeReply.Found -> reply.response
            is BarcodeReply.Unknown ->
                if (reply.retryLater) {
                    throw RemoteException(RemoteException.Reason.UNREACHABLE, "The server could not look the barcode up now")
                } else {
                    return null
                }
        }
        val gtin = Gtin.normalize(response.gtin) ?: throw invalid("no barcode in the answer")
        try {
            response.food?.let { detail ->
                val id = store.store(detail)
                store.linkBarcode(gtin, id)
                val food = foods.findById(id) ?: throw invalid("the food was not stored")
                return FoodDataSource.Found(gtin, BarcodeHit.Reference(food))
            }
            response.off_product?.let { row ->
                val product = offProducts.find(store.store(row)) ?: throw invalid("the product was not stored")
                return FoodDataSource.Found(gtin, BarcodeHit.Off(product))
            }
        } catch (e: ServerDataException) {
            throw RemoteException(RemoteException.Reason.INVALID, "The server's answer cannot be stored", e)
        }
        throw invalid("neither a food nor a product")
    }

    /**
     * Makes sure the reference food is on the phone with its portions, label serving, aliases and pairs: asks the
     * server for it unless it is already here completely. When the server cannot be asked, what the phone has is
     * used: the bare row of a pair or of the last search answer is enough to log by weight.
     *
     * A food that is on the phone as a bare row (after a restored backup) or switched off (its pack was deleted)
     * can be logged as it is, so the server gets only [refreshTimeout] to complete it: the amount sheet must not
     * wait for a slow connection. When no answer came in time, the next opening asks again.
     *
     * @return false when the food is neither on the phone nor could be fetched
     */
    suspend fun cache(foodId: Long): Boolean {
        val local = store.local(foodId)
        if (local == ServerFoodStore.Local.COMPLETE) return true
        val onPhone = local != ServerFoodStore.Local.MISSING
        if (onPhone && foodId in settled) return true
        val fetched = try {
            val detail = api.food(foodId, within = refreshTimeout.takeIf { onPhone })
            if (detail != null) store.store(detail)
            // Asked and answered, and the food is still not complete here: asking again will not change it.
            if (onPhone && store.local(foodId) != ServerFoodStore.Local.COMPLETE) settled = settled + foodId
            detail != null
        } catch (e: RemoteException) {
            false
        } catch (e: ServerDataException) {
            false
        }
        if (fetched || onPhone) return true
        val row = lastAnswer[foodId] ?: return false
        return try {
            store.storeStub(row)
            true
        } catch (e: ServerDataException) {
            false
        }
    }

    private fun invalid(what: String) = RemoteException(RemoteException.Reason.INVALID, "The server's answer is not valid: $what")

    private fun result(food: ApiFood) = FoodSearchResult(
        FoodSearchResult.Type.REFERENCE_FOOD, food.id, food.name_en, food.brand, PrepState.fromDb(food.state),
        food.basis_unit, FoodSource.fromDb(food.source),
        Nutrients(food.kcal_100g, food.protein_100g, food.fat_100g, food.carbs_100g, food.fiber_100g, food.sugars_100g,
            food.sodium_mg_100g),
        onDevice = false,
    )

    companion object {
        /** How long the amount sheet waits for the server when the food can be logged without it. */
        val REFRESH_TIMEOUT = 2.seconds
    }
}
