package com.nutritrack.shared.packs

import com.nutritrack.shared.app.FoodMode
import com.nutritrack.shared.barcode.ScanOutcome
import com.nutritrack.shared.direct.DirectLookup
import com.nutritrack.shared.direct.LookupFallback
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
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds

/**
 * The order of a lookup (S5-02): the phone, then our server in online mode, and when the server is not there and the
 * databases that could have answered are not on the phone, the offer to download them; after "Not now" in it, or
 * when there is nothing to offer, Open Food Facts asked by the phone itself. Every combination of: the databases on
 * the phone or not, what the server does, the mode, whether the sheet came up before, what the user does in it, and
 * the Privacy switch for direct lookups.
 *
 * "Not found" is a real answer and never leads to an offer or to Open Food Facts; neither does a server that
 * refuses (too many requests).
 */
class LookupOrderTest {
    private enum class ServerIs { ANSWERS, DOWN, BROKEN, REFUSES }

    private val clock = MutableClock()
    private val server = FakeServer().apply {
        barcodes["0041143051603"] = ApiExamples.BARCODE_FDC
        search["oat bites"] = FakeServer.searchAnswer(FakeServer.food(900, "Oat bites", 400.0, source = "fdc_branded", brand = "Test"))
        // What Open Food Facts knows: the product of the barcode below, and one for the search text.
        off.products["0041143051603"] = FakeServer.offProduct("0041143051603", "Golden raisins", 300.0, protein = 3.0, fat = 0.5, carbs = 79.0)
        off.search["oat bites"] = listOf(FakeServer.offProduct("3017620422003", "Oat bites, Europe", 410.0))
    }
    private val core = testCore(clock, server.access(withDirect = true))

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

    /** What the user does in the sheet when it comes up. */
    private enum class InSheet(val end: PackOfferEnd) {
        /** "Download", and waits until the databases are on the phone. */
        DOWNLOADS(PackOfferEnd.DOWNLOADED),
        NOT_NOW(PackOfferEnd.NOT_NOW),

        /** "Download", but it waits for Wi-Fi. */
        CANNOT_START(PackOfferEnd.CANNOT_START),

        /** "Download", then closes the sheet while it runs. */
        LEAVES(PackOfferEnd.HIDDEN),
    }

    /** One lookup from the scan to its end, as the scanner runs it: what was asked, in order, and what is shown. */
    private data class Road(val steps: List<String>, val outcome: ScanOutcome)

    /**
     * What the scanner does with a barcode: the lookup (the phone, our server), then what `LookupFallback` says: the
     * sheet and what the user does in it, the same lookup again after a download, Open Food Facts.
     *
     * @param arrives what "Download" brings to the phone
     */
    private suspend fun scanToTheEnd(gtin: String, inSheet: InSheet, arrives: () -> Unit = {}): Road {
        val steps = mutableListOf<String>()
        fun asked(before: Int, off: Int) {
            if (server.seen.size > before) steps += "server"
            if (server.off.seen.size > off) steps += "open food facts"
        }
        var before = server.seen.size
        var outcome = core.scanLookup.scanned(gtin)
        asked(before, server.off.seen.size)
        var down = (outcome as? ScanOutcome.Unreachable)?.serverDown == true
        var next = core.lookupFallback.afterScan(down)
        var step = when {
            next.direct -> LookupFallback.Step.DIRECT
            next.offer == PackOfferKind.SHEET -> {
                steps += "sheet"
                if (inSheet == InSheet.DOWNLOADS) arrives()
                core.lookupFallback.afterOffer(inSheet.end, down)
            }
            else -> LookupFallback.Step.STOP
        }
        // Only a lookup that ended without an answer is made again (the scanner's "couldn't reach the server").
        if (step == LookupFallback.Step.AGAIN && outcome is ScanOutcome.Unreachable) {
            steps += "again"
            before = server.seen.size
            outcome = core.scanLookup.scanned(gtin)
            asked(before, server.off.seen.size)
            down = (outcome as? ScanOutcome.Unreachable)?.serverDown == true
            next = core.lookupFallback.afterScan(down)
            assertTrue(next.offer != PackOfferKind.SHEET, "the sheet does not come up twice for one lookup")
            step = if (next.direct) LookupFallback.Step.DIRECT else LookupFallback.Step.STOP
        }
        if (step == LookupFallback.Step.DIRECT) {
            val off = server.off.seen.size
            outcome = core.scanLookup.direct(gtin)
            asked(server.seen.size, off)
        }
        return Road(steps, outcome)
    }

    // --- the whole road of a barcode: the phone → our server → the offer → Open Food Facts --------------------

    @Test
    fun aBarcodeGoesOnToOpenFoodFactsOnlyWhenOurServerIsNotThereAndTheDatabasesWereNotTaken() = runTest {
        val known = "41143051603" // our server and Open Food Facts know it
        val unknown = "4006381333931" // nobody does
        for (packs in listOf(false, true)) for (state in ServerIs.entries) for (inSheet in InSheet.entries) {
            for (before in listOf(false, true)) for (switch in listOf(true, false)) for (gtin in listOf(known, unknown)) {
                val phone = LookupOrderTest()
                if (before) phone.theSheetCameUpBefore()
                if (packs) phone.onPhone(PackKind.BRANDED, PackKind.OFF_US) // the product is in neither
                phone.core.appState.setDirectLookup(switch)
                phone.server(state)
                val road = phone.scanToTheEnd(gtin, inSheet) { phone.onPhone(PackKind.BRANDED, PackKind.OFF_US) }
                val what = "packs=$packs server=$state sheet=$inSheet offeredBefore=$before direct=$switch ${if (gtin == known) "known" else "unknown"}"

                val down = state == ServerIs.DOWN || state == ServerIs.BROKEN
                // The sheet: only without the databases, and only when it has not just been up. With our server
                // answering (also with a refusal) it is the offer of the first scan.
                val sheet = !packs && !before
                // Open Food Facts: only when our server is not there, the switch is on, and the lookup did not end in
                // the sheet (closed while the download runs).
                val direct = down && switch && !(sheet && inSheet == InSheet.LEAVES)
                val expectedSteps = buildList {
                    add("server")
                    if (sheet) add("sheet")
                    // The databases arrived, and a lookup that had no answer is made again: the product is not in
                    // them, so our server is asked once more.
                    if (sheet && inSheet == InSheet.DOWNLOADS && state != ServerIs.ANSWERS) {
                        add("again")
                        add("server")
                    }
                    if (direct) add("open food facts")
                }
                assertEquals(expectedSteps, road.steps, what)
                when {
                    state == ServerIs.ANSWERS && gtin == known -> assertFalse(assertIs<ScanOutcome.Found>(road.outcome, what).product.direct, what)
                    state == ServerIs.ANSWERS -> assertEquals(ScanOutcome.NotFound(gtin), road.outcome, what)
                    state == ServerIs.REFUSES -> assertEquals(ScanOutcome.Unreachable(gtin, serverDown = false), road.outcome, what)
                    !direct -> assertEquals(ScanOutcome.Unreachable(gtin, serverDown = true), road.outcome, what)
                    gtin == known -> {
                        val found = assertIs<ScanOutcome.Found>(road.outcome, what)
                        assertTrue(found.product.direct, what)
                        assertFalse(found.onPhone, what)
                    }
                    else -> assertEquals(ScanOutcome.NotFound(gtin), road.outcome, what)
                }
                // "Not found" from our server is an answer: nothing was asked of Open Food Facts.
                if (!down) assertEquals(emptyList(), phone.server.off.seen, what)
            }
        }
    }

    @Test
    fun aBarcodeTheDownloadBroughtIsFoundOnThePhoneAndOpenFoodFactsIsNotAsked() = runTest {
        server(ServerIs.DOWN)
        val road = scanToTheEnd("41143051603", InSheet.DOWNLOADS) {
            Fixtures.seed(core)
            onPhone(PackKind.BRANDED, PackKind.OFF_US)
        }
        assertEquals(listOf("server", "sheet", "again"), road.steps)
        val found = assertIs<ScanOutcome.Found>(road.outcome)
        assertTrue(found.onPhone)
        assertFalse(found.product.direct)
        assertEquals(emptyList(), server.off.seen)
    }

    @Test
    fun whenOpenFoodFactsCannotBeReachedEitherTheScannerShowsItsFinalState() = runTest {
        server(ServerIs.DOWN)
        server.off.down = true
        val road = scanToTheEnd("41143051603", InSheet.NOT_NOW)
        assertEquals(listOf("server", "sheet", "open food facts"), road.steps)
        assertEquals(ScanOutcome.DirectFailed("41143051603"), road.outcome)

        // "Try again" is the whole road again; the sheet has been up, so it goes straight on.
        server.off.down = false
        val again = scanToTheEnd("41143051603", InSheet.NOT_NOW)
        assertEquals(listOf("server", "open food facts"), again.steps)
        assertTrue(assertIs<ScanOutcome.Found>(again.outcome).product.direct)

        // And from then on the product is on the phone: nothing is asked at all.
        val third = scanToTheEnd("41143051603", InSheet.NOT_NOW)
        assertEquals(emptyList(), third.steps)
        assertTrue(assertIs<ScanOutcome.Found>(third.outcome).onPhone)
    }

    @Test
    fun inOfflineOnlyModeTheRoadEndsOnThePhone() = runTest {
        core.appState.setFoodMode(FoodMode.OFFLINE_ONLY)
        for (state in ServerIs.entries) for (switch in listOf(true, false)) {
            core.appState.setDirectLookup(switch)
            server(state)
            val road = scanToTheEnd("41143051603", InSheet.NOT_NOW)
            assertEquals(emptyList(), road.steps)
            assertEquals(ScanOutcome.OfflineOnly("41143051603"), road.outcome)
            assertEquals(LookupFallback.Step.STOP, core.lookupFallback.afterSearch(deadEnd = true))
            assertEquals(LookupFallback.Step.STOP, core.lookupFallback.afterOffer(PackOfferEnd.NOT_NOW, serverDown = true))
            assertEquals(DirectLookup.Search.NotAllowed, core.directLookup.search("oat bites"))
        }
        assertEquals(emptyList(), server.seen)
        assertEquals(emptyList(), server.off.seen)
    }

    @Test
    fun theOfferOfTheFirstScanNeverLeadsToOpenFoodFacts() = runTest {
        // Our server answered: the sheet that follows is only the offer, whatever the user does in it.
        for (inSheet in InSheet.entries) {
            val phone = LookupOrderTest()
            val road = phone.scanToTheEnd("4006381333931", inSheet) { phone.onPhone(PackKind.BRANDED) }
            assertEquals(listOf("server", "sheet"), road.steps, inSheet.name)
            assertEquals(ScanOutcome.NotFound("4006381333931"), road.outcome, inSheet.name)
            assertEquals(emptyList(), phone.server.off.seen, inSheet.name)
        }
    }

    // --- the whole road of a search by name --------------------------------------------------------------------

    /** What the search screen does after the last state of a query: the sheet, Open Food Facts, or nothing. */
    private suspend fun TestScope.searchToTheEnd(text: String, inSheet: InSheet): Pair<List<String>, List<String>> {
        val steps = mutableListOf<String>()
        val coordinator = FoodSearchCoordinator(
            core.localFoods, core.remoteFoods, { core.appState.get().offlineOnly }, core.serverFoods::onDevice,
            250.milliseconds, StandardTestDispatcher(testScheduler),
        )
        val before = server.seen.size
        val state = coordinator.search(text, "en", 40).toList().last()
        if (server.seen.size > before) steps += "server"
        val names = state.results.map { it.name }.toMutableList()
        if (!state.serverDown) return steps to names
        var step = core.lookupFallback.afterSearch(deadEnd = state.results.isEmpty())
        if (step == LookupFallback.Step.OFFER) {
            steps += "sheet"
            step = core.lookupFallback.afterOffer(inSheet.end, serverDown = true)
        }
        if (step == LookupFallback.Step.DIRECT) {
            val off = server.off.seen.size
            val answer = core.directLookup.search(text)
            if (server.off.seen.size > off) steps += "open food facts"
            names += (answer as? DirectLookup.Search.Results)?.products.orEmpty().mapNotNull { it.productName }
        }
        return steps to names
    }

    @Test
    fun aSearchGoesOnToOpenFoodFactsOnlyWhenOurServerIsNotThere() = runTest {
        for (packs in listOf(false, true)) for (state in ServerIs.entries) for (inSheet in listOf(InSheet.NOT_NOW, InSheet.CANNOT_START, InSheet.LEAVES)) {
            for (before in listOf(false, true)) for (switch in listOf(true, false)) {
                val phone = LookupOrderTest()
                if (before) phone.theSheetCameUpBefore()
                if (packs) phone.onPhone(PackKind.GENERIC, PackKind.BRANDED)
                phone.core.appState.setDirectLookup(switch)
                phone.server(state)
                val (steps, names) = with(phone) { searchToTheEnd("oat bites", inSheet) }
                val what = "packs=$packs server=$state sheet=$inSheet offeredBefore=$before direct=$switch"

                val down = state == ServerIs.DOWN || state == ServerIs.BROKEN
                val sheet = down && !packs && !before
                val direct = down && switch && !(sheet && inSheet == InSheet.LEAVES)
                assertEquals(listOfNotNull("server", "sheet".takeIf { sheet }, "open food facts".takeIf { direct }), steps, what)
                assertEquals(
                    when {
                        state == ServerIs.ANSWERS -> listOf("Oat bites")
                        direct -> listOf("Oat bites, Europe")
                        else -> emptyList()
                    },
                    names, what,
                )
            }
        }
    }

    @Test
    fun aSearchWithFoodsOnThePhoneAddsThoseOfOpenFoodFactsWithoutASheet() = runTest {
        Fixtures.seed(core) // rice is on the phone
        server(ServerIs.DOWN)
        server.off.search["rice"] = listOf(FakeServer.offProduct("3017620422003", "Rice cakes", 380.0))
        val (steps, names) = searchToTheEnd("rice", InSheet.NOT_NOW)
        assertEquals(listOf("server", "open food facts"), steps)
        assertEquals("Rice cakes", names.last())
        assertTrue(names.size > 1, "the foods of the phone stay, the others are added")
        assertEquals(PackOfferMemory(), core.packOffers.memory(), "no sheet came up")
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
