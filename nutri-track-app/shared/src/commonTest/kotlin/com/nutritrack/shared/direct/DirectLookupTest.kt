package com.nutritrack.shared.direct

import com.nutritrack.shared.app.FoodMode
import com.nutritrack.shared.barcode.ScanOutcome
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.product.ProductRef
import com.nutritrack.shared.net.OpenFoodFactsApi
import com.nutritrack.shared.net.RequestLog
import com.nutritrack.shared.support.ApiExamples
import com.nutritrack.shared.support.FakeServer
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.testCore
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * The last step of a lookup (S5-02 part 4): Open Food Facts asked by the phone itself. When it may be asked, what
 * happens to its answer on the phone, and the line that is shown the first time.
 */
class DirectLookupTest {
    private val clock = MutableClock()
    private val server = FakeServer().apply {
        off.products["0070000000031"] = FakeServer.offProduct(
            "0070000000031", "Test oat bites", 400.0, protein = 10.0, fat = 15.0, carbs = 60.0, brands = "Acme",
            extra = """"serving_size":"1 pouch (30 g)","serving_quantity":30""",
        )
        off.search["oat bites"] = listOf(
            FakeServer.offProduct("0070000000031", "Test oat bites", 400.0, protein = 10.0, fat = 15.0, carbs = 60.0, brands = "Acme"),
            FakeServer.offProduct("3017620422003", "Oat spread", 539.0, protein = 6.3, fat = 30.9, carbs = 57.5),
        )
    }
    private val core = testCore(clock, server.access(withDirect = true))
    private val direct = core.directLookup
    private val notices = mutableListOf<Boolean>()

    @Test
    fun itIsAllowedOnlyOnlineWithTheSwitchOnInABuildThatHasIt() {
        assertTrue(direct.available)
        assertTrue(direct.allowed(), "on by default")

        core.appState.setDirectLookup(false)
        assertFalse(direct.allowed())
        assertTrue(direct.available, "the switch is still there to turn it on again")
        core.appState.setDirectLookup(true)
        assertTrue(direct.allowed())

        core.appState.setFoodMode(FoodMode.OFFLINE_ONLY)
        assertFalse(direct.allowed())
        core.appState.setFoodMode(FoodMode.ONLINE)
        assertTrue(direct.allowed())

        // A build that never asks Open Food Facts, and a build without a server at all.
        val without = testCore(clock, FakeServer().access()).directLookup
        assertFalse(without.available)
        assertFalse(without.allowed())
        assertFalse(testCore(clock).directLookup.available)
    }

    @Test
    fun aProductFoundByItsBarcodeIsOnThePhoneAtOnceAndNamedAsReadDirectly() = runTest {
        val found = assertIs<DirectLookup.Barcode.Found>(direct.barcode(listOf("70000000031")) { notices += it })
        assertEquals("70000000031", found.gtin)
        assertTrue(found.product.direct)

        // The next lookup of it does not leave the phone: neither our server nor Open Food Facts is asked.
        val onPhone = assertNotNull(core.offProducts.find("70000000031"))
        assertTrue(onPhone.direct)
        assertEquals("Test oat bites", onPhone.productName)
        val again = assertIs<ScanOutcome.Found>(core.scanLookup.scanned("70000000031"))
        assertTrue(again.onPhone)
        assertEquals(FoodSource.OFF, again.product.source)
        assertTrue(again.product.direct, "the food sheet says \"Open Food Facts (direct)\"")
        assertEquals(30.0, again.product.serving?.size)
        assertEquals(1, server.off.seen.size)
        assertEquals(emptyList(), server.seen)
    }

    @Test
    fun whenOurServerOrADatabaseBringsTheProductItIsAnOrdinaryOneAgain() = runTest {
        assertIs<DirectLookup.Barcode.Found>(direct.barcode(listOf("70000000031")))
        assertTrue(assertNotNull(core.catalog.find(ProductRef.off("70000000031"))).direct)

        // Our server is back and answers the same barcode: its row replaces the one the phone fetched.
        clock.advance(1.seconds)
        server.barcodes["0070000000031"] = ApiExamples.BARCODE_OFF
        assertNotNull(assertNotNull(core.remoteFoods).barcode("70000000031", exact = true))
        val product = assertNotNull(core.catalog.find(ProductRef.off("70000000031")))
        assertFalse(product.direct)
        assertFalse(assertNotNull(core.offProducts.find("70000000031")).direct)

        // And fetched directly once more, it is marked once more.
        core.offProducts.storeDirect(assertNotNull(core.offProducts.find("70000000031")))
        assertTrue(assertNotNull(core.offProducts.find("70000000031")).direct)
    }

    @Test
    fun theCodesAnEightDigitNumberMayStandForAreAskedInTurn() = runTest {
        // 8 digits typed: an EAN-8, or a UPC-E that stands for a UPC-A. Open Food Facts knows the second.
        val candidates = com.nutritrack.shared.food.model.Gtin.candidates("01234565")
        assertEquals(2, candidates.size)
        server.off.products[candidates[1].padStart(13, '0')] = FakeServer.offProduct(candidates[1], "Soda", 42.0, protein = 0.0, fat = 0.0, carbs = 10.6)
        val found = assertIs<DirectLookup.Barcode.Found>(direct.barcode(candidates))
        assertEquals(candidates[1], found.gtin)
        assertEquals(candidates.map { "/api/v2/product/" + it.padStart(13, '0') }, server.off.paths)

        assertEquals(DirectLookup.Barcode.NotFound, direct.barcode(listOf("4006381333931")))
        assertEquals(DirectLookup.Barcode.NotFound, direct.barcode(emptyList()))
        assertNull(core.offProducts.find("4006381333931"))
    }

    @Test
    fun theLineAboutTheFirstDirectLookupIsShownOnceEver() = runTest {
        direct.search("oat bites") { notices += it }
        direct.barcode(listOf("70000000031")) { notices += it }
        direct.search("oat bites") { notices += it }
        assertEquals(listOf(true, false, false), notices)
        assertNotNull(core.appState.get().directNoticeShownAt)

        // It is remembered with the app's state, not with the screen.
        val later = DirectLookup(OpenFoodFactsApi(com.nutritrack.shared.net.AppHttp(server.access(withDirect = true).config, server.engine) { false }), core.appState, core.offProducts) { false }
        later.barcode(listOf("70000000031")) { notices += it }
        assertEquals(listOf(true, false, false, false), notices)
    }

    @Test
    fun aLookupThatIsNotAllowedSendsNothingAndShowsNoLine() = runTest {
        core.appState.setDirectLookup(false)
        assertEquals(DirectLookup.Barcode.NotAllowed, direct.barcode(listOf("70000000031")) { notices += it })
        assertEquals(DirectLookup.Search.NotAllowed, direct.search("oat bites") { notices += it })
        core.appState.setDirectLookup(true)
        core.appState.setFoodMode(FoodMode.OFFLINE_ONLY)
        assertEquals(DirectLookup.Barcode.NotAllowed, direct.barcode(listOf("70000000031")) { notices += it })
        assertEquals(DirectLookup.Search.NotAllowed, direct.search("oat bites") { notices += it })

        assertEquals(emptyList(), server.off.seen)
        assertEquals(emptyList(), notices)
        assertNull(core.appState.get().directNoticeShownAt)
        assertEquals(emptyList(), core.requestLog.requests.value)
    }

    @Test
    fun aSearchGivesProductsThatAreStoredOnlyWhenOneIsOpened() = runTest {
        val results = assertIs<DirectLookup.Search.Results>(direct.search("  oat bites  "))
        assertEquals(listOf("Test oat bites", "Oat spread"), results.products.map { it.productName })
        assertNull(core.offProducts.find("70000000031"), "a result that nobody opened is not kept")

        val kept = direct.keep(results.products[1])
        assertTrue(kept.direct)
        assertEquals("Oat spread", assertNotNull(core.catalog.find(ProductRef.off("3017620422003"))).name)
        assertNull(core.offProducts.find("70000000031"))

        // A text too short to search for is not sent.
        assertEquals(DirectLookup.Search.Results(emptyList()), direct.search("o"))
        assertEquals(1, server.off.seen.size)
    }

    @Test
    fun openingASearchResultThatIsOnThePhoneAlreadyKeepsThePhonesProduct() = runTest {
        // The product came with a database or from our server.
        server.barcodes["0070000000031"] = ApiExamples.BARCODE_OFF
        assertNotNull(assertNotNull(core.remoteFoods).barcode("70000000031", exact = true))
        val results = assertIs<DirectLookup.Search.Results>(direct.search("oat bites"))
        val kept = direct.keep(results.products[0])
        assertFalse(kept.direct)
        assertEquals("1 pouch (30 g)", kept.servingSize, "the row of the phone, not the one of the search")
    }

    @Test
    fun noAnswerIsAFailureAndTooManyLookupsAreSaidAsSuch() = runTest {
        server.off.down = true
        assertEquals(DirectLookup.Barcode.Failed(tooOften = false), direct.barcode(listOf("70000000031")))
        assertEquals(DirectLookup.Search.Failed(tooOften = false), direct.search("oat bites"))
        server.off.down = false
        server.off.failWith = HttpStatusCode.TooManyRequests
        assertEquals(DirectLookup.Search.Failed(tooOften = false), direct.search("oat bites"))
        server.off.failWith = null
        // Open Food Facts asked for a pause: the next lookups are not sent.
        assertEquals(DirectLookup.Barcode.Failed(tooOften = true), direct.barcode(listOf("70000000031")))
        assertEquals(DirectLookup.Search.Failed(tooOften = true), direct.search("oat bites"))
        assertEquals(3, server.off.seen.size)
        assertNull(core.offProducts.find("70000000031"))
    }

    @Test
    fun theScannerGetsTheProductTheFinalStateOrNotFound() = runTest {
        val found = assertIs<ScanOutcome.Found>(core.scanLookup.direct("70000000031") { notices += it })
        assertFalse(found.onPhone)
        assertFalse(found.implausible)
        assertTrue(found.product.direct)
        assertEquals(listOf(true), notices)

        assertEquals(ScanOutcome.NotFound("4006381333931"), core.scanLookup.direct("4006381333931"))
        server.off.down = true
        assertEquals(ScanOutcome.DirectFailed("4006381333931"), core.scanLookup.direct("4006381333931"))
        core.appState.setDirectLookup(false)
        assertEquals(ScanOutcome.Unreachable("4006381333931", serverDown = true), core.scanLookup.direct("4006381333931"))
        assertEquals(ScanOutcome.Unreachable("1", serverDown = true), testCore(clock).scanLookup.direct("1"))
    }

    @Test
    fun valuesThatLookWrongAreFlaggedLikeThoseOfAnyOpenFoodFactsProduct() = runTest {
        // 100 kcal cannot come from 30 g of fat: the label was mistyped. The product opens with the warning.
        server.off.products["4006381333931"] = FakeServer.offProduct("4006381333931", "Mistyped", 100.0, protein = 20.0, fat = 30.0, carbs = 40.0)
        assertTrue(assertIs<ScanOutcome.Found>(core.scanLookup.direct("4006381333931")).implausible)
        // Values no food can have are not taken at all.
        server.off.products["3017620422003"] = FakeServer.offProduct("3017620422003", "Impossible", 1500.0)
        assertEquals(ScanOutcome.NotFound("3017620422003"), core.scanLookup.direct("3017620422003"))
    }

    @Test
    fun aTypedEightDigitCodeIsTriedInBothMeanings() = runTest {
        val candidates = com.nutritrack.shared.food.model.Gtin.candidates("01234565")
        server.off.products[candidates[1].padStart(13, '0')] = FakeServer.offProduct(candidates[1], "Soda", 42.0, protein = 0.0, fat = 0.0, carbs = 10.6)
        val found = assertIs<ScanOutcome.Found>(core.scanLookup.direct(candidates[0], typedDigits = "01234565"))
        assertEquals(candidates[1], found.gtin)
    }

    @Test
    fun directLookupsAreInPrivacysLog() = runTest {
        direct.barcode(listOf("70000000031"))
        direct.search("oat bites")
        assertEquals(
            listOf(RequestLog.Kind.DIRECT_SEARCH to "oat bites", RequestLog.Kind.DIRECT_BARCODE to "0070000000031"),
            core.requestLog.requests.value.map { it.kind to it.detail },
        )
    }
}
