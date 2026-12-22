package com.nutritrack.shared.net

import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.app.FoodMode
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.food.source.FoodSearchState
import com.nutritrack.shared.support.FakeServer
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.inMemoryDriver
import io.ktor.client.request.get
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** `GET /api/app/v1/status`: when it is asked, what it carries, and what its answer stops and leaves alone. */
class AppStatusTest {
    private val server = FakeServer()
    private val clock = MutableClock()
    private val database = createDatabase(inMemoryDriver())

    private fun TestScope.core(versionCode: Int? = 5, appKey: String? = null) = NutriCore(
        database, server.access(appKey = appKey, versionCode = versionCode), clock,
        backgroundScope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler)),
    )

    private fun answer(min: Int, latest: Int, notice: String? = null) {
        server.status = """{"minSupportedVersionCode":$min,"latestVersionCode":$latest,"noticeKey":${notice?.let { "\"$it\"" }}}"""
    }

    private suspend fun NutriCore.serverState() = foodSearch.search("rice", "en", 10).last().server
    private val statusCalls get() = server.paths.count { it == AppHttp.STATUS_PATH }

    @Test
    fun itIsAskedWithTheFirstFoodCallAndThenEverySixHours() = runTest {
        val core = core()
        assertEquals(0, statusCalls) // starting the app sends nothing
        core.serverState()
        core.serverState()
        assertEquals(1, statusCalls)
        clock.advance(5.hours + 59.minutes)
        core.serverState()
        assertEquals(1, statusCalls)
        clock.advance(1.minutes)
        core.serverState()
        assertEquals(2, statusCalls)
        core(5).serverState() // the app was started again
        assertEquals(3, statusCalls)
    }

    @Test
    fun aFailedCheckCountsAndLeavesTheFoodCallAlone() = runTest {
        server.status = null // 404: a server that does not have the call yet
        val core = core()
        assertEquals(FoodSearchState.Server.ANSWERED, core.serverState())
        assertEquals(FoodSearchState.Server.ANSWERED, core.serverState())
        assertEquals(1, statusCalls)
        for (nonsense in listOf("<html>", "{}", """{"minSupportedVersionCode":9,"latestVersionCode":8,"noticeKey":null}""", """{"minSupportedVersionCode":0,"latestVersionCode":8}""")) {
            server.status = nonsense
            clock.advance(6.hours)
            assertEquals(FoodSearchState.Server.ANSWERED, core.serverState(), nonsense)
            assertEquals(AppStatus(), core.appStatus.state.value, nonsense)
        }
        assertEquals(5, statusCalls)
    }

    @Test
    fun aSlowCheckDoesNotHoldUpTheSearch() = runTest {
        val never = CompletableDeferred<Unit>()
        server.onRequest[AppHttp.STATUS_PATH] = { never.await() }
        assertEquals(FoodSearchState.Server.ANSWERED, core().serverState())
        assertEquals(0, statusCalls)
        never.complete(Unit)
    }

    @Test
    fun theRequestSaysNothingAboutTheAppOrTheUser() = runTest {
        core(appKey = "build-key").serverState()
        val status = server.seen.single { it.path == AppHttp.STATUS_PATH }
        assertEquals("", status.query)
        assertEquals("NutriTrack", status.headers[HttpHeaders.UserAgent])
        assertNull(status.headers[AppHttp.APP_KEY_HEADER])
        val search = server.seen.single { it.path != AppHttp.STATUS_PATH }
        assertEquals("NutriTrack/0.1-test", search.headers[HttpHeaders.UserAgent])
        assertEquals("build-key", search.headers[AppHttp.APP_KEY_HEADER])
    }

    @Test
    fun offlineOnlyModeAsksNothing() = runTest {
        val core = core()
        core.setFoodMode(FoodMode.OFFLINE_ONLY)
        assertEquals(FoodSearchState.Server.NOT_ASKED, core.serverState())
        core.packs.checkForUpdates()
        assertEquals(emptyList(), server.paths)
    }

    @Test
    fun belowTheMinimumNothingButTheStatusRequestIsSent() = runTest {
        answer(min = 6, latest = 7)
        val core = core()
        core.serverState()
        assertEquals(AppStatus(updateRequired = true), core.appStatus.state.value)

        server.seen.clear()
        assertEquals(FoodSearchState.Server.UPDATE_REQUIRED, core.serverState())
        assertFalse(core.packs.checkForUpdates())
        assertFalse(core.packs.state.value.checkFailed) // not a connection problem: the card says what it is
        assertEquals(emptyList(), server.paths)

        // The block is kept over a restart, and the first search asks once more.
        val restarted = core()
        assertEquals(FoodSearchState.Server.UPDATE_REQUIRED, restarted.serverState())
        assertEquals(listOf(AppHttp.STATUS_PATH), server.paths)
        // Refused requests never left the phone: they are not in the activity log.
        assertEquals(listOf(RequestLog.Kind.STATUS), restarted.requestLog.requests.value.map { it.kind })
    }

    @Test
    fun theGuardIsInTheOneHttpClient() = runTest {
        var required = true
        val http = AppHttp(ServerConfig(FakeServer.BASE_URL, "1"), server.engine, updateRequired = { required }) { false }
        assertFailsWith<UpdateRequiredException> { http.client.get(http.url("/api/app/v1/foods/search?q=rice")) }
        assertFailsWith<UpdateRequiredException> { http.client.get(http.url("/api/app/v1/relay/messages")) }
        assertEquals(emptyList(), server.paths)
        assertEquals(HttpStatusCode.OK, http.client.get(http.url(AppHttp.STATUS_PATH)).status)
        required = false
        http.client.get(http.url("/api/app/v1/foods/search?q=rice"))
        assertEquals(2, server.paths.size)
    }

    @Test
    fun aLowerMinimumEndsTheBlockWithTheSearchThatIsDueForACheck() = runTest {
        answer(min = 6, latest = 7)
        val core = core()
        core.serverState()
        answer(min = 5, latest = 7)
        assertEquals(FoodSearchState.Server.UPDATE_REQUIRED, core.serverState())
        clock.advance(6.hours)
        assertEquals(FoodSearchState.Server.ANSWERED, core.serverState())
        assertEquals(AppStatus(updateAvailable = true), core.appStatus.state.value)
    }

    @Test
    fun anUpdateOfTheAppEndsTheBlockByItself() = runTest {
        answer(min = 6, latest = 6)
        core(versionCode = 5).serverState()
        server.down = true
        val updated = core(versionCode = 6)
        assertEquals(AppStatus(), updated.appStatus.refresh())
        assertEquals(FoodSearchState.Server.UNREACHABLE, updated.serverState()) // asked, not refused
    }

    @Test
    fun theLineAboutANewVersionIsClosedPerVersion() = runTest {
        answer(min = 1, latest = 6)
        val core = core()
        core.serverState()
        assertTrue(core.appStatus.state.value.updateAvailable)
        core.appStatus.dismissUpdate()
        assertFalse(core.appStatus.state.value.updateAvailable)
        clock.advance(6.hours)
        core.serverState() // the same answer again
        assertFalse(core.appStatus.state.value.updateAvailable)
        answer(min = 1, latest = 7)
        clock.advance(6.hours)
        core.serverState()
        assertTrue(core.appStatus.state.value.updateAvailable)
    }

    @Test
    fun aNoticeIsShownForADayAndOnlyWithAValidKey() = runTest {
        answer(min = 1, latest = 5, notice = "maintenance")
        val core = core()
        core.serverState()
        assertEquals("maintenance", core.appStatus.state.value.noticeKey)
        clock.advance(24.hours)
        assertNull(core.appStatus.refresh().noticeKey)
        answer(min = 1, latest = 5, notice = "Not A Key!")
        core.serverState()
        assertEquals(AppStatus(), core.appStatus.state.value)
    }
}
