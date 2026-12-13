package com.nutritrack.shared.net

import com.nutritrack.shared.app.FoodMode
import com.nutritrack.shared.barcode.BarcodeLookupService
import com.nutritrack.shared.food.source.FoodQuery
import com.nutritrack.shared.packs.PackKind
import com.nutritrack.shared.packs.PackOutcome
import com.nutritrack.shared.support.ApiExamples
import com.nutritrack.shared.support.FakeServer
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.testCore
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * The hard rule of offline-only mode: no code path opens a network connection. Every network feature of the domain
 * is driven here with the mode on, against a server that would answer, and the server must see nothing.
 */
class OfflineOnlyModeTest {
    private val server = FakeServer().apply {
        search["rice"] = ApiExamples.SEARCH
        foods[3] = ApiExamples.FOOD_DETAIL
        barcodes["0070000000031"] = ApiExamples.BARCODE_OFF
        manifest = ApiExamples.MANIFEST
    }
    private val core = testCore(server = server.access()).also(Fixtures::seed)

    @Test
    fun nothingReachesTheServerInOfflineOnlyMode() = runTest {
        core.appState.setFoodMode(FoodMode.OFFLINE_ONLY)

        // search: only the phone's foods
        val states = core.foodSearch.search("rice", "en", 40).toList()
        assertEquals(1, states.size)
        assertTrue(states.single().results.isNotEmpty())
        assertTrue(states.single().results.all { it.onDevice })
        // the server source itself refuses, should anything call it directly
        assertEquals(RemoteException.Reason.OFFLINE_ONLY,
            assertFailsWith<RemoteException> { core.remoteFoods!!.search(FoodQuery("rice", 20)) }.reason)
        assertEquals(RemoteException.Reason.OFFLINE_ONLY,
            assertFailsWith<RemoteException> { core.remoteFoods!!.barcode("70000000031", exact = true) }.reason)
        // opening a food
        assertTrue(core.cacheFood(Fixtures.RICE_RAW))
        assertFalse(core.cacheFood(9999)) // not on the phone: not fetched either
        // barcode
        assertIs<BarcodeLookupService.NotFound>(core.barcodes.lookup("0070000000031"))
        // packs: the manifest check and a download
        assertFalse(core.packs.checkForUpdates())
        assertFalse(core.packs.state.value.checkFailed) // nothing failed: nothing was asked
        for (kind in PackKind.entries) assertEquals(PackOutcome.OFFLINE_ONLY, core.packs.install(kind))

        assertEquals(emptyList(), server.seen)
    }

    @Test
    fun theSameCallsDoReachTheServerInOnlineMode() = runTest {
        assertEquals(FoodMode.ONLINE, core.appState.get().foodMode) // the default of a new install
        core.foodSearch.search("rice", "en", 40).toList()
        core.barcodes.lookup("0070000000031")
        core.packs.checkForUpdates()
        assertEquals(
            listOf("/api/app/v1/foods/search", "/api/app/v1/barcodes/0070000000031", "/api/app/v1/packs/manifest"),
            server.paths,
        )
        assertTrue(server.seen.all { it.headers["User-Agent"] == "NutriTrack/0.1-test" })
    }

    @Test
    fun aPhoneWithoutAServerWorksOnItsOwnData() = runTest {
        val alone = testCore().also(Fixtures::seed)
        assertFalse(alone.hasServer)
        assertEquals(null, alone.remoteFoods)
        assertTrue(alone.foodSearch.search("rice", "en", 40).toList().single().results.isNotEmpty())
        assertFalse(alone.packs.available)
        assertFalse(alone.packs.checkForUpdates())
        assertEquals(PackOutcome.FAILED, alone.packs.install(PackKind.GENERIC))
    }

    @Test
    fun goingOfflineOnlyClosesWhatTheOnlineModeLeftOpen() = runTest {
        var closed = 0
        val core = testCore(server = FakeServer().access(closeConnections = { closed++ }))

        core.setFoodMode(FoodMode.ONLINE)
        assertEquals(0, closed)
        core.setFoodMode(FoodMode.OFFLINE_ONLY)
        assertEquals(1, closed)
        // A mode that came another way (a restored backup) is applied by the caller ...
        core.applyFoodMode()
        assertEquals(2, closed)
        // ... and, whoever forgot to, by the first request that is refused.
        assertFailsWith<RemoteException> { core.remoteFoods!!.search(FoodQuery("rice", 20)) }
        assertEquals(3, closed)

        core.setFoodMode(FoodMode.ONLINE)
        core.applyFoodMode()
        assertEquals(3, closed)
    }
}
