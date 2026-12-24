package com.nutritrack.shared.net

import com.nutritrack.shared.food.model.Gtin
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.OffProduct
import com.nutritrack.shared.food.model.Plausibility
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode
import io.ktor.http.takeFrom
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * Open Food Facts, asked by the phone itself: the last step of a lookup, taken only while our server is not there
 * (`DirectLookup` decides when). Two requests exist, a product by its barcode (API v2) and a search by name (the
 * search of the website, the one with full-text search), and each is marked for [AppHttp], which lets a marked
 * request go to these two addresses of [OpenFoodFacts] and refuses everything else.
 *
 * What a request carries: the barcode or the search text in its address, and `User-Agent: NutriTrack/<version>
 * (<platform>)` with the project's page when the build names one. No app key, no cookie, nothing about the user.
 * Open Food Facts sees the address the request comes from, like every host. Offline-only mode refuses these
 * requests like any other.
 *
 * Their published limits are 15 product reads and 10 searches a minute for one address, and "don't use it for a
 * search-as-you-type feature". The app stays well below ([PRODUCTS_PER_MINUTE], [SEARCHES_PER_MINUTE]), sends one
 * request at a time, and after an answer that says "too many" or "busy" asks nothing for [BACK_OFF].
 */
class OpenFoodFactsApi(private val http: AppHttp, private val log: RequestLog? = null, private val clock: Clock = Clock.System) {
    private val json = Json { ignoreUnknownKeys = true }
    private val host: OpenFoodFacts? get() = http.config.openFoodFacts

    /** One request at a time: a newer search waits until the one it replaced is off the wire. */
    private val oneAtATime = Mutex()
    private val products = RequestBudget(PRODUCTS_PER_MINUTE, 1.minutes)
    private val searches = RequestBudget(SEARCHES_PER_MINUTE, 1.minutes)
    private var quietUntil: Instant? = null

    /** False: this build never asks Open Food Facts. */
    val available: Boolean get() = host != null

    /**
     * The product with this barcode.
     *
     * @param gtin a normalized GTIN
     * @return null when Open Food Facts does not know it, or has no usable values for it
     * @throws RemoteException no answer; [TooOften] when the app's own budget is used up (nothing was sent)
     */
    suspend fun product(gtin: String): OffProduct? = ask(products, RequestLog.Kind.DIRECT_BARCODE, Gtin.toEan13(gtin), { it != null }) { root ->
        val response = http.client.get {
            url.takeFrom(root + OpenFoodFacts.PRODUCT_PATH + Gtin.toEan13(gtin))
            attributes.put(AppHttp.OPEN_FOOD_FACTS, Unit)
            parameter("fields", FIELDS)
        }
        // An unknown barcode is answered with 404 or with status 0 in the body, depending on the code.
        if (response.status == HttpStatusCode.NotFound) return@ask null
        val body = response.answer()
        if ((body["status"] as? JsonPrimitive)?.intOrNull != 1) return@ask null
        val found = OffJson.product(body["product"]) ?: return@ask null
        // Stored under the barcode that was asked for, so that the next scan of it finds the product on the phone.
        if (found.code == gtin) found else found.copy(code = gtin)
    }

    /**
     * Products whose name or brand matches [text], as Open Food Facts orders them; those without usable values are
     * left out.
     *
     * @throws RemoteException as for [product]
     */
    suspend fun search(text: String, limit: Int): List<OffProduct> = ask(searches, RequestLog.Kind.DIRECT_SEARCH, text, { true }) { root ->
        val response = http.client.get {
            url.takeFrom(root + OpenFoodFacts.SEARCH_PATH)
            attributes.put(AppHttp.OPEN_FOOD_FACTS, Unit)
            parameter("search_terms", text)
            parameter("search_simple", 1)
            parameter("action", "process")
            parameter("json", 1)
            parameter("page_size", limit.coerceIn(1, MAX_PAGE))
            parameter("fields", FIELDS)
        }
        val rows = response.answer()["products"] as? JsonArray ?: throw invalid()
        rows.mapNotNull(OffJson::product).distinctBy { it.code }
    }

    private suspend fun <T> ask(
        budget: RequestBudget,
        kind: RequestLog.Kind,
        detail: String,
        found: (T) -> Boolean,
        request: suspend (root: String) -> T,
    ): T {
        val root = host?.root ?: throw RemoteException(RemoteException.Reason.UNREACHABLE, "This build does not ask Open Food Facts")
        return oneAtATime.withLock {
            val now = clock.now()
            if (quietUntil?.let { now < it } == true || !budget.take(now)) throw TooOften()
            val result = try {
                guarded { request(root) }
            } catch (e: RemoteException) {
                if (e.status == HttpStatusCode.TooManyRequests.value || e.status == HttpStatusCode.ServiceUnavailable.value) {
                    quietUntil = clock.now() + BACK_OFF
                }
                if (e.sent) log?.record(kind, detail, RequestLog.Outcome.FAILED)
                throw e
            } catch (e: CancellationException) {
                log?.record(kind, detail, RequestLog.Outcome.FAILED)
                throw e
            }
            log?.record(kind, detail, if (found(result)) RequestLog.Outcome.ANSWERED else RequestLog.Outcome.NOT_FOUND)
            result
        }
    }

    private suspend fun HttpResponse.answer(): JsonObject {
        if (status != HttpStatusCode.OK) throw rejected(status)
        return try {
            json.parseToJsonElement(textUpTo(MAX_ANSWER_BYTES, "The answer of Open Food Facts")) as? JsonObject ?: throw invalid()
        } catch (e: SerializationException) {
            throw RemoteException(RemoteException.Reason.INVALID, "The answer of Open Food Facts is not valid", e)
        }
    }

    private fun invalid() = RemoteException(RemoteException.Reason.INVALID, "The answer of Open Food Facts is not valid")

    /** The app's own budget is used up, or Open Food Facts asked for a pause: nothing was sent. */
    class TooOften : Exception("Too many requests to Open Food Facts in a minute")

    companion object {
        /** Half of what Open Food Facts allows one address: other apps and people may share it. */
        const val PRODUCTS_PER_MINUTE = 8
        const val SEARCHES_PER_MINUTE = 5

        /** How long nothing is asked after Open Food Facts answered "too many requests" (429) or "busy" (503). */
        val BACK_OFF = 1.minutes

        const val MAX_PAGE = 20

        /** The fields our server asks Open Food Facts for (`OffLiveClient`): what [OffJson] reads. */
        const val FIELDS = "code,product_name,product_name_en,brands,nutriments,serving_size,serving_quantity," +
            "product_quantity,product_quantity_unit,countries_tags,last_modified_t"

        private const val MAX_ANSWER_BYTES = 512 * 1024
    }
}

/** At most [max] requests in any [window]; the times of the requests are all it keeps. */
internal class RequestBudget(private val max: Int, private val window: Duration) {
    private val sent = ArrayDeque<Instant>()

    /** @return false when the budget is used up: nothing is counted */
    fun take(now: Instant): Boolean {
        while (sent.isNotEmpty() && sent.first() + window <= now) sent.removeFirst()
        if (sent.size >= max) return false
        sent.addLast(now)
        return true
    }
}

/**
 * An Open Food Facts product as the app stores it, with the rules of our server's own mapping
 * (`OffProductParser`), so a product read directly is the row the server would have sent:
 * - values per 100 g from `nutriments.*_100g`; energy from `energy-kcal_100g`, else `energy-kj_100g` / 4.184;
 * - a product without a barcode or without energy is not used, nor one that breaks physical limits
 *   ([Plausibility]: more than 900 kcal or more than 105 g of protein, fat and carbohydrates in 100 g);
 * - `sodium_100g` is grams and is stored in mg; `product_quantity` is the package size when it is in g or ml;
 * - the English name when there is one, else the product's own.
 */
object OffJson {
    private const val KJ_PER_KCAL = 4.184
    private const val MAX_PACKAGE = 100_000.0

    fun product(element: JsonElement?): OffProduct? {
        val product = element as? JsonObject ?: return null
        val code = Gtin.normalize(text(product, "code")) ?: return null
        val nutriments = product["nutriments"] as? JsonObject ?: return null
        val kcal = number(nutriments, "energy-kcal_100g") ?: number(nutriments, "energy-kj_100g")?.let { it / KJ_PER_KCAL } ?: return null
        val per100 = Nutrients(
            kcal, number(nutriments, "proteins_100g"), number(nutriments, "fat_100g"), number(nutriments, "carbohydrates_100g"),
            number(nutriments, "fiber_100g"), number(nutriments, "sugars_100g"), number(nutriments, "sodium_100g")?.let { it * 1000.0 },
        )
        if (!Plausibility.plausible(per100)) return null // per-serving values typed in as per 100 g, for example
        val countries = (product["countries_tags"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { tag -> tag.isString }?.content }
        return OffProduct(
            code, text(product, "product_name_en") ?: text(product, "product_name"), text(product, "brands"), per100,
            text(product, "serving_size"), number(product, "serving_quantity"),
            countries.takeIf { it.isNotEmpty() }?.joinToString(","),
            (product["last_modified_t"] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull,
            ORIGIN, packageQuantity(product),
        )
    }

    /** `product_quantity` when it is a weight or a volume in g or ml (no unit means g). */
    private fun packageQuantity(product: JsonObject): Double? {
        val quantity = number(product, "product_quantity") ?: return null
        if (quantity <= 0 || quantity > MAX_PACKAGE) return null
        val unit = text(product, "product_quantity_unit")
        return quantity.takeIf { unit == null || unit.equals("g", ignoreCase = true) || unit.equals("ml", ignoreCase = true) }
    }

    private fun primitive(node: JsonObject, field: String): JsonPrimitive? = (node[field] as? JsonPrimitive)?.takeIf { it !is JsonNull }

    private fun text(node: JsonObject, field: String): String? = primitive(node, field)?.content?.trim()?.ifEmpty { null }

    /** A number, also when it is written as text ("12.5"); nothing for anything that is not a finite number. */
    private fun number(node: JsonObject, field: String): Double? {
        val value = primitive(node, field) ?: return null
        val number = if (value.isString) value.content.trim().toDoubleOrNull() else value.doubleOrNull
        return number?.takeIf { it.isFinite() }
    }

    /** `off_product.origin` of a product read from the API, by our server or by the phone. */
    const val ORIGIN = "api"
}
