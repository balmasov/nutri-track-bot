package com.nutritrack.shared.support

import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.net.ApiFood
import com.nutritrack.shared.net.ServerAccess
import com.nutritrack.shared.net.ServerConfig
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.delay
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * Our server for tests: a Ktor [MockEngine] that answers the app food API from what the test put into it and
 * remembers every request it saw.
 */
class FakeServer {
    /** One request as the server saw it. */
    data class Seen(val method: String, val path: String, val query: String, val headers: Map<String, String>) {
        val target: String get() = if (query.isEmpty()) path else "$path?$query"
    }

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
        onRequest[request.url.encodedPath]?.invoke()
        if (answerAfterMs > 0) delay(answerAfterMs)
        answer(request)
    }

    val paths: List<String> get() = seen.map { it.path }

    fun access(
        packDirectory: String = "no-packs-in-this-test",
        openPack: (String) -> SqlDriver = { error("This test installs no packs") },
        appKey: String? = null,
        versionCode: Int? = null,
        closeConnections: () -> Unit = {},
    ) = ServerAccess(ServerConfig(BASE_URL, "0.1-test", appKey, versionCode), engine, packDirectory, openPack, closeConnections)

    private fun MockRequestHandleScope.answer(request: HttpRequestData): HttpResponseData {
        val path = request.url.encodedPath
        seen.add(
            Seen(
                request.method.value, path, request.url.encodedQuery,
                request.headers.entries().associate { it.key to it.value.joinToString(",") },
            ),
        )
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
            else -> files[path]?.let { file(request, it) } ?: notFound()
        }
    }

    /** A file with `Range: bytes=N-` support, like the real server and the proxy in front of it. */
    private fun MockRequestHandleScope.file(request: HttpRequestData, bytes: ByteArray): HttpResponseData {
        val from = request.headers[HttpHeaders.Range]?.takeUnless { ignoreRange }
            ?.removePrefix("bytes=")?.substringBefore('-')?.toIntOrNull()
        if (from != null && from >= bytes.size) {
            return respond(ByteArray(0), HttpStatusCode.RequestedRangeNotSatisfiable, headersOf(HttpHeaders.ContentRange, "bytes */${bytes.size}"))
        }
        val start = from ?: 0
        val end = cutDownloadsAfter?.let { minOf(bytes.size, start + it) } ?: bytes.size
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
