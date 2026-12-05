package com.nutritrack.shared.food.off

import com.nutritrack.shared.food.model.OffProduct
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** Settings of the Open Food Facts API client. OFF asks every app to send a User-Agent that names it. */
data class OffSettings(
    val enabled: Boolean = true,
    val baseUrl: String = "https://world.openfoodfacts.org",
    val userAgent: String = "NutriTrack/0.1 (open-source food logging app)",
    val maxPerMinute: Int = 10,
    /** A barcode OFF did not know is asked again only after this long. */
    val recheckAfter: Duration = 7.days,
)

/** Thrown when the OFF API cannot be reached or answers with an error. */
class OffApiException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Single-product lookups on the Open Food Facts API, rate limited ([OffSettings.maxPerMinute]). */
class OffApiClient(private val http: HttpClient, val settings: OffSettings, clock: Clock) {
    private val limiter = SlidingWindowRateLimiter(settings.maxPerMinute, 1.minutes, clock)
    private val json = Json { ignoreUnknownKeys = true }

    val enabled: Boolean get() = settings.enabled

    /** False when the per-minute budget is used up. */
    suspend fun tryAcquire(): Boolean = limiter.tryAcquire()

    /**
     * @return the product, or null if OFF does not know it (or has no energy for it)
     * @throws OffApiException on network/HTTP errors
     */
    suspend fun fetch(code: String): OffProduct? {
        val response = try {
            http.get("${settings.baseUrl}/api/v2/product/$code.json?fields=$FIELDS") {
                header("User-Agent", settings.userAgent)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw OffApiException("Open Food Facts API is not reachable: ${e.message}", e)
        }
        if (response.status == HttpStatusCode.NotFound) return null
        if (response.status != HttpStatusCode.OK) throw OffApiException("Open Food Facts API returned HTTP ${response.status.value}")
        val body = try {
            json.parseToJsonElement(response.bodyAsText()) as? JsonObject
        } catch (e: IllegalArgumentException) {
            throw OffApiException("Open Food Facts API returned invalid JSON", e)
        } ?: return null
        if ((body["status"] as? JsonPrimitive)?.intOrNull != 1) return null
        return OffProductParser.parse(body["product"], "api")
    }

    private companion object {
        const val FIELDS = "code,product_name,product_name_en,brands,nutriments,serving_size,serving_quantity," +
            "product_quantity,product_quantity_unit,countries_tags,last_modified_t"
    }
}

/** At most [permits] acquisitions in any [window]. */
class SlidingWindowRateLimiter(private val permits: Int, private val window: Duration, private val clock: Clock) {
    private val mutex = Mutex()
    private val times = ArrayDeque<Instant>()

    suspend fun tryAcquire(): Boolean = mutex.withLock {
        val now = clock.now()
        while (times.isNotEmpty() && times.first() <= now - window) times.removeFirst()
        if (times.size >= permits) return@withLock false
        times.addLast(now)
        true
    }
}
