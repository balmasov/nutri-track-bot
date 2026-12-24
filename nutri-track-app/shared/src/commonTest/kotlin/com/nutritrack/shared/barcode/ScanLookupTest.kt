package com.nutritrack.shared.barcode

import com.nutritrack.shared.app.FoodMode
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.OffProduct
import com.nutritrack.shared.food.product.ProductRef
import com.nutritrack.shared.label.LabelInput
import com.nutritrack.shared.label.ServingInput
import com.nutritrack.shared.support.ApiExamples
import com.nutritrack.shared.support.FakeServer
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.testCore
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The scanner's states for a barcode, and the one-time notice about asking our server. */
class ScanLookupTest {
    private val clock = MutableClock()
    private val server = FakeServer().apply {
        barcodes["0041143051603"] = ApiExamples.BARCODE_FDC
        barcodes["0070000000031"] = ApiExamples.BARCODE_OFF
    }

    /** No food database on the phone: everything comes from the server. */
    private val core = testCore(clock, server.access())
    private val scan = core.scanLookup

    /** Every notice callback: true = the first time (show the notice), false = asked again (do not). */
    private val notices = mutableListOf<Boolean>()

    private val trailMix = UserProductService.LabelProduct(
        gtin = "12345678905", name = "Trail mix", serving = ServingInput.Serving(40.0, "g", "1/4 cup (40g)"),
        basis = UserProductService.Basis.PER_SERVING, values = LabelInput.Values(200.0, 12.0, 18.0, 6.0),
    )

    @Test
    fun foundOnTheServerAndThenOnThePhone() = runTest {
        val remote = assertIs<ScanOutcome.Found>(scan.scanned("41143051603", notices::add))
        assertFalse(remote.onPhone)
        assertFalse(remote.implausible)
        assertEquals(ApiExamples.RAISINS, remote.product.foodId)
        assertEquals(130.0, remote.product.serving?.perServing?.kcal) // label serving for the amount sheet
        assertEquals(listOf(true), notices)

        val local = assertIs<ScanOutcome.Found>(scan.scanned("41143051603", notices::add))
        assertTrue(local.onPhone)
        assertEquals(listOf(true), notices) // found on the phone: no notice, nothing sent
        assertEquals(1, server.seen.size)
    }

    @Test
    fun anOpenFoodFactsProductIsFoundAsAProductOfItsOwn() = runTest {
        val found = assertIs<ScanOutcome.Found>(scan.scanned("70000000031"))
        assertEquals(ProductRef.off("70000000031"), found.product.ref)
        assertNull(found.product.foodId)
    }

    @Test
    fun notFoundUnreachableAndOfflineOnly() = runTest {
        assertEquals(ScanOutcome.NotFound("4006381333931"), scan.scanned("4006381333931"))
        server.down = true
        assertEquals(ScanOutcome.Unreachable("96385074", serverDown = true), scan.scanned("96385074"))
        server.down = false
        // A server that refuses is there: nothing is offered for download after it (S5-02).
        server.failWith = io.ktor.http.HttpStatusCode.TooManyRequests
        assertEquals(ScanOutcome.Unreachable("96385074", serverDown = false), scan.scanned("96385074"))
        server.failWith = io.ktor.http.HttpStatusCode.BadGateway
        assertEquals(ScanOutcome.Unreachable("96385074", serverDown = true), scan.scanned("96385074"))
        server.failWith = null

        core.appState.setFoodMode(FoodMode.OFFLINE_ONLY)
        val before = server.seen.size
        assertEquals(ScanOutcome.OfflineOnly("70000000031"), scan.scanned("70000000031", notices::add))
        assertEquals(before, server.seen.size)

        val noServer = testCore(clock).scanLookup
        assertEquals(ScanOutcome.OfflineOnly("70000000031"), noServer.scanned("70000000031"))
    }

    @Test
    fun theNoticeIsShownOnceAndOnlyForANetworkLookup() = runTest {
        // Offline-only: nothing is sent, so there is nothing to tell, and the notice stays for later.
        core.appState.setFoodMode(FoodMode.OFFLINE_ONLY)
        scan.scanned("70000000031", notices::add)
        assertEquals(emptyList(), notices)
        assertNull(core.appState.get().offNoticeShownAt)

        // A product on the phone: no notice either.
        core.userProducts.submit(trailMix)
        core.appState.setFoodMode(FoodMode.ONLINE)
        assertIs<ScanOutcome.Found>(scan.scanned("12345678905", notices::add))
        assertEquals(emptyList(), notices)

        // The first code that goes to the server: the notice, once, also when the server does not know the code.
        assertIs<ScanOutcome.NotFound>(scan.scanned("4006381333931", notices::add))
        assertEquals(listOf(true), notices)
        assertNotNull(core.appState.get().offNoticeShownAt)
        assertIs<ScanOutcome.Found>(scan.scanned("70000000031", notices::add))
        assertEquals(listOf(true, false), notices)
    }

    @Test
    fun implausibleValuesAreFlaggedButNeverTheUsersOwn() = runTest {
        // 1,200 kcal per 100 g: more than pure fat.
        core.offProducts.upsert(listOf(OffProduct("3017620422003", "Wrong", null, Nutrients(1200.0, 6.0, 30.0, 57.0),
            null, null, null, null, "dump", null)))
        assertTrue(assertIs<ScanOutcome.Found>(scan.scanned("3017620422003")).implausible)
        // Macros above 100 g per 100 g.
        core.offProducts.upsert(listOf(OffProduct("96385074", "Also wrong", null, Nutrients(400.0, 60.0, 30.0, 20.0),
            null, null, null, null, "dump", null)))
        assertTrue(assertIs<ScanOutcome.Found>(scan.scanned("96385074")).implausible)
        // Within the limits, but 300 "kcal" next to macros worth 77 kcal: kilojoules typed as kilocalories.
        core.offProducts.upsert(listOf(OffProduct("4006381333931", "Kilojoules", null, Nutrients(300.0, 2.0, 1.0, 15.0),
            null, null, null, null, "dump", null)))
        assertTrue(assertIs<ScanOutcome.Found>(scan.scanned("4006381333931")).implausible)

        // What the user typed (and confirmed) is theirs: never "These values look wrong".
        val typo = trailMix.copy(gtin = "3017620422003", values = LabelInput.Values(2000.0, 12.0, 18.0, 6.0))
        core.userProducts.submit(typo, userConfirmed = true)
        val own = assertIs<ScanOutcome.Found>(scan.scanned("3017620422003"))
        assertEquals("Trail mix", own.product.name) // the user's product wins over the wrong data
        assertFalse(own.implausible)
        assertTrue(own.onPhone)
    }

    @Test
    fun aProductAddedFromTheLabelIsFoundNextTimeWithoutTheServer() = runTest {
        assertIs<ScanOutcome.NotFound>(scan.scanned("12345678905"))
        val seen = server.seen.size
        core.userProducts.submit(trailMix)
        val found = assertIs<ScanOutcome.Found>(scan.scanned("12345678905"))
        assertTrue(found.onPhone)
        assertEquals("Trail mix", found.product.name)
        // Also when typed, and in offline-only mode.
        core.appState.setFoodMode(FoodMode.OFFLINE_ONLY)
        assertIs<ScanOutcome.Found>(scan.typed(TypedBarcode.Valid("012345678905")))
        assertEquals(seen, server.seen.size)
    }

    @Test
    fun aLabelWithoutAServingIsSavedPerHundredGramsWithoutAServing() = runTest {
        val curd = UserProductService.LabelProduct(
            gtin = "4600000000003", name = "Творог 5%", serving = null,
            basis = UserProductService.Basis.PER_100, values = LabelInput.Values(121.0, 5.0, 3.0, 16.0),
        )
        assertIs<UserProductService.Saved>(core.userProducts.submit(curd))
        val found = assertIs<ScanOutcome.Found>(scan.scanned("4600000000003"))
        assertEquals(Nutrients(121.0, 16.0, 5.0, 3.0), found.product.per100)
        assertNull(found.product.serving) // no made-up "1 serving = 100 g" in the amount sheet
        assertEquals(0, server.seen.size)
        // Values per serving still need the serving size.
        assertFailsWith<IllegalArgumentException> { curd.copy(basis = UserProductService.Basis.PER_SERVING) }
    }

    @Test
    fun typedCodesAreLookedUpAsTyped() = runTest {
        val core = testCore(clock).also(Fixtures::seed)
        val found = assertIs<ScanOutcome.Found>(core.scanLookup.typed(TypedBarcode.Valid("041143051603")))
        assertEquals(Fixtures.GRANOLA, found.product.foodId)
        // An 8-digit UPC-E: tried as EAN-8 first, then expanded to UPC-A (04252614 → 042100005264).
        core.referenceData.barcode("042100005264", Fixtures.COLA)
        assertEquals(Fixtures.COLA, assertIs<ScanOutcome.Found>(core.scanLookup.typed(TypedBarcode.Valid("04252614"))).product.foodId)
    }

    @Test
    fun typedBarcodeNeedsEightTwelveOrThirteenDigitsWithTheirCheckDigit() {
        assertEquals(TypedBarcode.Valid("012345678905"), TypedBarcode.parse("0 12345 67890 5"))
        assertEquals(TypedBarcode.Valid("4006381333931"), TypedBarcode.parse("4006381-333931"))
        assertEquals(TypedBarcode.Valid("96385074"), TypedBarcode.parse("96385074")) // EAN-8
        assertEquals(TypedBarcode.Valid("04252614"), TypedBarcode.parse("04252614")) // UPC-E
        assertEquals(TypedBarcode.WrongCheckDigit, TypedBarcode.parse("012345678906"))
        assertEquals(TypedBarcode.WrongCheckDigit, TypedBarcode.parse("4006381333932"))
        assertEquals(TypedBarcode.WrongCheckDigit, TypedBarcode.parse("96385075"))
        for (text in listOf("", "1234567", "12345678901", "12345678901234", "01234567890a", "abc")) {
            assertEquals(TypedBarcode.WrongLength, TypedBarcode.parse(text), text)
        }
    }

    @Test
    fun barcodesAreSpacedAsPrintedUnderTheBars() {
        assertEquals("0 12345 67890 5", BarcodeText.spaced("012345678905"))
        assertEquals("4 006381 333931", BarcodeText.spaced("4006381333931"))
        assertEquals("9638 5074", BarcodeText.spaced("96385074"))
        assertEquals("12345", BarcodeText.spaced("12345"))
    }

    @Test
    fun aStoredCodeIsShownAsPrintedOnThePack() {
        assertEquals("0 12345 67890 5", BarcodeText.printed("12345678905"))
        assertEquals("4 006381 333931", BarcodeText.printed("4006381333931"))
        assertEquals("9638 5074", BarcodeText.printed("96385074"))
    }
}
