package com.nutritrack.shared.support

import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.net.ApiFood
import com.nutritrack.shared.net.OpenFoodFacts
import com.nutritrack.shared.net.PackMirror
import com.nutritrack.shared.net.ServerAccess
import com.nutritrack.shared.net.ServerConfig
import com.nutritrack.shared.packs.PackSigningKeys
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * Our server for tests: a Ktor [MockEngine] that answers the app food API from what the test put into it and
 * remembers every request it saw. The same engine plays the pack mirror ([mirror]): requests to any other host
 * than the server's go there, and are not in [seen].
 */
class FakeServer {
    /** One request as a host saw it. */
    data class Seen(val method: String, val path: String, val query: String, val headers: Map<String, String>, val host: String = "") {
        val target: String get() = if (query.isEmpty()) path else "$path?$query"
    }

    /**
     * The second place for packs: a host that answers a download with a redirect to a file host, as GitHub does.
     * Every request to a host that is not our server lands in [seen], whether a host of the mirror or not.
     */
    class Mirror {
        val seen = mutableListOf<Seen>()

        /** `manifest.signed.json`; null: 404. */
        var manifest: String? = null

        /** Pack files by asset name (`generic-2026-12-13.1.sqlite.gz`). */
        val files = mutableMapOf<String, ByteArray>()

        /** True: no connection to either host. */
        var down = false

        /** Not null: the first host answers every request with this status. */
        var failWith: HttpStatusCode? = null

        /** Not null: where the first host redirects to, in place of the file host. */
        var redirectTo: String? = null

        /** True: the file host redirects once more. */
        var redirectTwice = false

        /** Not null: a download sends only this many bytes and then the connection breaks. */
        var cutDownloadsAfter: Int? = null

        val hosts: List<String> get() = seen.map { it.host }
    }

    val mirror = Mirror()

    /**
     * Open Food Facts as the phone itself may ask it ([OFF_HOST]): a product by its barcode and the search by name.
     * What it saw is here, not in [seen] of our server.
     */
    class OpenFoodFactsHost {
        val seen = mutableListOf<Seen>()

        /** The `product` objects by the digits of the request ([offProduct]). */
        val products = mutableMapOf<String, String>()

        /** The `product` objects a search answers with, by its text. */
        val search = mutableMapOf<String, List<String>>()

        /** True: no connection. */
        var down = false

        /** Not null: every request is answered with this status. */
        var failWith: HttpStatusCode? = null

        /** Not null: every request is answered with this body. */
        var body: String? = null

        /** True: an unknown barcode is answered with 200 and `status: 0`, as for a code it takes for invalid; else 404. */
        var unknownAsOk = false

        /** Runs when a request has arrived, before it is answered. */
        var onRequest: (suspend () -> Unit)? = null

        val paths: List<String> get() = seen.map { it.path }
    }

    val off = OpenFoodFactsHost()

    val seen = mutableListOf<Seen>()

    /** True: no connection (every request fails before an answer). */
    var down = false

    /** Not null: every request is answered with this status. */
    var failWith: HttpStatusCode? = null

    /** Search answers by query text; a query that is not here finds nothing. */
    val search = mutableMapOf<String, String>()
    val foods = mutableMapOf<Long, String>()

    /** Barcode answers by the digits of the request. */
    val barcodes = mutableMapOf<String, String>()

    /** Barcodes whose live lookup cannot be made right now. */
    val barcodesUnavailable = mutableSetOf<String>()
    var manifest: String? = null

    /** The answer about app versions; null: 404. */
    var status: String? = ApiExamples.STATUS

    /** Pack files by path. */
    val files = mutableMapOf<String, ByteArray>()

    /** Not null: a download sends only this many bytes and then the connection breaks. */
    var cutDownloadsAfter: Int? = null

    /** True: `Range` is ignored and the whole file is sent (a proxy that does not do ranges). */
    var ignoreRange = false

    /** Every answer takes this long (real time): a slow connection. */
    var answerAfterMs = 0L

    /** Runs when a request for this path has arrived, before it is answered: the test acts in the middle of a call. */
    val onRequest = mutableMapOf<String, suspend () -> Unit>()

    val engine = MockEngine { request ->
        if (request.url.host == OFF_HOST) return@MockEngine offAnswer(request)
        if (request.url.host != SERVER_HOST) return@MockEngine mirrorAnswer(request)
        onRequest[request.url.encodedPath]?.invoke()
        if (answerAfterMs > 0) delay(answerAfterMs)
        answer(request)
    }

    val paths: List<String> get() = seen.map { it.path }

    /**
     * The engine answers on its own threads, and the app sends two requests at once (a search and the status check
     * beside it). A plain list can lose one of two entries written at the same moment; a status request that a
     * test then did not count is how that showed.
     */
    private val recording = Mutex()

    /**
     * @param withMirror the build knows the pack mirror ([mirror])
     * @param packKeys   the keys pack lists are checked against; null: the ones built into the app
     * @param withDirect the build may ask Open Food Facts itself ([off])
     */
    fun access(
        packDirectory: String = "no-packs-in-this-test",
        openPack: (String) -> SqlDriver = { error("This test installs no packs") },
        appKey: String? = null,
        versionCode: Int? = null,
        closeConnections: () -> Unit = {},
        withMirror: Boolean = false,
        packKeys: List<String>? = null,
        withDirect: Boolean = false,
    ) = ServerAccess(
        ServerConfig(
            BASE_URL, "0.1-test", appKey, versionCode, if (withMirror) PackMirror(MIRROR_URL, setOf(MIRROR_FILE_HOST)) else null,
            if (withDirect) OpenFoodFacts(OFF_URL, "Android", PROJECT_URL) else null,
        ),
        engine, packDirectory, openPack, closeConnections, packKeys ?: PackSigningKeys.PINNED,
    )

    private fun seen(request: HttpRequestData) = Seen(
        request.method.value, request.url.encodedPath, request.url.encodedQuery,
        request.headers.entries().associate { it.key to it.value.joinToString(",") }, request.url.host,
    )

    private suspend fun MockRequestHandleScope.mirrorAnswer(request: HttpRequestData): HttpResponseData {
        recording.withLock { mirror.seen.add(seen(request)) }
        if (mirror.down) throw IllegalStateException("no network")
        val path = request.url.encodedPath
        val file = path.substringAfterLast('/')
        return when (request.url.host) {
            MIRROR_HOST -> {
                mirror.failWith?.let { return json("""{"message":"mirror"}""", it) }
                if (!path.startsWith("$MIRROR_PATH/")) return notFound()
                if (file != MIRROR_MANIFEST && file !in mirror.files || file == MIRROR_MANIFEST && mirror.manifest == null) return notFound()
                // As GitHub: a short-lived address of the file store, with a token nobody else may see.
                redirect(mirror.redirectTo ?: "https://$MIRROR_FILE_HOST/store/$file?token=$MIRROR_TOKEN")
            }
            MIRROR_FILE_HOST -> when {
                mirror.redirectTwice -> redirect("https://$MIRROR_FILE_HOST/again/$file")
                file == MIRROR_MANIFEST -> mirror.manifest?.let { json(it) } ?: notFound()
                else -> mirror.files[file]?.let { file(request, it, mirror.cutDownloadsAfter) } ?: notFound()
            }
            else -> throw IllegalStateException("A request to ${request.url.host} left the app")
        }
    }

    private suspend fun MockRequestHandleScope.offAnswer(request: HttpRequestData): HttpResponseData {
        recording.withLock { off.seen.add(seen(request)) }
        off.onRequest?.invoke()
        if (off.down) throw IllegalStateException("no network")
        off.failWith?.let { return json("""{"error":"busy"}""", it) }
        off.body?.let { return json(it) }
        val path = request.url.encodedPath
        return when {
            path.startsWith(OpenFoodFacts.PRODUCT_PATH) -> {
                val digits = path.removePrefix(OpenFoodFacts.PRODUCT_PATH)
                val product = off.products[digits]
                when {
                    product != null -> json("""{"code":"$digits","product":$product,"status":1,"status_verbose":"product found"}""")
                    off.unknownAsOk -> json("""{"code":"$digits","status":0,"status_verbose":"no code or invalid code"}""")
                    else -> json("""{"code":"$digits","status":0,"status_verbose":"product not found"}""", HttpStatusCode.NotFound)
                }
            }
            path == OpenFoodFacts.SEARCH_PATH -> {
                val rows = off.search[request.url.parameters["search_terms"]].orEmpty()
                json("""{"count":${rows.size},"page":1,"page_count":${rows.size},"page_size":20,"products":[${rows.joinToString(",")}],"skip":0}""")
            }
            else -> notFound()
        }
    }

    private fun MockRequestHandleScope.redirect(to: String) = respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, to))

    private suspend fun MockRequestHandleScope.answer(request: HttpRequestData): HttpResponseData {
        val path = request.url.encodedPath
        recording.withLock { seen.add(seen(request)) }
        if (down) throw IllegalStateException("no network")
        failWith?.let { return json("""{"error":"server"}""", it) }
        return when {
            path == "$API/foods/search" -> json(search[request.url.parameters["q"]] ?: """{"foods":[]}""")
            path.startsWith("$API/foods/") ->
                foods[path.substringAfterLast('/').toLongOrNull()]?.let { json(it) } ?: notFound()
            path.startsWith("$API/barcodes/") -> {
                val digits = path.substringAfterLast('/')
                when {
                    digits in barcodesUnavailable ->
                        json("""{"error":"not_found","reason":"live_lookup_unavailable","gtin":"$digits"}""", HttpStatusCode.NotFound)
                    else -> barcodes[digits]?.let { json(it) }
                        ?: json("""{"error":"not_found","reason":"not_in_any_source","gtin":"$digits"}""", HttpStatusCode.NotFound)
                }
            }
            path == "$API/status" -> status?.let { json(it) } ?: notFound()
            path == "$API/packs/manifest" -> manifest?.let { json(it) } ?: json("""{"packs":[]}""")
            else -> files[path]?.let { file(request, it, cutDownloadsAfter) } ?: notFound()
        }
    }

    /** A file with `Range: bytes=N-` support, like the real server and the proxy in front of it. */
    private fun MockRequestHandleScope.file(request: HttpRequestData, bytes: ByteArray, cutAfter: Int?): HttpResponseData {
        val from = request.headers[HttpHeaders.Range]?.takeUnless { ignoreRange }
            ?.removePrefix("bytes=")?.substringBefore('-')?.toIntOrNull()
        if (from != null && from >= bytes.size) {
            return respond(ByteArray(0), HttpStatusCode.RequestedRangeNotSatisfiable, headersOf(HttpHeaders.ContentRange, "bytes */${bytes.size}"))
        }
        val start = from ?: 0
        val end = cutAfter?.let { minOf(bytes.size, start + it) } ?: bytes.size
        val body = bytes.copyOfRange(start, end)
        return if (from == null) {
            respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/gzip"))
        } else {
            respond(
                body, HttpStatusCode.PartialContent,
                headersOf(HttpHeaders.ContentRange to listOf("bytes $start-${bytes.size - 1}/${bytes.size}"), HttpHeaders.ContentType to listOf("application/gzip")),
            )
        }
    }

    private fun MockRequestHandleScope.json(body: String, status: HttpStatusCode = HttpStatusCode.OK) =
        respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))

    private fun MockRequestHandleScope.notFound() = json("""{"error":"not_found"}""", HttpStatusCode.NotFound)

    companion object {
        const val BASE_URL = "https://server.test"
        const val API = "/api/app/v1"
        private const val SERVER_HOST = "server.test"

        const val OFF_HOST = "off.test"
        const val OFF_URL = "https://$OFF_HOST"
        const val PROJECT_URL = "https://project.test/nutritrack"

        /**
         * A product as Open Food Facts gives it with the fields the app asks for. Values per 100 g; [extra] is put
         * into the object as it is (`"serving_size":"30 g","serving_quantity":30`).
         */
        fun offProduct(
            code: String,
            name: String?,
            kcal: Double?,
            protein: Double? = 10.0,
            fat: Double? = 5.0,
            carbs: Double? = 20.0,
            brands: String? = null,
            extra: String = "",
        ): String {
            val nutriments = listOfNotNull(
                kcal?.let { """"energy-kcal_100g":$it""" }, protein?.let { """"proteins_100g":$it""" }, fat?.let { """"fat_100g":$it""" },
                carbs?.let { """"carbohydrates_100g":$it""" },
            ).joinToString(",")
            val fields = listOfNotNull(
                """"code":"$code"""", name?.let { """"product_name":"$it"""" }, brands?.let { """"brands":"$it"""" },
                """"nutriments":{$nutriments}""", extra.ifEmpty { null },
            )
            return fields.joinToString(",", "{", "}")
        }

        const val MIRROR_HOST = "mirror.test"
        const val MIRROR_FILE_HOST = "files.mirror.test"
        const val MIRROR_PATH = "/owner/app/releases/download/packs-latest"
        const val MIRROR_URL = "https://$MIRROR_HOST$MIRROR_PATH"
        const val MIRROR_MANIFEST = "manifest.signed.json"
        const val MIRROR_TOKEN = "secret-of-this-download"

        private val json = Json { encodeDefaults = true }

        /** A `food` row as the server sends it. */
        fun food(
            id: Long, name: String, kcal: Double?, source: String = "fdc_sr_legacy", sourceRef: String = id.toString(),
            brand: String? = null, state: String = "unknown", energyDense: Long = 0, active: Long = 1,
        ) = ApiFood(
            id = id, source = source, source_ref = sourceRef, name_en = name, brand = brand,
            search_name = listOfNotNull(brand, name).joinToString(" ").lowercase(), state = state, kcal_100g = kcal,
            energy_nutrient_id = 1008, confidence = if (source == "fdc_branded") 3 else 4,
            is_generic = if (source == "fdc_branded") 0 else 1, energy_dense = energyDense, active = active,
        )

        /** The body of a search answer. */
        fun searchAnswer(vararg foods: ApiFood): String =
            """{"foods":${json.encodeToString(ListSerializer(ApiFood.serializer()), foods.toList())}}"""

        /** The body of a food detail with no child rows. */
        fun detail(food: ApiFood): String = """{"food":${json.encodeToString(ApiFood.serializer(), food)}}"""
    }
}
