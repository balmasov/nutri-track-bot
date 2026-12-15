package com.nutritrack.shared.barcode

import com.nutritrack.shared.app.FoodMode
import com.nutritrack.shared.barcode.BarcodeLookupService.FoundFood
import com.nutritrack.shared.barcode.BarcodeLookupService.FoundOff
import com.nutritrack.shared.barcode.BarcodeLookupService.FoundUserProduct
import com.nutritrack.shared.barcode.BarcodeLookupService.NotFound
import com.nutritrack.shared.barcode.BarcodeLookupService.NotFoundReason
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.OffProduct
import com.nutritrack.shared.label.LabelInput
import com.nutritrack.shared.label.ServingInput
import com.nutritrack.shared.support.ApiExamples
import com.nutritrack.shared.support.FakeServer
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.assertClose
import com.nutritrack.shared.support.testCore
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours

/** Lookup order: the phone (the user's products → FDC barcodes → Open Food Facts rows) → our server → not found. */
class BarcodeLookupServiceTest {
    private val clock = MutableClock()
    private val server = FakeServer().apply {
        barcodes["041143051603"] = ApiExamples.BARCODE_FDC
        barcodes["0000041143051603".takeLast(13)] = ApiExamples.BARCODE_FDC
        barcodes["0070000000031"] = ApiExamples.BARCODE_OFF
    }
    private val core = testCore(clock, server.access()).also(Fixtures::seed)
    private val barcodes = core.barcodes

    private val trailMix = UserProductService.LabelProduct(
        gtin = "0012345678905", name = "Trail mix", serving = ServingInput.Serving(40.0, "g", "1/4 cup (40g)"),
        basis = UserProductService.Basis.PER_SERVING, values = LabelInput.Values(200.0, 12.0, 18.0, 6.0),
    )

    @Test
    fun whatIsOnThePhoneIsFoundWithoutAskingTheServer() = runTest {
        // FDC Branded barcode of the food database, in any GTIN form.
        for (code in listOf("041143051603", "0041143051603", "41143051603", "00041143051603")) {
            assertEquals(Fixtures.GRANOLA, assertIs<FoundFood>(barcodes.lookup(code)).food.id)
        }
        assertIs<FoundFood>(barcodes.lookupGtin("41143051603"))
        // A product the user added from its label.
        val saved = assertIs<UserProductService.Saved>(core.userProducts.submit(trailMix))
        assertEquals(saved.foodId, assertIs<FoundUserProduct>(barcodes.lookup("012345678905")).food.id)
        // An Open Food Facts product that is on the phone (a pack or an earlier answer).
        core.offProducts.upsert(listOf(OffProduct("3017620422003", "Nutella", "Ferrero", Nutrients(539.0, 6.3, 30.9, 57.5),
            "15 g", 15.0, "en:france", null, "dump", 400.0)))
        assertEquals("Nutella", assertIs<FoundOff>(barcodes.lookup("3017620422003")).product.productName)

        assertEquals(emptyList(), server.seen)
    }

    @Test
    fun thePhoneIsSearchedInOrderOwnProductThenFdcThenOpenFoodFacts() = runTest {
        // The same barcode in all three places: the reference food beats Open Food Facts, and what the user typed
        // from the label beats both (also when it was typed because the database's values looked wrong).
        core.offProducts.upsert(listOf(OffProduct("12345678905", "From OFF", null, Nutrients(100.0, null, null, null),
            null, null, null, null, "dump", null)))
        assertIs<FoundOff>(barcodes.lookup("012345678905"))
        core.referenceData.barcode("012345678905", Fixtures.COLA)
        assertEquals(Fixtures.COLA, assertIs<FoundFood>(barcodes.lookup("012345678905")).food.id)
        val saved = assertIs<UserProductService.Saved>(core.userProducts.submit(trailMix))
        assertEquals(saved.foodId, assertIs<FoundUserProduct>(barcodes.lookup("012345678905")).food.id)
        assertEquals(emptyList(), server.seen)
    }

    @Test
    fun anUnknownBarcodeIsAskedFromTheServerOnceAndItsAnswerIsKept() = runTest {
        val clean = testCore(clock, server.access()) // no food database on the phone
        val found = assertIs<FoundFood>(clean.barcodes.lookup("041143051603"))
        assertEquals("41143051603", found.gtin)
        assertEquals(ApiExamples.RAISINS, found.food.id)
        assertEquals("Sun-Maid", found.food.brand)
        assertEquals("/api/app/v1/barcodes/041143051603", server.seen.single().path) // the digits as typed

        // The whole food is on the phone now: label serving, barcode.
        assertEquals(130.0, clean.catalog.of(found.food).serving?.perServing?.kcal)
        assertEquals(425.0, clean.foods.brandedServing(ApiExamples.RAISINS)?.packageSize)
        assertIs<FoundFood>(clean.barcodes.lookup("041143051603"))
        assertIs<FoundFood>(clean.barcodes.lookupGtin("41143051603"))
        assertEquals(1, server.seen.size)
    }

    @Test
    fun anOpenFoodFactsAnswerOfTheServerIsKeptInItsOwnTable() = runTest {
        val found = assertIs<FoundOff>(barcodes.lookup("0070000000031"))
        assertEquals("70000000031", found.gtin)
        assertEquals("Test oat bites", found.product.productName)
        assertEquals(400.0, found.product.per100.kcal)
        assertEquals(30.0, core.catalog.find(com.nutritrack.shared.food.product.ProductRef.off("70000000031"))?.serving?.size)
        server.down = true
        assertIs<FoundOff>(barcodes.lookup("0070000000031")) // on the phone: no server needed
        assertEquals(1, server.seen.size)
    }

    @Test
    fun aScannedSymbolIsLookedUpAsExactlyThatGtin() = runTest {
        val clean = testCore(clock, server.access())
        assertEquals(ApiExamples.RAISINS, assertIs<FoundFood>(clean.barcodes.lookupGtin("41143051603")).food.id)
        // A normalized GTIN has no leading zeros; the server wants 8 or 12 to 14 digits.
        assertEquals("/api/app/v1/barcodes/0041143051603", server.seen.single().path)
    }

    @Test
    fun aBarcodeTheServerDoesNotKnowIsNotAskedAgainForADay() = runTest {
        assertEquals(NotFoundReason.NOT_FOUND, assertIs<NotFound>(barcodes.lookup("4006381333931")).reason)
        assertEquals(NotFoundReason.NOT_FOUND, assertIs<NotFound>(barcodes.lookup("4006381333931")).reason)
        assertEquals(1, server.seen.size)
        clock.advance(25.hours)
        assertIs<NotFound>(barcodes.lookup("4006381333931"))
        assertEquals(2, server.seen.size)
        assertEquals("4006381333931", assertIs<NotFound>(barcodes.lookup("04006381333931")).gtin)
        assertFailsWith<IllegalArgumentException> { barcodes.lookup("abc") }
    }

    @Test
    fun whenTheServerGivesNoAnswerTheReasonIsUnreachableAndTheBarcodeIsAskedAgainLater() = runTest {
        server.down = true
        assertEquals(NotFoundReason.UNREACHABLE, assertIs<NotFound>(barcodes.lookup("96385074")).reason)
        server.down = false
        server.failWith = HttpStatusCode.TooManyRequests
        assertEquals(NotFoundReason.UNREACHABLE, assertIs<NotFound>(barcodes.lookup("96385074")).reason)
        server.failWith = null
        // The server could not ask Open Food Facts just now: the product may exist, so it is not remembered as unknown.
        server.barcodesUnavailable.add("96385074")
        assertEquals(NotFoundReason.UNREACHABLE, assertIs<NotFound>(barcodes.lookup("96385074")).reason)
        server.barcodesUnavailable.clear()
        assertEquals(NotFoundReason.NOT_FOUND, assertIs<NotFound>(barcodes.lookup("96385074")).reason)
        assertEquals(4, server.seen.size)
        assertEquals("/api/app/v1/barcodes/96385074", server.seen.last().path) // 8 digits go as typed: EAN-8 or UPC-E
    }

    @Test
    fun inOfflineOnlyModeTheBarcodeNeverLeavesThePhone() = runTest {
        core.appState.setFoodMode(FoodMode.OFFLINE_ONLY)
        assertEquals(NotFoundReason.OFFLINE_ONLY, assertIs<NotFound>(barcodes.lookup("0070000000031")).reason)
        assertEquals(NotFoundReason.OFFLINE_ONLY, assertIs<NotFound>(barcodes.lookupGtin("70000000031")).reason)
        assertIs<FoundFood>(barcodes.lookup("041143051603")) // the phone is still searched
        assertEquals(emptyList(), server.seen)

        core.appState.setFoodMode(FoodMode.ONLINE)
        assertIs<FoundOff>(barcodes.lookup("0070000000031"))
        assertEquals(1, server.seen.size)
    }

    @Test
    fun aBuildWithoutAServerSearchesOnlyThePhone() = runTest {
        val local = testCore(clock).also(Fixtures::seed)
        assertEquals(NotFoundReason.OFFLINE_ONLY, assertIs<NotFound>(local.barcodes.lookup("3017620422003")).reason)
        assertIs<FoundFood>(local.barcodes.lookupGtin("41143051603"))
    }

    @Test
    fun aProductAddedFromTheLabelIsFoundNextTime() = runTest {
        val saved = assertIs<UserProductService.Saved>(core.userProducts.submit(trailMix))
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
        val food = assertNotNull(core.foods.findById(saved.foodId))
        assertClose(14.4, core.catalog.of(food).serving?.perServing?.kcal) // 48 kcal per 100 g, 30 g serving
    }
}
