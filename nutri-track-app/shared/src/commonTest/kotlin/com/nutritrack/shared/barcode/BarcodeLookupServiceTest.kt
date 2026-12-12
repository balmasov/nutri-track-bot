package com.nutritrack.shared.barcode

import com.nutritrack.shared.barcode.BarcodeLookupService.FoundFood
import com.nutritrack.shared.barcode.BarcodeLookupService.FoundOff
import com.nutritrack.shared.barcode.BarcodeLookupService.FoundUserProduct
import com.nutritrack.shared.barcode.BarcodeLookupService.NotFound
import com.nutritrack.shared.barcode.BarcodeLookupService.NotFoundReason
import com.nutritrack.shared.food.off.OffApiClient
import com.nutritrack.shared.food.off.OffSettings
import com.nutritrack.shared.label.LabelInput
import com.nutritrack.shared.label.ServingInput
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.assertClose
import com.nutritrack.shared.support.testCore
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days

class BarcodeLookupServiceTest {
    private val clock = MutableClock()
    private val requests = mutableListOf<String>()
    private var offline = false

    /** OFF answers for one product; any other code is unknown (status 0), as the real API does. */
    private val engine = MockEngine { request ->
        requests.add(request.url.toString())
        if (offline) throw IllegalStateException("no network")
        when {
            request.url.encodedPath.endsWith("/3017620422003.json") -> respond(
                """{"status":1,"product":{"code":"3017620422003","product_name":"Nutella","brands":"Ferrero",
                   "serving_quantity":15,"serving_size":"15 g","product_quantity":"400","product_quantity_unit":"g",
                   "nutriments":{"energy-kcal_100g":539,"proteins_100g":6.3,"fat_100g":30.9,"carbohydrates_100g":57.5}}}""",
                HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"),
            )
            request.url.encodedPath.endsWith("/0000000000500.json") -> respondError(HttpStatusCode.InternalServerError)
            else -> respond("""{"status":0,"status_verbose":"product not found"}""", HttpStatusCode.OK)
        }
    }
    private val api = OffApiClient(HttpClient(engine), OffSettings(maxPerMinute = 3), clock)
    private val core = testCore(clock, api).also(Fixtures::seed)
    private val barcodes = core.barcodes

    @Test
    fun fdcBrandedFoodsAreFoundInAnyGtinForm() = runTest {
        for (code in listOf("041143051603", "0041143051603", "41143051603", "00041143051603")) {
            val found = assertIs<FoundFood>(barcodes.lookup(code))
            assertEquals(Fixtures.GRANOLA, found.food.id)
        }
        assertEquals(emptyList(), requests) // never asked OFF
    }

    @Test
    fun unknownBarcodesAreAskedLiveOnceAndCached() = runTest {
        val found = assertIs<FoundOff>(barcodes.lookup("3017620422003"))
        assertEquals("Nutella", found.product.productName)
        assertEquals(400.0, found.product.packageQuantity)
        assertTrue(requests.single().startsWith("https://world.openfoodfacts.org/api/v2/product/3017620422003.json?fields="))
        // now it is on the device
        assertIs<FoundOff>(barcodes.lookup("3017620422003"))
        assertEquals(1, requests.size)
    }

    @Test
    fun aBarcodeOffDoesNotKnowIsNotAskedAgainForAWeek() = runTest {
        assertIs<NotFound>(barcodes.lookup("4006381333931"))
        assertIs<NotFound>(barcodes.lookup("4006381333931"))
        assertEquals(1, requests.size)
        clock.advance(8.days)
        assertIs<NotFound>(barcodes.lookup("4006381333931"))
        assertEquals(2, requests.size)
        assertEquals("0004006381333931".trimStart('0'), assertIs<NotFound>(barcodes.lookup("04006381333931")).gtin)
    }

    @Test
    fun offlineOrServerErrorsAreNotFoundAndTheBudgetIsRespected() = runTest {
        offline = true
        assertEquals(NotFoundReason.OFFLINE, assertIs<NotFound>(barcodes.lookup("96385074")).reason)
        offline = false
        assertEquals(NotFoundReason.OFFLINE, assertIs<NotFound>(barcodes.lookup("500")).reason) // server error
        assertEquals(NotFoundReason.NOT_FOUND, assertIs<NotFound>(barcodes.lookup("12345670")).reason)
        // 4th live call in a minute: not asked
        assertEquals(NotFoundReason.OFFLINE, assertIs<NotFound>(barcodes.lookup("42100005264")).reason)
        assertEquals(3, requests.size)
        assertFailsWith<IllegalArgumentException> { barcodes.lookup("abc") }
    }

    @Test
    fun withoutTheApiOnlyTheDeviceIsSearched() = runTest {
        val local = testCore(clock).also(Fixtures::seed)
        assertIs<NotFound>(local.barcodes.lookup("3017620422003"))
        assertIs<FoundFood>(local.barcodes.lookupGtin("41143051603"))
    }

    @Test
    fun aProductAddedFromTheLabelIsFoundNextTime() = runTest {
        val label = UserProductService.LabelProduct(
            gtin = "0012345678905", name = "Trail mix", serving = ServingInput.Serving(40.0, "g", "1/4 cup (40g)"),
            basis = UserProductService.Basis.PER_SERVING, values = LabelInput.Values(200.0, 12.0, 18.0, 6.0),
        )
        val saved = assertIs<UserProductService.Saved>(core.userProducts.submit(label))
        assertEquals("12345678905", saved.gtin)
        val found = assertIs<FoundUserProduct>(barcodes.lookup("012345678905"))
        assertEquals(saved.foodId, found.food.id)
        assertEquals("user", found.food.source.dbValue)
        assertClose(500.0, found.food.per100.kcal)
        val product = core.catalog.of(found.food)
        assertEquals(200.0, product.serving?.perServing?.kcal)
        assertEquals("1/4 cup (40g)", product.serving?.description)
        assertEquals(40.0, core.foods.defaultPortion(saved.foodId)?.gramWeight)
    }

    @Test
    fun implausibleLabelValuesNeedAConfirmation() {
        val typo = UserProductService.LabelProduct(
            gtin = "96385074", name = "Cookies", serving = ServingInput.Serving(30.0, "g", "30 g"),
            basis = UserProductService.Basis.PER_100, values = LabelInput.Values(48.0, 24.0, 64.0, 6.0),
        )
        val check = assertIs<UserProductService.NeedsCheck>(core.userProducts.submit(typo))
        assertTrue(!check.check.passed)
        val saved = assertIs<UserProductService.Saved>(core.userProducts.submit(typo, userConfirmed = true))
        val food = core.foods.findById(saved.foodId) ?: error("saved")
        assertClose(14.4, core.catalog.of(food).serving?.perServing?.kcal) // 48 kcal per 100 g, 30 g serving
    }

    @Test
    fun theLookupSwitchInPrivacyKeepsTheBarcodeOnThePhone() = runTest {
        core.appState.setOffLookupEnabled(false)
        assertEquals(NotFoundReason.LOOKUP_OFF, assertIs<NotFound>(barcodes.lookup("3017620422003")).reason)
        assertEquals(emptyList(), requests)
        assertIs<FoundFood>(barcodes.lookup("041143051603")) // the device is still searched
        core.appState.setOffLookupEnabled(true)
        assertIs<FoundOff>(barcodes.lookup("3017620422003"))
        assertEquals(1, requests.size)
    }

    @Test
    fun withoutAnApiClientTheReasonIsLookupOff() = runTest {
        val local = testCore(clock).also(Fixtures::seed)
        assertEquals(NotFoundReason.LOOKUP_OFF, assertIs<NotFound>(local.barcodes.lookup("3017620422003")).reason)
    }
}
