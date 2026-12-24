package com.nutritrack.shared.data

import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.food.product.ProductRef
import com.nutritrack.shared.food.source.RemoteFoodSource
import com.nutritrack.shared.net.ApiFoodAlias
import com.nutritrack.shared.net.ApiFoodDetail
import com.nutritrack.shared.net.ApiFoodPortion
import com.nutritrack.shared.net.ApiOffProduct
import com.nutritrack.shared.net.AppHttp
import com.nutritrack.shared.net.FoodApi
import com.nutritrack.shared.support.ApiExamples
import com.nutritrack.shared.support.FakeServer
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.assertClose
import com.nutritrack.shared.support.testCore
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

/** Cache-on-use: what the server sent is stored in the local tables, all related rows included. */
class ServerFoodStoreTest {
    private val server = FakeServer()
    private val core = testCore(server = server.access())
    private val store = core.serverFoods
    private val json = Json { ignoreUnknownKeys = true }

    private fun detail(text: String = ApiExamples.FOOD_DETAIL) = json.decodeFromString(ApiFoodDetail.serializer(), text)
    private fun row(core: NutriCore, id: Long) = core.database.foodQueries.foodById(id).executeAsOneOrNull()

    @Test
    fun aFoodIsStoredWithAllItsRelatedRows() {
        assertEquals(ServerFoodStore.Local.MISSING, store.local(ApiExamples.BUCKWHEAT_DRY))
        assertEquals(3, store.store(detail()))

        val food = assertNotNull(core.foods.findById(3))
        assertEquals("Buckwheat groats, roasted, dry", food.name)
        assertEquals("fdc_sr_legacy", food.source.dbValue)
        assertEquals("170685", food.sourceRef) // the server's id and source reference, as they are
        assertEquals(PrepState.DRY, food.state)
        assertEquals(346.0, food.per100.kcal)
        assertEquals(10.3, food.per100.fiber)
        assertNull(food.per100.sugars) // unknown stays unknown, never 0
        assertEquals(8.41, row(core, 3)?.water_100g)
        assertEquals("buckwheat groats roasted dry", row(core, 3)?.search_name)

        val portion = core.foods.portions(3).single()
        assertEquals("1 cup", portion.description)
        assertEquals(164.0, portion.gramWeight)
        assertTrue(portion.isDefault)
        assertNull(core.foods.brandedServing(3))
        assertEquals(listOf(3L to "гречка"), core.foods.aliasCandidates("%греч%"))

        // The raw/cooked pair came with its other food, which is stored as a bare row.
        val pair = core.foods.pairsOfFood(3).single()
        assertEquals(3, pair.rawFoodId)
        assertEquals(4, pair.cookedFoodId)
        assertEquals(3.76, pair.yieldFactor)
        assertEquals("water_ratio", pair.source)
        assertEquals("Buckwheat groats, roasted, cooked", core.foods.findById(4)?.name)
        assertEquals(ServerFoodStore.Local.COMPLETE, store.local(3))
        assertEquals(ServerFoodStore.Local.STUB, store.local(4))
        assertEquals(setOf(3L, 4L), store.onDevice(listOf(3, 4, 5)))
    }

    @Test
    fun energyDenseIsComputedWithTheAppsThresholdNotTheServers() {
        // The example says energy_dense = 1 for 346 kcal: the server marks from 250 kcal, this app from 400.
        val core = testCore(server = server.access()).let { NutriCore(it.database, null, it.clock, energyDenseKcal = 400.0) }
        val store = core.serverFoods
        store.store(detail())
        assertEquals(1L, detail().food.energy_dense)
        assertFalse(assertNotNull(core.foods.findById(3)).energyDense)
        assertEquals(0L, row(core, 3)?.energy_dense)

        val oil = FakeServer.food(12, "Oil, olive", 884.0, energyDense = 0) // even when the server says no
        store.store(detail(FakeServer.detail(oil)))
        assertTrue(assertNotNull(core.foods.findById(12)).energyDense)
        val unknown = FakeServer.food(13, "Tea, brewed", null, energyDense = 1)
        store.store(detail(FakeServer.detail(unknown)))
        assertFalse(assertNotNull(core.foods.findById(13)).energyDense) // no energy value: not energy-dense

        val lenient = testCore(server = server.access()).let { NutriCore(it.database, null, it.clock, energyDenseKcal = 300.0) }
        lenient.serverFoods.store(detail())
        assertTrue(assertNotNull(lenient.foods.findById(3)).energyDense) // a configured threshold is used as well
    }

    @Test
    fun aBrandedFoodKeepsItsLabelServingAndBarcodes() {
        val response = json.decodeFromString(com.nutritrack.shared.net.ApiBarcodeResponse.serializer(), ApiExamples.BARCODE_FDC)
        store.store(assertNotNull(response.food))
        val serving = assertNotNull(core.foods.brandedServing(ApiExamples.RAISINS))
        assertEquals(40.0, serving.servingSize)
        assertEquals("g", serving.servingUnit)
        assertEquals("1/4 cup", serving.householdText)
        assertEquals(130.0, serving.perServing.kcal)
        assertEquals(425.0, serving.packageSize)
        assertEquals(ApiExamples.RAISINS, core.foods.findByBarcode(ApiExamples.RAISINS_GTIN)?.id)
        assertEquals("Sun-Maid", core.foods.findById(ApiExamples.RAISINS)?.brand)
        assertTrue(assertNotNull(core.foods.findById(ApiExamples.RAISINS)).energyDense) // 325 kcal, the default 250
    }

    @Test
    fun storingAgainUpdatesTheRowInPlaceAndReplacesItsChildRows() {
        store.store(detail())
        val entry = core.diary.logFood(3, 60.0, Meal.BREAKFAST).entries.single()
        core.recipes.start("Porridge")
        core.recipes.addIngredient(3, 100.0)

        val newer = detail().let {
            it.copy(
                food = it.food.copy(name_en = "Buckwheat groats, roasted, dry (2026)", kcal_100g = 343.0),
                food_portion = listOf(ApiFoodPortion(3, "1 cup", 170.0, 1, 1), ApiFoodPortion(3, "1 tbsp", 10.0, 0, 2)),
                food_alias = emptyList(),
                raw_cooked_pair = emptyList(),
            )
        }
        store.store(newer)

        assertEquals("Buckwheat groats, roasted, dry (2026)", core.foods.findById(3)?.name)
        assertEquals(343.0, core.foods.findById(3)?.per100?.kcal)
        assertEquals(listOf("1 cup" to 170.0, "1 tbsp" to 10.0), core.foods.portions(3).map { it.description to it.gramWeight })
        assertEquals(emptyList(), core.foods.aliasCandidates("%греч%"))
        assertEquals(emptyList(), core.foods.pairsOfFood(3))
        // What points at the food is untouched: the diary entry still has its food, the recipe its ingredient.
        val kept = assertNotNull(core.diary.entry(entry.id))
        assertEquals(3, kept.foodId)
        assertClose(60.0 * 3.46, kept.kcal) // with the values of the day it was logged
        assertEquals(3, core.recipes.ingredients(core.recipes.current()!!.id).single().foodId)
    }

    @Test
    fun aBareRowBecomesCompleteWhenItsOwnDetailArrives() {
        store.store(detail())
        assertEquals(ServerFoodStore.Local.STUB, store.local(4))
        val cooked = detail().pair_foods.single()
        store.store(ApiFoodDetail(cooked, food_portion = listOf(ApiFoodPortion(4, "1 cup", 168.0, 1, 1)), raw_cooked_pair = detail().raw_cooked_pair, pair_foods = listOf(detail().food)))
        assertEquals(ServerFoodStore.Local.COMPLETE, store.local(4))
        assertEquals(ServerFoodStore.Local.COMPLETE, store.local(3)) // the food that was complete stays complete
        assertEquals(1, core.foods.portions(3).size)
        assertEquals(168.0, core.foods.portions(4).single().gramWeight)
        assertEquals(1, core.foods.pairsOfFood(4).size)
    }

    @Test
    fun aSearchRowAloneIsEnoughToLogByWeight() {
        val food = FakeServer.food(30, "Lentils, raw", 352.0)
        store.storeStub(food)
        assertEquals(ServerFoodStore.Local.STUB, store.local(30))
        store.storeStub(food.copy(kcal_100g = 353.0)) // a food that is here gets the newer values
        assertEquals(353.0, core.foods.findById(30)?.per100?.kcal)
        store.store(detail(FakeServer.detail(food)))
        store.storeStub(food)
        assertEquals(ServerFoodStore.Local.COMPLETE, store.local(30)) // and a complete food stays complete
        val product = assertNotNull(core.catalog.find(ProductRef.food(30)))
        val logged = core.diary.logProduct(product, 50.0, null, Meal.LUNCH).entries.single()
        assertClose(176.0, logged.kcal)
    }

    @Test
    fun rowsThatWouldChangeWhatALocalFoodIsAreRefused() {
        Fixtures.seed(core) // food 3 here is another source record than the server's example
        assertFailsWith<ServerDataException> { store.store(detail()) }
        assertEquals("Buckwheat groats, roasted, dry", core.foods.findById(3)?.name)
        assertEquals("3", core.foods.findById(3)?.sourceRef)
        assertEquals(emptyList(), core.foods.portions(3)) // nothing of the refused answer was stored

        val clean = testCore()
        val userRange = FakeServer.food(1_000_000_000_000, "Not a reference food", 100.0)
        assertFailsWith<ServerDataException> { clean.serverFoods.storeStub(userRange) }
        assertFailsWith<ServerDataException> { clean.serverFoods.storeStub(FakeServer.food(7, "Typed in by a bot user", 100.0, source = "user")) }
    }

    /**
     * A phone whose foods came from a database that numbered them differently: the food is the same food (the same
     * source record), so it takes the server's id and everything that pointed at it follows. Nobody is asked.
     */
    @Test
    fun aFoodThatIsHereUnderAnotherIdMovesToTheServersId() {
        val notes = mutableListOf<String>()
        val store = ServerFoodStore(core.database, 400.0, Diagnostics { notes += it })
        // The server's example calls dry buckwheat (source record 170685) food 3 and cooked buckwheat food 4.
        store.storeStub(FakeServer.food(5677, "Buckwheat (as the old database had it)", 340.0, sourceRef = "170685"))
        store.storeStub(FakeServer.food(5678, "Buckwheat, cooked (old)", 90.0, sourceRef = "170686"))
        val today = core.diary.today()
        core.diary.logFood(5677, 70.0, Meal.DINNER)
        core.diary.logFood(5678, 200.0, Meal.DINNER)
        core.servingWeights.save(5677, 45.0)
        val day = core.diary.day(today).map { it.copy(foodId = null) }
        val totals = core.diary.dayTotals(today, today)

        assertEquals(3, store.store(detail()))

        assertNull(row(core, 5677))
        assertNull(row(core, 5678))
        assertEquals("Buckwheat groats, roasted, dry", row(core, 3)?.name_en) // the server's row now
        assertEquals("170685", row(core, 3)?.source_ref)
        assertEquals(ServerFoodStore.Local.COMPLETE, store.local(3))
        assertEquals(ServerFoodStore.Local.STUB, store.local(4)) // the other food of the pair moved as what it was
        assertEquals(day, core.diary.day(today).map { it.copy(foodId = null) }) // what was eaten stays as it was logged
        assertEquals(listOf(3L, 4L), core.diary.day(today).map { it.foodId })
        assertEquals(totals, core.diary.dayTotals(today, today))
        assertEquals(45.0, core.servingWeights.of(3)?.grams)
        assertEquals(1, core.foods.pairsOfFood(3).size)
        assertEquals(emptyList(), notes) // a move that worked is nothing to report

        // The answer comes again: nothing moves twice.
        assertEquals(3, store.store(detail()))
        assertEquals(listOf(3L, 4L), core.diary.day(today).map { it.foodId })
    }

    @Test
    fun aFoodWhoseIdIsAnotherFoodsHereIsNotStoredAndThatIsNotedOnce() {
        val notes = mutableListOf<String>()
        val store = ServerFoodStore(core.database, 400.0, Diagnostics { notes += it })
        Fixtures.seed(core) // food 3 here is another source record than the server's example
        core.diary.logFood(3, 70.0, Meal.DINNER)

        repeat(2) { assertFailsWith<ServerDataException> { store.store(detail()) } }

        assertEquals("3", core.foods.findById(3)?.sourceRef)
        assertEquals(3L, core.diary.day(core.diary.today()).single().foodId)
        // The cooked food of the pair is read first and stops the whole answer: one note, however often it comes.
        assertEquals(
            listOf("A server answer names food 4, which is another food on this phone (fdc_sr_legacy 4 here, " +
                "fdc_sr_legacy 170686 there). Both stay as they are; the answer was not stored."),
            notes,
        ) // ids of the records, never a name
    }

    @Test
    fun anOpenFoodFactsProductGoesToItsOwnTable() {
        val response = json.decodeFromString(com.nutritrack.shared.net.ApiBarcodeResponse.serializer(), ApiExamples.BARCODE_OFF)
        val row: ApiOffProduct = assertNotNull(response.off_product)
        assertEquals(ApiExamples.OAT_BITES_GTIN, store.store(row))
        val product = assertNotNull(core.offProducts.find(ApiExamples.OAT_BITES_GTIN))
        assertEquals("Test oat bites", product.productName)
        assertEquals(400.0, product.per100.kcal)
        assertNull(product.per100.fiber)
        assertEquals("dump", product.origin)
        assertEquals(1765500000000, core.database.offQueries.offProduct(ApiExamples.OAT_BITES_GTIN).executeAsOne().fetched_at)
        assertEquals(0, core.database.foodQueries.countFoodsOfSources(listOf("off")).executeAsOne()) // not in the food table
    }

    @Test
    fun openingAFoodFetchesItOnceAndWorksOfflineAfterwards() = runTest {
        server.search["buckwheat"] = ApiExamples.SEARCH
        server.foods[3] = ApiExamples.FOOD_DETAIL
        assertFalse(core.cacheFood(999)) // unknown to the server and not on the phone

        assertTrue(core.cacheFood(3))
        assertEquals(listOf("/api/app/v1/foods/999", "/api/app/v1/foods/3"), server.paths)
        assertEquals(1, core.foods.portions(3).size)
        assertTrue(core.cacheFood(3)) // complete: no request
        assertEquals(2, server.seen.size)

        server.down = true
        assertTrue(core.cacheFood(3))
        assertTrue(core.cacheFood(4)) // the bare row of the pair is usable while the server is away
        assertEquals(3, server.seen.size)
        server.down = false
        server.foods[4] = FakeServer.detail(detail().pair_foods.single())
        assertTrue(core.cacheFood(4)) // and is completed when the server is back
        assertEquals(ServerFoodStore.Local.COMPLETE, store.local(4))
    }

    @Test
    fun anAnswerTheLocalTablesDoNotTakeIsRefusedWholeAndIsNotLoadedInsteadOfAnError() = runTest {
        // A newer server may send what this app's tables do not allow: a portion without a weight, a new state.
        val lentils = FakeServer.food(30, "Lentils, raw", 352.0)
        val noWeight = ApiFoodDetail(lentils, food_portion = listOf(ApiFoodPortion(30, "1 cup", 0.0, 1, 1)))
        assertFailsWith<ServerDataException> { store.store(noWeight) }
        assertNull(row(core, 30)) // the food row that was written before the portion is not left behind

        server.foods[30] = Json { encodeDefaults = true }.encodeToString(ApiFoodDetail.serializer(), noWeight)
        assertFalse(core.cacheFood(30)) // the amount sheet says "not loaded"; nothing is thrown at the screen
        assertNull(row(core, 30))

        server.foods[31] = FakeServer.detail(FakeServer.food(31, "Peas, frozen", 77.0, state = "frozen"))
        assertFalse(core.cacheFood(31))
        assertFailsWith<ServerDataException> { store.storeStub(FakeServer.food(31, "Peas, frozen", 77.0, state = "frozen")) }

        // What the app has no use for is left out, and the rest of the answer is kept: an alias in a third language.
        store.store(ApiFoodDetail(lentils, food_alias = listOf(ApiFoodAlias(30, "de", "linsen"), ApiFoodAlias(30, "ru", "чечевица"))))
        assertEquals(listOf(30L to "чечевица"), core.foods.aliasCandidates("%чечев%"))
        assertEquals(emptyList(), core.foods.aliasCandidates("%linsen%"))
    }

    @Test
    fun aFoodThatIsOnThePhoneDoesNotWaitForASlowServer() = runTest {
        // After a restored backup every reference food is a bare row; it can be logged by weight as it is.
        val lentils = FakeServer.food(30, "Lentils, raw", 352.0)
        store.storeStub(lentils)
        server.foods[30] = FakeServer.detail(lentils)
        val access = server.access()
        val impatient = RemoteFoodSource(
            FoodApi(AppHttp(access.config, access.engine) { false }), store, core.foods, core.offProducts,
            refreshTimeout = 150.milliseconds,
        )

        server.answerAfterMs = 5_000
        val waited = measureTime { assertTrue(impatient.cache(30)) }
        assertTrue(waited < 3.seconds, "The amount sheet waited $waited")
        assertEquals(ServerFoodStore.Local.STUB, store.local(30))

        server.answerAfterMs = 0
        assertTrue(impatient.cache(30)) // no answer in time is not an answer: the next opening asks again
        assertEquals(ServerFoodStore.Local.COMPLETE, store.local(30))
    }

    @Test
    fun aFoodTheServerCannotCompleteIsAskedForOnceNotOnEveryOpening() = runTest {
        // Kept after its pack was deleted (switched off), and the server does not have it any more.
        store.store(detail(FakeServer.detail(FakeServer.food(30, "Lentils, raw", 352.0, active = 0))))
        assertEquals(ServerFoodStore.Local.INACTIVE, store.local(30))
        assertTrue(core.cacheFood(30))
        assertTrue(core.cacheFood(30))
        assertEquals(listOf("/api/app/v1/foods/30"), server.paths)

        // The same for a bare row the server answers with a switched-off food.
        store.storeStub(FakeServer.food(31, "Lentils, pink, raw", 358.0))
        server.foods[31] = FakeServer.detail(FakeServer.food(31, "Lentils, pink, raw", 358.0, active = 0))
        assertTrue(core.cacheFood(31))
        assertTrue(core.cacheFood(31))
        assertEquals(listOf("/api/app/v1/foods/30", "/api/app/v1/foods/31"), server.paths)
    }

    @Test
    fun aFoodFoundByTheSearchCanBeLoggedEvenWhenItsDetailCannotBeFetched() = runTest {
        server.search["lentils"] = FakeServer.searchAnswer(FakeServer.food(30, "Lentils, raw", 352.0))
        core.remoteFoods!!.search(com.nutritrack.shared.food.source.FoodQuery("lentils", 20))
        server.down = true
        assertTrue(core.cacheFood(30))
        assertEquals(ServerFoodStore.Local.STUB, store.local(30))
        assertFalse(core.cacheFood(31)) // was never in an answer
    }
}
