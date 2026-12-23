package com.nutritrack.shared.net

import com.nutritrack.shared.support.ApiExamples
import com.nutritrack.shared.support.FakeServer
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The client of the app food API, fed with the response examples of the contract (`docs/api/app-food-api.yaml`). */
class FoodApiTest {
    private val server = FakeServer()
    private var offlineOnly = false
    private val api = FoodApi(AppHttp(ServerConfig(FakeServer.BASE_URL, "0.1-test"), server.engine) { offlineOnly })

    @Test
    fun searchSendsTheQueryTheLanguageAndTheLimit() = runTest {
        server.search["гречка"] = ApiExamples.SEARCH
        val food = api.search("гречка", "ru", 20).single()
        assertEquals(3, food.id)
        assertEquals("fdc_sr_legacy", food.source)
        assertEquals("170685", food.source_ref)
        assertEquals("Buckwheat groats, roasted, dry", food.name_en)
        assertEquals("dry", food.state)
        assertEquals(346.0, food.kcal_100g)
        assertEquals(10.3, food.fiber_100g)
        assertNull(food.sugars_100g) // unknown stays unknown
        assertNull(food.brand)
        assertEquals(1, food.energy_dense) // the server's flag, by the server's threshold

        val request = server.seen.single()
        assertEquals("GET", request.method)
        assertEquals("/api/app/v1/foods/search", request.path)
        assertEquals("q=%D0%B3%D1%80%D0%B5%D1%87%D0%BA%D0%B0&lang=ru&limit=20", request.query)
        assertEquals(emptyList(), api.search("nothing like it", "en", 20))
    }

    @Test
    fun aFoodComesWithItsPortionsAliasesAndPairs() = runTest {
        server.foods[3] = ApiExamples.FOOD_DETAIL
        val detail = assertNotNull(api.food(3))
        assertEquals("Buckwheat groats, roasted, dry", detail.food.name_en)
        assertEquals(ApiFoodPortion(3, "1 cup", 164.0, 1, 1), detail.food_portion.single())
        assertNull(detail.branded_serving)
        assertEquals(ApiFoodAlias(3, "ru", "гречка"), detail.food_alias.single())
        assertEquals(emptyList(), detail.food_barcode)
        assertEquals(ApiRawCookedPair(3, 4, null, 3.76, "water_ratio"), detail.raw_cooked_pair.single())
        assertEquals(4, detail.pair_foods.single().id)
        assertEquals(0.9, detail.pair_foods.single().sugars_100g)
        assertEquals("/api/app/v1/foods/3", server.seen.single().path)

        assertNull(api.food(999)) // 404: no such reference food
    }

    @Test
    fun aBarcodeIsAnFdcFoodAnOpenFoodFactsProductOrUnknown() = runTest {
        server.barcodes["041143051603"] = ApiExamples.BARCODE_FDC
        server.barcodes["0070000000031"] = ApiExamples.BARCODE_OFF
        server.barcodesUnavailable.add("4006381333931")

        val fdc = assertIs<BarcodeReply.Found>(api.barcode("041143051603")).response
        assertEquals("41143051603", fdc.gtin)
        assertEquals("fdc_branded", fdc.source)
        val detail = assertNotNull(fdc.food)
        assertEquals(21, detail.food.id)
        assertEquals("Sun-Maid", detail.food.brand)
        assertEquals(ApiBrandedServing(21, 40.0, "g", "1/4 cup", 130.0, 1.0, 0.0, 32.0, 425.0), detail.branded_serving)
        assertEquals(ApiFoodBarcode("41143051603", 21), detail.food_barcode.single())
        assertNull(fdc.off_product)
        assertEquals("CC0-1.0", fdc.licence)

        val off = assertIs<BarcodeReply.Found>(api.barcode("0070000000031")).response
        assertEquals("off_dump", off.source)
        assertNull(off.food)
        val product = assertNotNull(off.off_product)
        assertEquals("70000000031", product.code)
        assertEquals(400.0, product.kcal_100g)
        assertNull(product.fiber_100g)
        assertEquals(30.0, product.serving_quantity)
        assertEquals("dump", product.origin)
        assertEquals(1765500000000, product.fetched_at)
        assertEquals("ODbL-1.0", off.licence)
        assertTrue(off.attribution.contains("Open Food Facts contributors"))

        assertEquals(BarcodeReply.Unknown(retryLater = false), api.barcode("012345678905"))
        assertEquals(BarcodeReply.Unknown(retryLater = true), api.barcode("4006381333931"))
        assertEquals("/api/app/v1/barcodes/041143051603", server.seen.first().path)
    }

    @Test
    fun theNotFoundExampleOfTheContractIsUnknown() = runTest {
        val error = kotlinx.serialization.json.Json.decodeFromString(ApiError.serializer(), ApiExamples.BARCODE_NOT_FOUND)
        assertEquals("not_found", error.error)
        assertEquals("not_in_any_source", error.reason)
        assertEquals("12345678905", error.gtin)
    }

    @Test
    fun theManifestListsThePublishedPacks() = runTest {
        server.manifest = ApiExamples.MANIFEST
        val manifest = api.manifest()
        assertEquals("2026-12-13T03:11:42Z", manifest.generatedAt)
        val pack = assertNotNull(manifest.find("generic"))
        assertEquals("2026-12-13.1", pack.version)
        assertEquals("/api/app/v1/packs/generic/2026-12-13.1.sqlite.gz", pack.path)
        assertEquals(1384231, pack.size)
        assertEquals(5124096, pack.uncompressedSize)
        assertEquals("9f2b6c1d0e8a47f35b6c9d2e1f0a8b7c6d5e4f3a2b1c0d9e8f7a6b5c4d3e2f1a", pack.sha256)
        assertEquals(14312, pack.rowCounts["food"])
        assertEquals("FoodData_Central_sr_legacy_food_csv_2018-04.zip", pack.sourceReleases["fdc_sr_legacy"])
        assertEquals("CC0-1.0", pack.licence)
        assertEquals(1, pack.minAppSchemaVersion)
        assertNull(manifest.find("branded"))
        // The signed copy of the list comes as it is; PackSignature opens it.
        assertTrue(assertNotNull(manifest.signed).manifest.startsWith("eyJmb3JtYXQiOjEs"))
        assertEquals(86, manifest.signed?.signature?.length)
    }

    @Test
    fun everyFailureIsARemoteExceptionWithItsReason() = runTest {
        server.down = true
        assertEquals(RemoteException.Reason.UNREACHABLE, assertFailsWith<RemoteException> { api.search("rice", "en", 20) }.reason)
        assertEquals(RemoteException.Reason.UNREACHABLE, assertFailsWith<RemoteException> { api.manifest() }.reason)
        server.down = false

        for (status in listOf(HttpStatusCode.TooManyRequests, HttpStatusCode.Unauthorized, HttpStatusCode.InternalServerError, HttpStatusCode.BadRequest)) {
            server.failWith = status
            assertEquals(RemoteException.Reason.REJECTED, assertFailsWith<RemoteException> { api.search("rice", "en", 20) }.reason)
            assertEquals(RemoteException.Reason.REJECTED, assertFailsWith<RemoteException> { api.food(3) }.reason)
            assertEquals(RemoteException.Reason.REJECTED, assertFailsWith<RemoteException> { api.barcode("041143051603") }.reason)
        }
        server.failWith = null

        server.search["rice"] = "<html>proxy error</html>"
        assertEquals(RemoteException.Reason.INVALID, assertFailsWith<RemoteException> { api.search("rice", "en", 20) }.reason)
        server.foods[3] = """{"food":{"id":3}}""" // required fields are missing
        assertEquals(RemoteException.Reason.INVALID, assertFailsWith<RemoteException> { api.food(3) }.reason)

        val before = server.seen.size
        offlineOnly = true
        assertEquals(RemoteException.Reason.OFFLINE_ONLY, assertFailsWith<RemoteException> { api.search("rice", "en", 20) }.reason)
        assertEquals(before, server.seen.size)
    }

    @Test
    fun unknownFieldsOfANewerServerAreIgnored() = runTest {
        server.search["rice"] = """{"foods":[{"id":1,"source":"fdc_foundation","source_ref":"1","name_en":"Rice",
            "search_name":"rice","confidence":5,"is_generic":1,"glycemic_index":64}],"total":1}"""
        val food = api.search("rice", "en", 20).single()
        assertEquals("Rice", food.name_en)
        assertNull(food.kcal_100g)
        assertEquals("unknown", food.state)
    }

    @Test
    fun theStartOfAPartialAnswerIsReadFromContentRange() {
        assertEquals(1048576, FoodApi.contentRangeStart("bytes 1048576-1384230/1384231"))
        assertEquals(0, FoodApi.contentRangeStart("bytes 0-9/10"))
        assertNull(FoodApi.contentRangeStart(null))
        assertNull(FoodApi.contentRangeStart("items 0-9/10"))
    }
}
