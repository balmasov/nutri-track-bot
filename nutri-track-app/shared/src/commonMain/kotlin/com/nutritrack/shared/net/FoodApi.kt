package com.nutritrack.shared.net

import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlin.time.Duration

/**
 * The server gave no usable answer. Callers fall back to what is on the phone for every reason; nothing here is
 * shown to the user as an error dialog.
 */
class RemoteException(
    val reason: Reason,
    message: String,
    cause: Throwable? = null,
    /** The HTTP status of a [Reason.REJECTED] answer. */
    val status: Int? = null,
) : Exception(message, cause) {
    /** False: the app refused the request itself, nothing left the phone. */
    val sent: Boolean get() = reason != Reason.OFFLINE_ONLY && reason != Reason.UPDATE_REQUIRED

    /**
     * The server is not there: no connection, a timeout, or it answered that it is broken (5xx). Only then does the
     * app look elsewhere (the pack mirror). An answer of a server that works, "not found", "too many requests" or
     * a refused app key included, is an answer.
     */
    val serverDown: Boolean
        get() = reason == Reason.UNREACHABLE || (reason == Reason.REJECTED && status != null && status in 500..599)

    enum class Reason {
        /** The app is in offline-only mode: nothing was sent. */
        OFFLINE_ONLY,

        /** No connection, a timeout, or the connection broke. */
        UNREACHABLE,

        /** The server answered with an error status (busy, rate limited, app key, a failure). */
        REJECTED,

        /** The answer is not what the contract says. */
        INVALID,

        /** The server no longer supports this version of the app: nothing was sent. */
        UPDATE_REQUIRED,
    }
}

/** A file that could not be written while downloading. Not a network problem, so it is passed on as it is. */
class StorageException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** What the server says about a barcode. */
sealed interface BarcodeReply {
    data class Found(val response: ApiBarcodeResponse) : BarcodeReply

    /** No source has the product. [retryLater]: the live Open Food Facts lookup could not be made, so it may exist. */
    data class Unknown(val retryLater: Boolean) : BarcodeReply
}

/**
 * The app food API of our server (`docs/api/app-food-api.yaml`): search, one food, barcode, the pack manifest and
 * pack files. Requests carry the query or the barcode and nothing about the user. Every failure is a
 * [RemoteException].
 *
 * @param status asked along with the calls which app versions the server supports; null: never
 */
class FoodApi(
    private val http: AppHttp,
    private val log: RequestLog? = null,
    private val status: AppStatusCheck? = null,
) {
    private val json = Json { ignoreUnknownKeys = true }

    /** @param lang `en` or `ru`: the language of the app's interface */
    suspend fun search(query: String, lang: String, limit: Int): List<ApiFood> {
        val (status, body) = get("$BASE/foods/search", RequestLog.Kind.SEARCH, query) {
            parameter("q", query)
            parameter("lang", lang)
            parameter("limit", limit)
        }
        if (status != HttpStatusCode.OK) throw rejected(status)
        return decode(ApiSearchResponse.serializer(), body).foods
    }

    /**
     * The food with its portions, label serving, aliases, barcodes and raw/cooked pairs; null when there is none.
     *
     * @param within not null: the whole request may take no longer (for a caller that can do without the answer);
     *               after that it fails like an unreachable server
     */
    suspend fun food(id: Long, within: Duration? = null): ApiFoodDetail? {
        val (status, body) = get("$BASE/foods/$id", RequestLog.Kind.FOOD, id.toString()) {
            if (within != null) timeout { requestTimeoutMillis = within.inWholeMilliseconds }
        }
        return when (status) {
            HttpStatusCode.OK -> decode(ApiFoodDetail.serializer(), body)
            HttpStatusCode.NotFound -> null
            else -> throw rejected(status)
        }
    }

    /** @param code 8 or 12 to 14 digits; leading zeros do not matter */
    suspend fun barcode(code: String): BarcodeReply {
        val (status, body) = get("$BASE/barcodes/$code", RequestLog.Kind.BARCODE, code)
        return when (status) {
            HttpStatusCode.OK -> BarcodeReply.Found(decode(ApiBarcodeResponse.serializer(), body))
            HttpStatusCode.NotFound -> {
                val error = runCatching { json.decodeFromString(ApiError.serializer(), body) }.getOrNull()
                BarcodeReply.Unknown(retryLater = error?.reason == REASON_LIVE_LOOKUP_UNAVAILABLE)
            }
            else -> throw rejected(status)
        }
    }

    suspend fun manifest(): PackManifest {
        val (status, body) = get("$BASE/packs/manifest", RequestLog.Kind.PACK_LIST, "manifest")
        if (status != HttpStatusCode.OK) throw rejected(status)
        return decode(PackManifest.serializer(), body)
    }

    /**
     * Downloads a pack file from byte [offset] on (`Range`), so a broken download goes on where it stopped.
     *
     * @param path    as the manifest gives it
     * @param onStart called once with the offset the data really starts at: [offset], or 0 when the server sent
     *                the whole file
     * @param onBytes the next [Int] bytes of the buffer
     * @return false when the server cannot serve the range (the partial file is longer than the file)
     */
    suspend fun download(
        path: String,
        offset: Long,
        onStart: suspend (Long) -> Unit,
        onBytes: suspend (ByteArray, Int) -> Unit,
    ): Boolean = logged(RequestLog.Kind.PACK_FILE, path, { if (it) RequestLog.Outcome.ANSWERED else RequestLog.Outcome.NOT_FOUND }) {
        http.client.prepareGet(http.url(path)) { fileRequest(offset) }.execute { it.receiveFile(offset, onStart, onBytes) }
    }

    // The parameter is not called "build": inside the request block that name is HttpRequestBuilder.build().
    private suspend fun get(
        path: String,
        kind: RequestLog.Kind,
        detail: String,
        request: HttpRequestBuilder.() -> Unit = {},
    ): Pair<HttpStatusCode, String> = logged(kind, detail, { (status, _) -> outcomeOf(status) }) {
        val response = http.client.get(http.url(path)) { request(this) }
        response.status to response.bodyAsText()
    }

    /**
     * [guarded], and the request goes into the [log] with its outcome. A request that was refused (offline-only mode,
     * update required) never left the phone and is not logged; a cancelled one (a newer search) is logged as failed if it got that far.
     */
    private suspend fun <T> logged(
        kind: RequestLog.Kind,
        detail: String,
        outcome: (T) -> RequestLog.Outcome,
        block: suspend () -> T,
    ): T {
        status?.beforeCall()
        val result = try {
            guarded(block)
        } catch (e: RemoteException) {
            if (e.sent) log?.record(kind, detail, RequestLog.Outcome.FAILED)
            throw e
        } catch (e: CancellationException) {
            log?.record(kind, detail, RequestLog.Outcome.FAILED)
            throw e
        }
        log?.record(kind, detail, outcome(result))
        return result
    }

    private fun outcomeOf(status: HttpStatusCode) = when {
        status == HttpStatusCode.OK || status == HttpStatusCode.PartialContent -> RequestLog.Outcome.ANSWERED
        status == HttpStatusCode.NotFound -> RequestLog.Outcome.NOT_FOUND
        else -> RequestLog.Outcome.FAILED
    }

    private fun <T> decode(serializer: DeserializationStrategy<T>, body: String): T = decodeAnswer(json, serializer, body)

    companion object {
        const val BASE = "/api/app/v1"

        /** The server takes queries of 2 to 100 characters and at most 50 results. */
        const val MIN_QUERY_LENGTH = 2
        const val MAX_QUERY_LENGTH = 100
        const val MAX_LIMIT = 50

        private const val REASON_LIVE_LOOKUP_UNAVAILABLE = "live_lookup_unavailable"

        /** The first byte of `Content-Range: bytes 1000-1999/2000`. */
        internal fun contentRangeStart(header: String?): Long? =
            header?.substringAfter("bytes ", "")?.substringBefore('-')?.trim()?.toLongOrNull()
    }
}

private const val DOWNLOAD_BUFFER = 64 * 1024
private const val DOWNLOAD_SOCKET_TIMEOUT_MS = 30_000L

/** Turns everything that can go wrong with a request into a [RemoteException]. */
internal suspend fun <T> guarded(block: suspend () -> T): T = try {
    block()
} catch (e: RemoteException) {
    throw e
} catch (e: StorageException) {
    throw e
} catch (e: OfflineOnlyException) {
    throw RemoteException(RemoteException.Reason.OFFLINE_ONLY, "Offline-only mode", e)
} catch (e: UpdateRequiredException) {
    throw RemoteException(RemoteException.Reason.UPDATE_REQUIRED, "The app needs an update", e)
} catch (e: CancellationException) {
    // The caller was cancelled (a newer search, the screen was left): pass it on. Anything else that arrives
    // as a cancellation is a request that did not finish.
    currentCoroutineContext().ensureActive()
    throw RemoteException(RemoteException.Reason.UNREACHABLE, "The request was cancelled", e)
} catch (e: Exception) {
    throw RemoteException(RemoteException.Reason.UNREACHABLE, "The server is not reachable", e)
}

internal fun <T> decodeAnswer(json: Json, serializer: DeserializationStrategy<T>, body: String): T = try {
    json.decodeFromString(serializer, body)
} catch (e: SerializationException) {
    throw RemoteException(RemoteException.Reason.INVALID, "The server's answer is not valid", e)
} catch (e: IllegalArgumentException) {
    throw RemoteException(RemoteException.Reason.INVALID, "The server's answer is not valid", e)
}

internal fun rejected(status: HttpStatusCode) =
    RemoteException(RemoteException.Reason.REJECTED, "The server answered HTTP ${status.value}", status = status.value)

/** The body as text, refused when it is longer than [limit] bytes: these answers are small, whatever a host sends. */
internal suspend fun HttpResponse.textUpTo(limit: Int, what: String): String {
    val channel = bodyAsChannel()
    val buffer = ByteArray(limit + 1)
    var size = 0
    while (size <= limit) {
        val read = channel.readAvailable(buffer, size, buffer.size - size)
        if (read < 0) break
        size += read
    }
    if (size > limit) throw RemoteException(RemoteException.Reason.INVALID, "$what is too long")
    return buffer.decodeToString(0, size)
}

/** A file download from byte [offset] on: no limit on the whole request, a limit on every wait for data. */
internal fun HttpRequestBuilder.fileRequest(offset: Long) {
    if (offset > 0) header(HttpHeaders.Range, "bytes=$offset-")
    timeout {
        requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
        socketTimeoutMillis = DOWNLOAD_SOCKET_TIMEOUT_MS
    }
}

/**
 * Reads the answer to a [fileRequest] (see [FoodApi.download] for the parameters).
 *
 * @return false when the server cannot serve the range
 */
internal suspend fun HttpResponse.receiveFile(
    offset: Long,
    onStart: suspend (Long) -> Unit,
    onBytes: suspend (ByteArray, Int) -> Unit,
): Boolean {
    val start = when (status) {
        HttpStatusCode.PartialContent -> FoodApi.contentRangeStart(headers[HttpHeaders.ContentRange]) ?: offset
        HttpStatusCode.OK -> 0L
        HttpStatusCode.RequestedRangeNotSatisfiable -> return false
        else -> throw rejected(status)
    }
    if (start != offset && start != 0L) {
        throw RemoteException(RemoteException.Reason.INVALID, "Asked for bytes from $offset, got them from $start")
    }
    onStart(start)
    val channel = bodyAsChannel()
    val buffer = ByteArray(DOWNLOAD_BUFFER)
    while (true) {
        val read = channel.readAvailable(buffer, 0, buffer.size)
        if (read < 0) break
        if (read > 0) onBytes(buffer, read)
    }
    return true
}
