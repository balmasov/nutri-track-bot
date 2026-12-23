package com.nutritrack.shared.food.source

import com.nutritrack.shared.app.FoodMode
import com.nutritrack.shared.barcode.UserProductService
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.food.search.FoodSearchResult
import com.nutritrack.shared.food.source.FoodSearchState.Server
import com.nutritrack.shared.label.LabelInput
import com.nutritrack.shared.label.ServingInput
import com.nutritrack.shared.net.RemoteException
import com.nutritrack.shared.support.FakeServer
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.testCore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class FoodSearchCoordinatorTest {
    /** A source the test scripts: what it answers, how long it takes, and what it was asked. */
    private class ScriptedSource(private val answerAfterMs: Long = 0) : FoodDataSource {
        val asked = mutableListOf<String>()
        val answered = mutableListOf<String>()
        val cancelled = mutableListOf<String>()
        var results: (String) -> List<FoodSearchResult> = { emptyList() }
        var failure: RemoteException? = null

        override suspend fun search(query: FoodQuery): List<FoodSearchResult> {
            asked.add(query.text)
            try {
                delay(answerAfterMs)
            } catch (e: kotlinx.coroutines.CancellationException) {
                cancelled.add(query.text)
                throw e
            }
            failure?.let { throw it }
            answered.add(query.text)
            return results(query.text)
        }

        override suspend fun barcode(code: String, exact: Boolean): FoodDataSource.Found? = null
    }

    private fun food(id: Long, name: String, onDevice: Boolean = true, source: FoodSource = FoodSource.FDC_SR_LEGACY) =
        FoodSearchResult(FoodSearchResult.Type.REFERENCE_FOOD, id, name, null, PrepState.UNKNOWN, "g", source, Nutrients(100.0, null, null, null), onDevice)

    private fun recipe(id: Long, name: String) =
        FoodSearchResult(FoodSearchResult.Type.USER_RECIPE, id, name, null, PrepState.COOKED, "g", FoodSource.USER, null)

    private fun TestScope.coordinator(
        local: FoodDataSource,
        remote: FoodDataSource?,
        offlineOnly: () -> Boolean = { false },
        onDevice: (Collection<Long>) -> Set<Long> = { emptySet() },
    ) = FoodSearchCoordinator(local, remote, offlineOnly, onDevice, 250.milliseconds, StandardTestDispatcher(testScheduler))

    @Test
    fun localResultsComeFirstAndTheServersAreAppendedWithoutDuplicates() = runTest {
        val local = ScriptedSource().apply { results = { listOf(recipe(2, "Chicken soup"), food(5, "Chicken, raw"), food(6, "Chicken, roasted")) } }
        // The server knows food 6 too, a recipe-unrelated food with id 2, and two new ones (one of them twice).
        val remote = ScriptedSource().apply {
            results = { listOf(food(6, "Chicken, roasted", false), food(40, "Chicken, canned", false), food(2, "Chicken broth", false),
                food(41, "Chicken, ground", false), food(40, "Chicken, canned", false)) }
        }
        val states = coordinator(local, remote).search("  chicken ", "en", 40).toList()

        assertEquals(listOf(Server.LOADING, Server.ANSWERED), states.map { it.server })
        assertEquals(listOf("Chicken soup", "Chicken, raw", "Chicken, roasted"), states[0].results.map { it.name })
        assertEquals(
            listOf("Chicken soup", "Chicken, raw", "Chicken, roasted", "Chicken, canned", "Chicken broth", "Chicken, ground"),
            states[1].results.map { it.name },
        )
        assertEquals("chicken", states[1].query)
        // Food 2 is not the recipe with id 2: ids of recipes and foods are different things.
        assertEquals(listOf(true, true, true, false, false, false), states[1].results.map { it.onDevice })
        assertEquals(listOf("chicken"), remote.asked)
    }

    @Test
    fun aServerFoodThatIsOnThePhoneButNotAmongTheLocalResultsIsNotMarkedAsNew() = runTest {
        val local = ScriptedSource().apply { results = { listOf(food(5, "Chicken, raw")) } }
        val remote = ScriptedSource().apply { results = { listOf(food(40, "Chicken, canned", false), food(41, "Chicken, ground", false)) } }
        val states = coordinator(local, remote, onDevice = { ids -> ids.filter { it == 41L }.toSet() }).search("chicken", "en", 40).toList()
        assertEquals(listOf(5L to true, 40L to false, 41L to true), states.last().results.map { it.id to it.onDevice })
    }

    @Test
    fun theServerIsAskedOnlyAfterAPauseInTyping() = runTest {
        val local = ScriptedSource().apply { results = { listOf(food(1, "local $it")) } }
        val remote = ScriptedSource().apply { results = { listOf(food(50, "remote $it", false)) } }
        val typed = flow {
            emit("ch")
            delay(100)
            emit("chi")
            delay(100)
            emit("chic")
            delay(100)
            emit("chic") // the same text again is not a new query
            delay(1000)
            emit("chicken")
        }
        val states = coordinator(local, remote).searchLatest(typed, "en", 40).toList()

        assertEquals(listOf("chic", "chicken"), remote.asked) // "ch" and "chi" never reached the server
        assertEquals(listOf("chic", "chicken"), local.asked) // nor the phone's search: they were replaced while they waited
        assertEquals(
            listOf("chic" to Server.LOADING, "chic" to Server.ANSWERED, "chicken" to Server.LOADING, "chicken" to Server.ANSWERED),
            states.map { it.query to it.server },
        )
        assertEquals(listOf("local chicken", "remote chicken"), states.last().results.map { it.name })
    }

    @Test
    fun thePhoneIsSearchedBeforeTheServerIsAskedAndBothWaitForAPauseInTyping() = runTest {
        val local = ScriptedSource().apply { results = { listOf(food(1, "local $it")) } }
        val remote = ScriptedSource().apply { results = { listOf(food(50, "remote $it", false)) } }
        val seen = mutableListOf<FoodSearchState>()
        val job = launch { coordinator(local, remote).search("rice", "en", 40).collect { seen.add(it) } }
        advanceTimeBy(199)
        runCurrent()
        assertEquals(emptyList(), local.asked) // a keystroke 199 ms later would still replace this query for free
        advanceTimeBy(2)
        runCurrent()
        assertEquals(listOf("rice"), local.asked)
        assertEquals(listOf(Server.LOADING), seen.map { it.server }) // the phone's foods show without the server
        assertEquals(emptyList(), remote.asked)
        advanceTimeBy(50)
        runCurrent()
        assertEquals(listOf("rice"), remote.asked) // 250 ms after the keystroke
        job.join()
        assertEquals(listOf(Server.LOADING, Server.ANSWERED), seen.map { it.server })
    }

    @Test
    fun fastTypingStartsOneSearchOfThePhoneNotOnePerKeystroke() = runTest {
        // The search of the phone is database work that cannot be stopped once it runs.
        val local = ScriptedSource().apply { results = { listOf(food(1, "local $it")) } }
        val typed = flow {
            for (text in listOf("c", "ch", "choc", "chocol", "chocolate")) {
                emit(text)
                delay(80)
            }
        }
        val states = coordinator(local, null).searchLatest(typed, "en", 40).toList()
        assertEquals(listOf("chocolate"), local.asked)
        assertEquals(listOf("chocolate" to Server.NOT_ASKED), states.map { it.query to it.server })
    }

    @Test
    fun aNewQueryCancelsTheRequestOfTheOldOne() = runTest {
        val local = ScriptedSource()
        val remote = ScriptedSource(answerAfterMs = 2000).apply { results = { listOf(food(50, "remote $it", false)) } }
        val typed = flow {
            emit("rice")
            delay(1000) // the request for "rice" left 750 ms ago and has not come back
            emit("rice cooked")
        }
        val states = coordinator(local, remote).searchLatest(typed, "en", 40).toList()

        assertEquals(listOf("rice", "rice cooked"), remote.asked)
        assertEquals(listOf("rice"), remote.cancelled)
        assertEquals(listOf("rice cooked"), remote.answered)
        assertEquals(listOf("remote rice cooked"), states.last().results.map { it.name })
        assertFalse(states.any { it.query == "rice" && it.server == Server.ANSWERED }) // the stale answer is never shown
    }

    @Test
    fun leavingTheScreenCancelsTheRequest() = runTest {
        val remote = ScriptedSource(answerAfterMs = 5000)
        val seen = mutableListOf<FoodSearchState>()
        val job = launch { coordinator(ScriptedSource(), remote).search("rice", "en", 40).collect { seen.add(it) } }
        advanceTimeBy(300)
        runCurrent()
        assertEquals(listOf("rice"), remote.asked)
        job.cancel()
        advanceUntilIdle()
        assertEquals(listOf("rice"), remote.cancelled)
        assertEquals(listOf(Server.LOADING), seen.map { it.server })
    }

    @Test
    fun whenTheServerGivesNoAnswerTheLocalResultsStayWithAQuietNote() = runTest {
        val local = ScriptedSource().apply { results = { listOf(food(5, "Chicken, raw")) } }
        val remote = ScriptedSource()
        for (reason in listOf(RemoteException.Reason.UNREACHABLE, RemoteException.Reason.REJECTED, RemoteException.Reason.INVALID)) {
            remote.failure = RemoteException(reason, "no answer")
            val states = coordinator(local, remote).search("chicken", "en", 40).toList() // no exception reaches the screen
            assertEquals(listOf(Server.LOADING, Server.UNREACHABLE), states.map { it.server }, reason.name)
            assertEquals(listOf("Chicken, raw"), states.last().results.map { it.name })
            // Only a server that is not there leads to the offer of the databases (S5-02).
            assertEquals(reason == RemoteException.Reason.UNREACHABLE, states.last().serverDown, reason.name)
        }
        remote.failure = RemoteException(RemoteException.Reason.REJECTED, "broken", status = 503)
        assertTrue(coordinator(local, remote).search("chicken", "en", 40).toList().last().serverDown)
        remote.failure = RemoteException(RemoteException.Reason.REJECTED, "slow down", status = 429)
        assertFalse(coordinator(local, remote).search("chicken", "en", 40).toList().last().serverDown)
    }

    @Test
    fun offlineOnlyNeverCallsTheServerSource() = runTest {
        val local = ScriptedSource().apply { results = { listOf(food(5, "Chicken, raw")) } }
        val remote = ScriptedSource().apply { results = { listOf(food(40, "Chicken, canned", false)) } }
        var offlineOnly = true
        val coordinator = coordinator(local, remote, offlineOnly = { offlineOnly })

        val offline = coordinator.search("chicken", "en", 40).toList()
        assertEquals(listOf(Server.NOT_ASKED), offline.map { it.server })
        assertEquals(listOf("Chicken, raw"), offline.single().results.map { it.name })
        assertEquals(emptyList(), remote.asked)

        offlineOnly = false // the mode is read for every query
        assertEquals(Server.ANSWERED, coordinator.search("chicken", "en", 40).toList().last().server)
        assertEquals(listOf("chicken"), remote.asked)
    }

    @Test
    fun switchingToOfflineOnlyWhileAQueryWaitsDropsItsRequest() = runTest {
        var offlineOnly = false
        val remote = ScriptedSource().apply { failure = RemoteException(RemoteException.Reason.OFFLINE_ONLY, "refused by the client") }
        val states = coordinator(ScriptedSource(), remote, offlineOnly = { offlineOnly }).search("chicken", "en", 40).toList()
        assertEquals(listOf(Server.LOADING, Server.NOT_ASKED), states.map { it.server }) // not "unreachable": nothing is wrong
    }

    @Test
    fun shortOrEmptyQueriesAndABuildWithoutAServerStayOnThePhone() = runTest {
        val local = ScriptedSource().apply { results = { listOf(food(5, "Chicken, raw")) } }
        val remote = ScriptedSource()
        val coordinator = coordinator(local, remote)
        assertEquals(listOf(FoodSearchState.EMPTY), coordinator.search("   ", "en", 40).toList())
        assertEquals(listOf(Server.NOT_ASKED), coordinator.search("c", "en", 40).toList().map { it.server }) // the server needs 2 characters
        assertEquals(emptyList(), remote.asked)
        assertEquals(listOf("c"), local.asked)

        assertEquals(listOf(Server.NOT_ASKED), coordinator(local, null).search("chicken", "en", 40).toList().map { it.server })
    }

    @Test
    fun theLanguageAndLimitAreHandedToBothSources() = runTest {
        val queries = mutableListOf<FoodQuery>()
        val recording = object : FoodDataSource {
            override suspend fun search(query: FoodQuery): List<FoodSearchResult> = emptyList<FoodSearchResult>().also { queries.add(query) }
            override suspend fun barcode(code: String, exact: Boolean): FoodDataSource.Found? = null
        }
        coordinator(recording, recording).search("гречка", "ru", 30).toList()
        assertEquals(listOf(FoodQuery("гречка", 30, "ru"), FoodQuery("гречка", 30, "ru")), queries)
    }

    // --- the real sources: the phone's database and the server client -------------------------------------------

    @Test
    fun onACleanPhoneTheServerFindsTheFoodsInEnglishAndRussian() = runTest {
        val server = FakeServer()
        val core = testCore(server = server.access())
        server.search["chicken breast"] = FakeServer.searchAnswer(FakeServer.food(5, "Chicken, broilers or fryers, breast, meat only, raw", 120.0, state = "raw"))
        server.search["гречка"] = FakeServer.searchAnswer(FakeServer.food(3, "Buckwheat groats, roasted, dry", 346.0, state = "dry"))
        val coordinator = FoodSearchCoordinator(core.localFoods, core.remoteFoods, { core.appState.get().offlineOnly },
            core.serverFoods::onDevice, 250.milliseconds, StandardTestDispatcher(testScheduler))

        val english = coordinator.search("chicken breast", "en", 40).toList()
        assertEquals(emptyList(), english.first().results) // nothing on the phone
        assertEquals(listOf("Chicken, broilers or fryers, breast, meat only, raw"), english.last().results.map { it.name })
        assertEquals(PrepState.RAW, english.last().results.single().state)
        assertFalse(english.last().results.single().onDevice)

        val russian = coordinator.search("гречка", "ru", 40).toList()
        assertEquals(listOf(3L), russian.last().results.map { it.id })
        assertEquals("/api/app/v1/foods/search", server.seen.last().path)
        assertTrue(server.seen.last().query.endsWith("&lang=ru&limit=40"))
    }

    @Test
    fun aFoodThatWasOpenedIsFoundOnThePhoneAfterwardsAlsoWithoutTheServer() = runTest {
        val server = FakeServer()
        val core = testCore(server = server.access())
        val rice = FakeServer.food(1, "Rice, white, long-grain, raw", 365.0, state = "raw")
        server.search["rice"] = FakeServer.searchAnswer(rice, FakeServer.food(2, "Rice, white, long-grain, cooked", 130.0, state = "cooked"))
        server.foods[1] = FakeServer.detail(rice)
        val coordinator = FoodSearchCoordinator(core.localFoods, core.remoteFoods, { core.appState.get().offlineOnly },
            core.serverFoods::onDevice, 250.milliseconds, StandardTestDispatcher(testScheduler))

        assertEquals(listOf(false, false), coordinator.search("rice", "en", 40).toList().last().results.map { it.onDevice })
        assertTrue(core.cacheFood(1)) // the user opens the first result

        val again = coordinator.search("rice", "en", 40).toList()
        assertEquals(listOf(1L), again.first().results.map { it.id }) // now it is a local result, shown at once
        assertEquals(listOf(1L to true, 2L to false), again.last().results.map { it.id to it.onDevice })

        server.down = true // airplane mode
        val offline = coordinator.search("rice", "en", 40).toList()
        assertEquals(Server.UNREACHABLE, offline.last().server)
        assertEquals(listOf(1L), offline.last().results.map { it.id })

        core.appState.setFoodMode(FoodMode.OFFLINE_ONLY)
        val before = server.seen.size
        val offlineOnly = coordinator.search("rice", "en", 40).toList()
        assertEquals(listOf(Server.NOT_ASKED), offlineOnly.map { it.server })
        assertEquals(listOf(1L), offlineOnly.single().results.map { it.id })
        assertEquals(before, server.seen.size)
    }

    @Test
    fun localFoodsOfAPackAndServerFoodsAreMergedById() = runTest {
        val server = FakeServer()
        val core = testCore(server = server.access()).also(Fixtures::seed)
        // The server's answer: two foods the phone has (same ids), one it has not.
        server.search["buckwheat"] = FakeServer.searchAnswer(
            FakeServer.food(Fixtures.BUCKWHEAT_DRY, "Buckwheat groats, roasted, dry", 346.0, state = "dry"),
            FakeServer.food(Fixtures.BUCKWHEAT_COOKED, "Buckwheat groats, roasted, cooked", 92.0, state = "cooked"),
            FakeServer.food(60, "Buckwheat flour, whole-groat", 335.0),
        )
        val coordinator = FoodSearchCoordinator(core.localFoods, core.remoteFoods, { false }, core.serverFoods::onDevice,
            250.milliseconds, StandardTestDispatcher(testScheduler))
        val states = coordinator.search("buckwheat", "en", 40).toList()
        assertEquals(setOf(Fixtures.BUCKWHEAT_DRY, Fixtures.BUCKWHEAT_COOKED), states.first().results.map { it.id }.toSet())
        assertEquals(states.first().results.map { it.id } + 60L, states.last().results.map { it.id })
        assertEquals(listOf(true, true, false), states.last().results.map { it.onDevice })
    }

    @Test
    fun theUsersOwnProductsAreFoundOnlineAndOffline() = runTest {
        val server = FakeServer()
        val core = testCore(server = server.access()).also(Fixtures::seed)
        val product = UserProductService.LabelProduct(
            gtin = "4607001234560", name = "Buckwheat crackers", serving = ServingInput.Serving(50.0, "g", "50 g"),
            basis = UserProductService.Basis.PER_100, values = LabelInput.Values(380.0, 3.0, 75.0, 12.0),
        )
        val crackers = assertIs<UserProductService.Saved>(core.userProducts.submit(product)).foodId
        server.search["buckwheat"] = FakeServer.searchAnswer(
            FakeServer.food(Fixtures.BUCKWHEAT_DRY, "Buckwheat groats, roasted, dry", 346.0, state = "dry"),
            FakeServer.food(60, "Buckwheat flour, whole-groat", 335.0),
        )
        val coordinator = FoodSearchCoordinator(core.localFoods, core.remoteFoods, { core.appState.get().offlineOnly },
            core.serverFoods::onDevice, 250.milliseconds, StandardTestDispatcher(testScheduler))

        val online = coordinator.search("buckwheat", "en", 40).toList().last()
        assertEquals(Server.ANSWERED, online.server)
        assertEquals(FoodSearchResult.Type.USER_FOOD, online.results.first().type)
        assertEquals(crackers, online.results.first().id)
        assertEquals(1, online.results.count { it.id == crackers })
        assertEquals(60L, online.results.last().id) // the server's food that the phone has not, after the local ones

        server.down = true
        val unreachable = coordinator.search("buckwheat", "en", 40).toList().last()
        assertEquals(Server.UNREACHABLE, unreachable.server)
        assertEquals(crackers, unreachable.results.first().id)

        core.appState.setFoodMode(FoodMode.OFFLINE_ONLY)
        val offline = coordinator.search("buckwheat", "en", 40).toList()
        assertEquals(listOf(Server.NOT_ASKED), offline.map { it.server })
        assertEquals(crackers, offline.single().results.first().id)
    }
}
