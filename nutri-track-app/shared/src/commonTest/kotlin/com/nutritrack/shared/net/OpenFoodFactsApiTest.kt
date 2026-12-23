package com.nutritrack.shared.net

import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.support.FakeServer
import com.nutritrack.shared.support.MutableClock
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * Open Food Facts asked by the phone itself (S5-02 part 4): what the two requests carry, how the answers are read,
 * and that the app keeps to a budget well below the limits Open Food Facts publishes.
 */
class OpenFoodFactsApiTest {
    private val clock = MutableClock()
    private val server = FakeServer()
    private val log = RequestLog(clock)
    private var offlineOnly = false
    private val http = AppHttp(server.access(appKey = "build-key", withDirect = true).config, server.engine) { offlineOnly }
    private val api = OpenFoodFactsApi(http, log, clock)

    private val nutella = FakeServer.offProduct(
        "3017620422003", "Nutella", 539.0, protein = 6.3, fat = 30.9, carbs = 57.5, brands = "Ferrero",
        extra = """"serving_size":"15 g","serving_quantity":15,"product_quantity":"400","product_quantity_unit":"g",""" +
            """"countries_tags":["en:france","en:united-states"],"last_modified_t":1797900679""",
    )

    @Test
    fun aProductIsAskedForByItsBarcodeAndTheRequestSaysNothingAboutTheUser() = runTest {
        server.off.products["3017620422003"] = nutella
        val product = assertNotNull(api.product("3017620422003"))

        val seen = server.off.seen.single()
        assertEquals("GET", seen.method)
        assertEquals("/api/v2/product/3017620422003", seen.path)
        assertEquals("fields=" + OpenFoodFactsApi.FIELDS.replace(",", "%2C"), seen.query)
        // The app, its version and platform, and the project's page: no key of our server, no cookie, no account.
        assertEquals("NutriTrack/0.1-test (Android; +https://project.test/nutritrack)", seen.headers[HttpHeaders.UserAgent])
        assertNull(seen.headers[AppHttp.APP_KEY_HEADER])
        assertNull(seen.headers[HttpHeaders.Cookie])
        assertNull(seen.headers[HttpHeaders.Authorization])
        assertFalse(seen.headers.values.any { '@' in it }, "no email address goes to Open Food Facts")
        assertEquals(emptyList(), server.seen, "our server is not asked by this class")

        assertEquals("3017620422003", product.code)
        assertEquals("Nutella", product.productName)
        assertEquals("Ferrero", product.brands)
        assertEquals(Nutrients(539.0, 6.3, 30.9, 57.5, null, null, null), product.per100)
        assertEquals("15 g", product.servingSize)
        assertEquals(15.0, product.servingQuantity)
        assertEquals(400.0, product.packageQuantity)
        assertEquals("en:france,en:united-states", product.countriesTags)
        assertEquals(1797900679L, product.lastModifiedT)
        assertEquals("api", product.origin)
    }

    @Test
    fun aShortBarcodeIsSentWithItsLeadingZerosAndTheProductIsKeptUnderTheBarcodeAsked() = runTest {
        // A UPC-A as the app keeps it (no leading zeros); Open Food Facts files it as 13 digits.
        server.off.products["0041143051603"] = FakeServer.offProduct("0041143051603", "Oat bites", 400.0)
        assertEquals("41143051603", api.product("41143051603")?.code)
        assertEquals("/api/v2/product/0041143051603", server.off.paths.single())

        // An answer filed under another form of the code is still the product of the barcode that was asked.
        server.off.products["0000012345670"] = FakeServer.offProduct("12345670", "Small pack", 100.0)
        assertEquals("12345670", api.product("12345670")?.code)
        server.off.products["0000000096619"] = FakeServer.offProduct("00096619", "Tiny", 50.0)
        assertEquals("96619", api.product("96619")?.code)
    }

    @Test
    fun anUnknownBarcodeIsNotFoundInBothFormsOfTheAnswer() = runTest {
        assertNull(api.product("4006381333931")) // 404 with status 0
        server.off.unknownAsOk = true
        assertNull(api.product("4006381333931")) // 200 with status 0
        assertEquals(listOf(RequestLog.Outcome.NOT_FOUND, RequestLog.Outcome.NOT_FOUND), log.requests.value.map { it.outcome })
    }

    @Test
    fun aProductWithoutEnergyOrWithImpossibleValuesIsNotUsed() = runTest {
        server.off.products["4006381333931"] = FakeServer.offProduct("4006381333931", "No energy", kcal = null)
        assertNull(api.product("4006381333931"))
        // Values of a serving typed in as values of 100 g: more than a food can hold.
        server.off.products["4006381333931"] = FakeServer.offProduct("4006381333931", "Per pack", kcal = 1200.0)
        assertNull(api.product("4006381333931"))
        server.off.products["4006381333931"] = FakeServer.offProduct("4006381333931", "Too much", kcal = 400.0, protein = 60.0, fat = 30.0, carbs = 40.0)
        assertNull(api.product("4006381333931"))
    }

    @Test
    fun aSearchSendsTheTextOnceAndKeepsTheProductsWithValues() = runTest {
        server.off.search["oat bites"] = listOf(
            FakeServer.offProduct("0041143051603", "Oat bites", 400.0, brands = "Test"),
            FakeServer.offProduct("4006381333931", "Oat bites, no values", kcal = null),
            FakeServer.offProduct("3017620422003", "Oat spread", 539.0),
            FakeServer.offProduct("3017620422003", "Oat spread again", 539.0),
            """{"product_name":"No barcode","nutriments":{"energy-kcal_100g":100}}""",
        )
        val found = api.search("oat bites", limit = 20)
        assertEquals(listOf("41143051603" to "Oat bites", "3017620422003" to "Oat spread"), found.map { it.code to it.productName })

        val seen = server.off.seen.single()
        assertEquals("/cgi/search.pl", seen.path)
        val query = seen.query.split('&').associate { it.substringBefore('=') to it.substringAfter('=') }
        assertEquals("oat+bites", query["search_terms"]?.replace("%20", "+"))
        assertEquals("1", query["search_simple"])
        assertEquals("process", query["action"])
        assertEquals("1", query["json"])
        assertEquals("20", query["page_size"])
        assertEquals(OpenFoodFactsApi.FIELDS.replace(",", "%2C"), query["fields"])
        assertEquals(setOf("search_terms", "search_simple", "action", "json", "page_size", "fields"), query.keys)
        assertEquals("NutriTrack/0.1-test (Android; +https://project.test/nutritrack)", seen.headers[HttpHeaders.UserAgent])
        assertNull(seen.headers[AppHttp.APP_KEY_HEADER])

        // Never more than a page of 20, whatever a caller asks for.
        api.search("oat bites", limit = 500)
        assertTrue(server.off.seen.last().query.contains("page_size=20"))
    }

    @Test
    fun noAnswerAnErrorAndGarbageAreFailuresNotProducts() = runTest {
        server.off.down = true
        assertEquals(RemoteException.Reason.UNREACHABLE, assertFailsWith<RemoteException> { api.product("3017620422003") }.reason)
        server.off.down = false
        server.off.failWith = HttpStatusCode.InternalServerError
        assertEquals(500, assertFailsWith<RemoteException> { api.search("rice", 20) }.status)
        server.off.failWith = null
        server.off.body = "<html>maintenance</html>"
        assertEquals(RemoteException.Reason.INVALID, assertFailsWith<RemoteException> { api.product("3017620422003") }.reason)
        server.off.body = """{"count":0}"""
        assertEquals(RemoteException.Reason.INVALID, assertFailsWith<RemoteException> { api.search("rice", 20) }.reason)
        assertEquals(List(4) { RequestLog.Outcome.FAILED }, log.requests.value.map { it.outcome })
    }

    @Test
    fun theAppKeepsToItsOwnBudgetWellBelowThePublishedLimits() = runTest {
        // Open Food Facts allows one address 15 product reads and 10 searches a minute.
        assertTrue(OpenFoodFactsApi.PRODUCTS_PER_MINUTE <= 15 / 2 + 1)
        assertTrue(OpenFoodFactsApi.SEARCHES_PER_MINUTE <= 10 / 2)

        repeat(OpenFoodFactsApi.PRODUCTS_PER_MINUTE) {
            api.product("3017620422003")
            clock.advance(1.seconds)
        }
        assertFailsWith<OpenFoodFactsApi.TooOften> { api.product("3017620422003") }
        assertEquals(OpenFoodFactsApi.PRODUCTS_PER_MINUTE, server.off.seen.size, "the lookup over the budget was not sent")
        assertEquals(OpenFoodFactsApi.PRODUCTS_PER_MINUTE, log.requests.value.size, "and is not in the log: nothing left the phone")

        // Searches have a budget of their own.
        repeat(OpenFoodFactsApi.SEARCHES_PER_MINUTE) { api.search("rice", 20) }
        assertFailsWith<OpenFoodFactsApi.TooOften> { api.search("rice", 20) }
        assertEquals(OpenFoodFactsApi.PRODUCTS_PER_MINUTE + OpenFoodFactsApi.SEARCHES_PER_MINUTE, server.off.seen.size)

        // A minute after the first lookup one more may go, and only one.
        clock.advance(60.seconds - OpenFoodFactsApi.PRODUCTS_PER_MINUTE.seconds)
        api.product("3017620422003")
        assertFailsWith<OpenFoodFactsApi.TooOften> { api.product("3017620422003") }
    }

    @Test
    fun afterTooManyRequestsOrBusyNothingIsAskedForAMinute() = runTest {
        for (status in listOf(HttpStatusCode.TooManyRequests, HttpStatusCode.ServiceUnavailable)) {
            val host = FakeServer()
            val time = MutableClock()
            val direct = OpenFoodFactsApi(AppHttp(host.access(withDirect = true).config, host.engine) { false }, clock = time)
            host.off.failWith = status
            assertEquals(status.value, assertFailsWith<RemoteException> { direct.search("rice", 20) }.status)
            host.off.failWith = null
            assertFailsWith<OpenFoodFactsApi.TooOften> { direct.search("rice", 20) }
            assertFailsWith<OpenFoodFactsApi.TooOften> { direct.product("3017620422003") }
            time.advance(OpenFoodFactsApi.BACK_OFF - 1.seconds)
            assertFailsWith<OpenFoodFactsApi.TooOften> { direct.product("3017620422003") }
            assertEquals(1, host.off.seen.size, status.toString())
            time.advance(1.seconds)
            direct.product("3017620422003")
            assertEquals(2, host.off.seen.size, status.toString())
        }
    }

    @Test
    fun oneRequestAtATimeAndAReplacedSearchIsTakenOffTheWire() = runTest {
        val arrived = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var cancelledOnTheWire = false
        server.off.onRequest = {
            if (server.off.seen.size == 1) {
                arrived.complete(Unit)
                try {
                    release.await()
                } catch (e: CancellationException) {
                    cancelledOnTheWire = true
                    throw e
                }
            }
        }
        val first = launch { api.search("oat", 20) }
        arrived.await()
        // The user typed on: the newer search waits its turn while the older one is still out.
        val second = async { api.search("oat bites", 20) }
        advanceUntilIdle()
        assertEquals(1, server.off.seen.size)

        first.cancelAndJoin()
        assertTrue(cancelledOnTheWire, "the request of the replaced search was cancelled, not left to finish")
        assertEquals(emptyList(), second.await())
        assertEquals(listOf("search_terms=oat&", "search_terms=oat+bites&"), server.off.seen.map { it.query.replace("%20", "+").substringBefore("search_simple") })
        // Both are in Privacy's log, the replaced one as not answered.
        assertEquals(
            listOf("oat bites" to RequestLog.Outcome.ANSWERED, "oat" to RequestLog.Outcome.FAILED),
            log.requests.value.map { it.detail to it.outcome },
        )
    }

    @Test
    fun theLogRecordsDirectLookupsWithWhatTheyCarried() = runTest {
        server.off.products["3017620422003"] = nutella
        api.product("3017620422003")
        api.product("41143051603")
        api.search("oat bites", 20)
        assertEquals(
            listOf(
                Triple(RequestLog.Kind.DIRECT_SEARCH, "oat bites", RequestLog.Outcome.ANSWERED),
                Triple(RequestLog.Kind.DIRECT_BARCODE, "0041143051603", RequestLog.Outcome.NOT_FOUND),
                Triple(RequestLog.Kind.DIRECT_BARCODE, "3017620422003", RequestLog.Outcome.ANSWERED),
            ),
            log.requests.value.map { Triple(it.kind, it.detail, it.outcome) },
        )
    }

    @Test
    fun offlineOnlyModeSendsNothingAndLogsNothing() = runTest {
        offlineOnly = true
        assertEquals(RemoteException.Reason.OFFLINE_ONLY, assertFailsWith<RemoteException> { api.product("3017620422003") }.reason)
        assertEquals(RemoteException.Reason.OFFLINE_ONLY, assertFailsWith<RemoteException> { api.search("rice", 20) }.reason)
        assertEquals(emptyList(), server.off.seen)
        assertEquals(emptyList(), log.requests.value)
    }

    @Test
    fun aBuildWithoutTheAddressNeverAsks() = runTest {
        val plain = OpenFoodFactsApi(AppHttp(server.access().config, server.engine) { false }, log, clock)
        assertFalse(plain.available)
        assertTrue(api.available)
        assertFailsWith<RemoteException> { plain.product("3017620422003") }
        assertFailsWith<RemoteException> { plain.search("rice", 20) }
        assertEquals(emptyList(), server.off.seen)
    }

    @Test
    fun theUserAgentNamesTheAppThePlatformAndTheProjectsPageWhenThereIsOne() {
        assertEquals("NutriTrack/1.2 (Android; +https://project.test)", OpenFoodFacts("https://off.test", "Android", "https://project.test").userAgent("1.2"))
        // The page is a placeholder of the build: without it the app still says what it is.
        assertEquals("NutriTrack/1.2 (Android)", OpenFoodFacts("https://off.test", "Android").userAgent("1.2"))
        assertEquals("NutriTrack/1.2 (iOS)", OpenFoodFacts("https://off.test/", " iOS ", "  ").userAgent("1.2"))
        assertNull(OpenFoodFacts.of("", "Android"))
        assertNull(OpenFoodFacts.of("   ", "Android"))
        assertEquals("https://world.openfoodfacts.org", assertNotNull(OpenFoodFacts.of(" https://world.openfoodfacts.org/ ", "Android")).root)
        assertFailsWith<IllegalArgumentException> { OpenFoodFacts("https://off.test/api", "Android") }
        assertFailsWith<IllegalArgumentException> { OpenFoodFacts("not an address", "Android") }
    }
}
