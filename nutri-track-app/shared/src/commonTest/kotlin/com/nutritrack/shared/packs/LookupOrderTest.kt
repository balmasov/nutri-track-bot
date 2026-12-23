package com.nutritrack.shared.packs

import com.nutritrack.shared.app.FoodMode
import com.nutritrack.shared.barcode.ScanOutcome
import com.nutritrack.shared.db.Installed_pack
import com.nutritrack.shared.food.source.FoodSearchCoordinator
import com.nutritrack.shared.food.source.FoodSearchState
import com.nutritrack.shared.food.source.FoodSearchState.Server
import com.nutritrack.shared.support.ApiExamples
import com.nutritrack.shared.support.FakeServer
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.testCore
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds

/**
 * The order of a lookup (S5-02): the phone, then our server in online mode, and when the server is not there and the
 * databases that could have answered are not on the phone, the offer to download them. Every combination of: the
 * databases on the phone or not, what the server does, the mode, and whether the sheet came up before.
 *
 * "Not found" is a real answer and never leads to an offer; neither does a server that refuses (too many requests).
 */
class LookupOrderTest {
    private enum class ServerIs { ANSWERS, DOWN, BROKEN, REFUSES }

    private val clock = MutableClock()
    private val server = FakeServer().apply {
        barcodes["0041143051603"] = ApiExamples.BARCODE_FDC
        search["oat bites"] = FakeServer.searchAnswer(FakeServer.food(900, "Oat bites", 400.0, source = "fdc_branded", brand = "Test"))
    }
    private val core = testCore(clock, server.access())

    private fun server(state: ServerIs) {
        server.down = state == ServerIs.DOWN
        server.failWith = when (state) {
            ServerIs.BROKEN -> HttpStatusCode.ServiceUnavailable
            ServerIs.REFUSES -> HttpStatusCode.TooManyRequests
            else -> null
        }
    }

    /** The database is on the phone as far as the app knows; its foods are whatever the test put there. */
    private fun onPhone(vararg kinds: PackKind) = kinds.forEach {
        core.database.packQueries.saveInstalledPack(
            Installed_pack(it.id, "2026-12-01.1", 1, 1, 1000, "{}", "{}", "CC0-1.0", "url", "notice", ""),
        )
    }

    /** The sheet came up a moment ago (and the first scan had its offer): for now only the line is left. */
    private fun theSheetCameUpBefore() {
        assertEquals(PackOfferKind.SHEET, core.packOffers.afterScan(serverDown = true))
    }

    /** What the scanner does: the lookup, then the question how to offer the databases. */
    private suspend fun scan(gtin: String): Pair<ScanOutcome, PackOfferKind> {
        val outcome = core.scanLookup.scanned(gtin)
        val down = (outcome as? ScanOutcome.Unreachable)?.serverDown == true
        return outcome to core.packOffers.afterScan(down)
    }

    /** What the search screen does with the last state of a query. */
    private suspend fun TestScope.search(text: String): Pair<FoodSearchState, PackOfferKind> {
        val coordinator = FoodSearchCoordinator(
            core.localFoods, core.remoteFoods, { core.appState.get().offlineOnly }, core.serverFoods::onDevice,
            250.milliseconds, StandardTestDispatcher(testScheduler),
        )
        val state = coordinator.search(text, "en", 40).toList().last()
        val offer = if (state.serverDown) core.packOffers.whenServerDown(PackOfferFor.SEARCH, deadEnd = state.results.isEmpty()) else PackOfferKind.NONE
        return state to offer
    }

    // --- a barcode -------------------------------------------------------------------------------------------

    @Test
    fun aBarcodeWithoutTheDatabasesOnThePhone() = runTest {
        // What the server does, whether it knows the product, whether the sheet came up before → what is offered.
        val known = "41143051603"
        val unknown = "4006381333931"
        val rows = listOf(
            // The server answers: found or not found are both answers. Only the first scan offers, once.
            Triple(ServerIs.ANSWERS, known, false) to PackOfferKind.SHEET,
            Triple(ServerIs.ANSWERS, unknown, false) to PackOfferKind.SHEET,
            Triple(ServerIs.ANSWERS, known, true) to PackOfferKind.NONE,
            Triple(ServerIs.ANSWERS, unknown, true) to PackOfferKind.NONE,
            // The server is not there: no connection, or a 5xx.
            Triple(ServerIs.DOWN, known, false) to PackOfferKind.SHEET,
            Triple(ServerIs.DOWN, known, true) to PackOfferKind.LINE,
            Triple(ServerIs.BROKEN, known, false) to PackOfferKind.SHEET,
            Triple(ServerIs.BROKEN, known, true) to PackOfferKind.LINE,
            // The server refuses (429): it is there. Like an answer, only the first scan offers.
            Triple(ServerIs.REFUSES, known, false) to PackOfferKind.SHEET,
            Triple(ServerIs.REFUSES, known, true) to PackOfferKind.NONE,
        )
        for ((given, offer) in rows) {
            val (state, gtin, before) = given
            val phone = LookupOrderTest()
            if (before) phone.theSheetCameUpBefore()
            phone.server(state)
            val (outcome, offered) = phone.scan(gtin)
            val what = "$state, ${if (gtin == known) "known" else "unknown"}, ${if (before) "offered before" else "never offered"}"
            when (state) {
                ServerIs.ANSWERS -> if (gtin == known) assertIs<ScanOutcome.Found>(outcome, what) else assertEquals(ScanOutcome.NotFound(gtin), outcome, what)
                ServerIs.DOWN, ServerIs.BROKEN -> assertEquals(ScanOutcome.Unreachable(gtin, serverDown = true), outcome, what)
                ServerIs.REFUSES -> assertEquals(ScanOutcome.Unreachable(gtin, serverDown = false), outcome, what)
            }
            assertEquals(1, phone.server.seen.size, what) // the phone had nothing: our server was asked, once
            assertEquals(offer, offered, what)
        }
    }

    @Test
    fun aBarcodeWithTheDatabasesOnThePhoneIsNeverFollowedByAnOffer() = runTest {
        for (state in ServerIs.entries) {
            val phone = LookupOrderTest()
            phone.onPhone(PackKind.BRANDED, PackKind.OFF_US)
            phone.server(state)
            val (outcome, offered) = phone.scan("4006381333931") // in neither database
            when (state) {
                ServerIs.ANSWERS -> assertEquals(ScanOutcome.NotFound("4006381333931"), outcome)
                ServerIs.DOWN, ServerIs.BROKEN -> assertEquals(ScanOutcome.Unreachable("4006381333931", serverDown = true), outcome)
                ServerIs.REFUSES -> assertEquals(ScanOutcome.Unreachable("4006381333931", serverDown = false), outcome)
            }
            assertEquals(PackOfferKind.NONE, offered, state.name)
            assertEquals(PackOfferMemory(), phone.core.packOffers.memory(), state.name)
        }
    }

    @Test
    fun aBarcodeThatIsOnThePhoneNeverAsksTheServer() = runTest {
        Fixtures.seed(core)
        onPhone(PackKind.BRANDED)
        for (state in ServerIs.entries) {
            server(state)
            val (outcome, offered) = scan("41143051603")
            assertTrue(assertIs<ScanOutcome.Found>(outcome, state.name).onPhone)
            assertEquals(PackOfferKind.NONE, offered, state.name)
        }
        assertEquals(emptyList(), server.seen)
    }

    @Test
    fun inOfflineOnlyModeNothingIsAskedAndNothingIsOffered() = runTest {
        core.appState.setFoodMode(FoodMode.OFFLINE_ONLY)
        for (state in ServerIs.entries) {
            server(state)
            val (outcome, offered) = scan("41143051603")
            assertEquals(ScanOutcome.OfflineOnly("41143051603"), outcome)
            assertEquals(PackOfferKind.NONE, offered)
            val (found, offer) = search("oat bites")
            assertEquals(Server.NOT_ASKED, found.server)
            assertEquals(PackOfferKind.NONE, offer)
        }
        assertEquals(emptyList(), server.seen)
        assertEquals(PackOfferMemory(), core.packOffers.memory()) // the offers are kept for when the app is online
    }

    @Test
    fun afterTheDownloadTheSameBarcodeIsFoundOnThePhoneWhileTheServerIsStillDown() = runTest {
        server(ServerIs.DOWN)
        val (failed, offered) = scan("41143051603")
        assertEquals(ScanOutcome.Unreachable("41143051603", serverDown = true), failed)
        assertEquals(PackOfferKind.SHEET, offered)

        // "Download": the database with this product arrives (from the mirror; the server is still down).
        Fixtures.seed(core)
        onPhone(PackKind.BRANDED, PackKind.OFF_US)
        val (again, offeredAgain) = scan("41143051603")
        assertTrue(assertIs<ScanOutcome.Found>(again).onPhone)
        assertEquals(PackOfferKind.NONE, offeredAgain)
        assertEquals(1, server.seen.size) // the second lookup sent nothing
    }

    @Test
    fun theSheetComesBackForABarcodeAfterFourteenDaysAndThreeTimesInAll() = runTest {
        server(ServerIs.DOWN)
        val seen = mutableListOf<PackOfferKind>()
        repeat(5) {
            seen += scan("41143051603").second
            seen += scan("41143051603").second // the same day: the line
            clock.advance(15.days)
        }
        val sheet = PackOfferKind.SHEET
        val line = PackOfferKind.LINE
        assertEquals(listOf(sheet, line, sheet, line, sheet, line, line, line, line, line), seen)
    }

    // --- a search by name ------------------------------------------------------------------------------------

    @Test
    fun aSearchWithoutTheDatabasesOnThePhone() = runTest {
        val rows = listOf(
            (ServerIs.ANSWERS to false) to (Server.ANSWERED to PackOfferKind.NONE),
            (ServerIs.ANSWERS to true) to (Server.ANSWERED to PackOfferKind.NONE),
            (ServerIs.DOWN to false) to (Server.UNREACHABLE to PackOfferKind.SHEET),
            (ServerIs.DOWN to true) to (Server.UNREACHABLE to PackOfferKind.LINE),
            (ServerIs.BROKEN to false) to (Server.UNREACHABLE to PackOfferKind.SHEET),
            (ServerIs.BROKEN to true) to (Server.UNREACHABLE to PackOfferKind.LINE),
            (ServerIs.REFUSES to false) to (Server.UNREACHABLE to PackOfferKind.NONE),
            (ServerIs.REFUSES to true) to (Server.UNREACHABLE to PackOfferKind.NONE),
        )
        for ((given, expected) in rows) {
            val (state, before) = given
            val phone = LookupOrderTest()
            if (before) phone.theSheetCameUpBefore()
            phone.server(state)
            val (found, offer) = with(phone) { search("oat bites") }
            val what = "$state, ${if (before) "offered before" else "never offered"}"
            assertEquals(expected.first, found.server, what)
            assertEquals(state == ServerIs.DOWN || state == ServerIs.BROKEN, found.serverDown, what)
            assertEquals(if (state == ServerIs.ANSWERS) listOf("Oat bites") else emptyList(), found.results.map { it.name }, what)
            assertEquals(expected.second, offer, what)
            assertEquals(1, phone.server.seen.size, what)
        }
    }

    @Test
    fun aSearchThatFindsSomethingOnThePhoneGetsTheLineNotTheSheet() = runTest {
        Fixtures.seed(core) // rice and other foods are here, but no database is installed as such
        server(ServerIs.DOWN)
        val (found, offer) = search("rice")
        assertTrue(found.results.isNotEmpty())
        assertTrue(found.serverDown)
        assertEquals(PackOfferKind.LINE, offer)
        assertEquals(PackOfferMemory(), core.packOffers.memory())
    }

    @Test
    fun aSearchWithTheDatabasesOnThePhoneIsNeverFollowedByAnOffer() = runTest {
        onPhone(PackKind.GENERIC, PackKind.BRANDED)
        for (state in ServerIs.entries) {
            server(state)
            val (found, offer) = search("oat bites")
            assertEquals(state == ServerIs.DOWN || state == ServerIs.BROKEN, found.serverDown, state.name)
            assertEquals(PackOfferKind.NONE, offer, state.name)
        }
        assertEquals(PackOfferMemory(), core.packOffers.memory())
    }

    @Test
    fun withTheBasicFoodsOfTheAppOnlyTheOtherDatabaseIsMissing() = runTest {
        onPhone(PackKind.GENERIC) // every new install
        server(ServerIs.DOWN)
        assertEquals(listOf(PackKind.BRANDED), core.packOffers.missing(PackOfferFor.SEARCH))
        assertEquals(PackOfferKind.SHEET, search("oat bites").second)
    }

    @Test
    fun aServerThatNeedsANewerAppIsNotAReasonToOffer() = runTest {
        val old = testCore(clock, server.access(versionCode = 1))
        server.status = """{"minSupportedVersionCode":2,"latestVersionCode":2}"""
        old.appStatus.save(com.nutritrack.shared.net.ApiStatus(2, 2))
        assertTrue(old.appStatus.updateRequired())
        assertEquals(PackOfferKind.NONE, old.packOffers.whenServerDown(PackOfferFor.BARCODE))
        assertEquals(PackOfferKind.NONE, old.packOffers.afterScan(serverDown = false))
    }
}
