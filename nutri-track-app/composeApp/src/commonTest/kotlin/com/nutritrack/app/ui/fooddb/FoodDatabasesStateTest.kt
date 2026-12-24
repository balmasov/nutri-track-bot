package com.nutritrack.app.ui.fooddb

import com.nutritrack.app.ui.addfood.DirectSearch
import com.nutritrack.app.ui.addfood.SearchNotes
import com.nutritrack.app.ui.addfood.resultSupporting
import com.nutritrack.shared.app.FoodMode
import com.nutritrack.shared.direct.DirectLookup
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.OffProduct
import com.nutritrack.shared.food.source.FoodSearchState
import com.nutritrack.shared.net.PackEntry
import com.nutritrack.shared.packs.InstalledPack
import com.nutritrack.shared.packs.PackActivity
import com.nutritrack.shared.packs.PackFailure
import com.nutritrack.shared.packs.PackKind
import com.nutritrack.shared.packs.PackState
import com.nutritrack.shared.packs.PacksState
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/** The rules of More → Food databases: the mode switch, a pack's status and buttons, Wi-Fi only. */
class FoodDatabasesStateTest {
    private val checked = Instant.parse("2026-12-13T09:05:00Z")

    private fun entry(kind: PackKind, version: String = "2026-12-13.1", size: Long = 4_100_000, rows: Map<String, Long> = mapOf("food" to 14_312L)) =
        PackEntry(name = kind.id, version = version, path = "/api/app/v1/packs/${kind.id}/$version.sqlite.gz", size = size,
            sha256 = "00", rowCounts = rows, attribution = if (kind == PackKind.OFF_US) "© Open Food Facts contributors" else "")

    private fun installed(kind: PackKind, version: String = "2026-12-13.1", rows: Map<String, Long> = mapOf("food" to 14_000L)) =
        InstalledPack(kind, version, checked, checked, 4_000_000, rows, "CC0-1.0", "", "", "")

    /** The three packs, each as given or untouched (not installed, nothing known about it). */
    private fun packs(vararg given: PackState, checkedAt: Instant? = checked, checking: Boolean = false, failed: Boolean = false) =
        PacksState(
            PackKind.entries.map { kind -> given.firstOrNull { it.kind == kind } ?: PackState(kind, null, null, kind.wifiOnlyByDefault) },
            checkedAt, checking, failed,
        )

    private fun pack(
        kind: PackKind = PackKind.GENERIC, available: PackEntry? = null, installed: InstalledPack? = null,
        wifiOnly: Boolean = kind.wifiOnlyByDefault, activity: PackActivity = PackActivity.Idle,
    ) = PackState(kind, available, installed, wifiOnly, activity)

    private fun state(mode: FoodMode = FoodMode.ONLINE, packs: PacksState = packs(), server: Boolean = true) =
        FoodDatabasesState.of(mode, server, packs)

    private fun row(pack: PackState, mode: FoodMode = FoodMode.ONLINE, server: Boolean = true, checkedAt: Instant? = checked) =
        state(mode, packs(pack, checkedAt = checkedAt), server).pack(pack.kind)

    // --- the mode switch -------------------------------------------------------------------------------------

    @Test
    fun offlineOnlyAsksForTheBasicFoodsFirstWhenTheyAreNotOnThePhone() {
        val nothing = state()
        assertEquals(ModeSwitch.ASK_BASIC_FIRST, nothing.switchTo(FoodMode.OFFLINE_ONLY))
        // Other packs do not replace the basic one.
        val brandedOnly = state(packs = packs(pack(PackKind.BRANDED, installed = installed(PackKind.BRANDED))))
        assertEquals(ModeSwitch.ASK_BASIC_FIRST, brandedOnly.switchTo(FoodMode.OFFLINE_ONLY))
        // A download that has not finished is not a database yet.
        val downloading = state(packs = packs(pack(available = entry(PackKind.GENERIC), activity = PackActivity.Downloading(10, 100))))
        assertEquals(ModeSwitch.ASK_BASIC_FIRST, downloading.switchTo(FoodMode.OFFLINE_ONLY))
    }

    @Test
    fun withTheBasicFoodsOnThePhoneOfflineOnlyIsOneTap() {
        val ready = state(packs = packs(pack(installed = installed(PackKind.GENERIC))))
        assertEquals(ModeSwitch.APPLY, ready.switchTo(FoodMode.OFFLINE_ONLY))
        // Also while an update of it is offered or runs: the installed version is still there.
        val update = state(packs = packs(pack(available = entry(PackKind.GENERIC, "2026-12-20.1"), installed = installed(PackKind.GENERIC))))
        assertEquals(ModeSwitch.APPLY, update.switchTo(FoodMode.OFFLINE_ONLY))
    }

    @Test
    fun goingBackOnlineNeedsNothingAndTheSameModeDoesNothing() {
        assertEquals(ModeSwitch.APPLY, state(FoodMode.OFFLINE_ONLY).switchTo(FoodMode.ONLINE))
        assertEquals(ModeSwitch.NONE, state(FoodMode.ONLINE).switchTo(FoodMode.ONLINE))
        assertEquals(ModeSwitch.NONE, state(FoodMode.OFFLINE_ONLY).switchTo(FoodMode.OFFLINE_ONLY))
    }

    @Test
    fun aBuildWithoutAServerHasNoModeToSwitchAndNothingToDownload() {
        val alone = state(server = false, packs = packs(pack(available = entry(PackKind.GENERIC))))
        assertEquals(ModeSwitch.NONE, alone.switchTo(FoodMode.OFFLINE_ONLY))
        assertEquals(ModeSwitch.NONE, alone.switchTo(FoodMode.ONLINE))
        assertFalse(alone.online)
        assertFalse(alone.canCheck)
        assertTrue(alone.packs.all { it.actions.isEmpty() })
    }

    @Test
    fun theServerIsLookedAtOnlyInOnlineModeAndNotTwiceAtOnce() {
        assertTrue(state().canCheck)
        assertFalse(state(packs = packs(checking = true)).canCheck)
        assertFalse(state(FoodMode.OFFLINE_ONLY).canCheck)
        assertTrue(state(packs = packs(failed = true)).checkFailed)
        assertEquals(checked, state().checkedAt)
    }

    // --- status ----------------------------------------------------------------------------------------------

    @Test
    fun aPackIsNotInstalledInstalledOrHasAnUpdate() {
        assertEquals(PackStatus.NotInstalled("2026-12-13.1"), row(pack(available = entry(PackKind.GENERIC))).status)
        assertEquals(PackStatus.Installed("2026-12-13.1"), row(pack(available = entry(PackKind.GENERIC), installed = installed(PackKind.GENERIC))).status)
        assertEquals(
            PackStatus.UpdateAvailable("2026-12-20.1"),
            row(pack(available = entry(PackKind.GENERIC, "2026-12-20.1"), installed = installed(PackKind.GENERIC))).status,
        )
        // An older manifest is not an update.
        assertEquals(
            PackStatus.Installed("2026-12-13.1"),
            row(pack(available = entry(PackKind.GENERIC, "2026-12-06.1"), installed = installed(PackKind.GENERIC))).status,
        )
        // Installed, and the server stopped offering it: still installed.
        assertEquals(PackStatus.Installed("2026-12-13.1"), row(pack(installed = installed(PackKind.GENERIC))).status)
    }

    @Test
    fun aPackTheServerDoesNotOfferIsSaidSoOnlyAfterTheServerWasAsked() {
        assertEquals(PackStatus.NotPublished, row(pack()).status)
        assertEquals(emptyList(), row(pack()).actions)
        // Before the first look at the server the pack can still be asked for: the install fetches the manifest.
        val unknown = row(pack(), checkedAt = null)
        assertEquals(PackStatus.NotInstalled(null), unknown.status)
        assertEquals(listOf(PackAction.DOWNLOAD), unknown.actions)
    }

    @Test
    fun whatIsBeingDoneToAPackComesBeforeWhatItIs() {
        val available = entry(PackKind.GENERIC)
        val here = installed(PackKind.GENERIC)
        assertEquals(PackStatus.Waiting(forWifi = true), row(pack(available = available, activity = PackActivity.Waiting(true))).status)
        assertEquals(PackStatus.Waiting(forWifi = false), row(pack(available = available, activity = PackActivity.Waiting(false))).status)
        assertEquals(PackStatus.Downloading(42), row(pack(available = available, installed = here, activity = PackActivity.Downloading(420, 1000))).status)
        assertEquals(PackStatus.Downloading(null), row(pack(available = available, activity = PackActivity.Downloading(0, 0))).status)
        assertEquals(PackStatus.Verifying, row(pack(available = available, activity = PackActivity.Verifying)).status)
        assertEquals(PackStatus.Installing(50), row(pack(available = available, activity = PackActivity.Installing(7, 14))).status)
        assertEquals(PackStatus.Installing(null), row(pack(available = available, activity = PackActivity.Installing(7, 0))).status)
        assertEquals(PackStatus.Removing, row(pack(installed = here, activity = PackActivity.Removing)).status)
        assertEquals(PackStatus.Failed(PackFailure.DAMAGED), row(pack(installed = here, activity = PackActivity.Failed(PackFailure.DAMAGED))).status)
    }

    @Test
    fun percentIsWholeStaysWithinBoundsAndIsUnknownWithoutATotal() {
        assertEquals(0, FoodDatabasesState.percent(0, 1000))
        assertEquals(99, FoodDatabasesState.percent(999, 1000)) // never "100 %" before the last byte
        assertEquals(100, FoodDatabasesState.percent(1000, 1000))
        assertEquals(100, FoodDatabasesState.percent(1200, 1000))
        assertEquals(40, FoodDatabasesState.percent(60_000_000_000, 150_000_000_000)) // no overflow on large files
        assertNull(FoodDatabasesState.percent(10, 0))
        assertNull(FoodDatabasesState.percent(10, -1))
    }

    @Test
    fun theProgressBarFollowsThePercent() {
        assertEquals(0.42f, row(pack(available = entry(PackKind.GENERIC), activity = PackActivity.Downloading(42, 100))).progress)
        assertNull(row(pack(available = entry(PackKind.GENERIC), activity = PackActivity.Downloading(0, 0))).progress)
        assertNull(row(pack(installed = installed(PackKind.GENERIC))).progress)
        assertTrue(PackStatus.Downloading(null).busy)
        assertTrue(PackStatus.Waiting(true).busy)
        assertTrue(PackStatus.Removing.busy)
        assertFalse(PackStatus.Failed(PackFailure.STORAGE).busy)
        assertFalse(PackStatus.Installed("x").busy)
    }

    // --- buttons ---------------------------------------------------------------------------------------------

    @Test
    fun theButtonsOfAPackInOnlineMode() {
        val available = entry(PackKind.GENERIC)
        val newer = entry(PackKind.GENERIC, "2026-12-20.1")
        val here = installed(PackKind.GENERIC)
        assertEquals(listOf(PackAction.DOWNLOAD), row(pack(available = available)).actions)
        assertEquals(listOf(PackAction.DELETE), row(pack(available = available, installed = here)).actions)
        assertEquals(listOf(PackAction.UPDATE, PackAction.DELETE), row(pack(available = newer, installed = here)).actions)
        for (busy in listOf(PackActivity.Waiting(true), PackActivity.Downloading(1, 2), PackActivity.Verifying, PackActivity.Installing(1, 2))) {
            assertEquals(listOf(PackAction.CANCEL), row(pack(available = available, activity = busy)).actions, busy.toString())
        }
        assertEquals(emptyList(), row(pack(installed = here, activity = PackActivity.Removing)).actions)
    }

    @Test
    fun afterAFailureTryingAgainIsOfferedOnlyWhereItCanHelp() {
        val available = entry(PackKind.GENERIC)
        fun failed(reason: PackFailure, installed: InstalledPack? = null) =
            row(pack(available = available, installed = installed, activity = PackActivity.Failed(reason))).actions
        assertEquals(listOf(PackAction.RETRY), failed(PackFailure.UNREACHABLE))
        assertEquals(listOf(PackAction.RETRY), failed(PackFailure.DAMAGED))
        assertEquals(listOf(PackAction.RETRY), failed(PackFailure.NO_SPACE))
        assertEquals(listOf(PackAction.RETRY), failed(PackFailure.STORAGE))
        assertEquals(listOf(PackAction.RETRY), failed(PackFailure.NOT_SAVED))
        assertEquals(emptyList(), failed(PackFailure.NEEDS_NEWER_APP)) // the same pack would fail the same way
        assertEquals(emptyList(), failed(PackFailure.NOT_PUBLISHED))
        // A failed update leaves the installed version, which can still be deleted.
        assertEquals(listOf(PackAction.RETRY, PackAction.DELETE), failed(PackFailure.UNREACHABLE, installed(PackKind.GENERIC)))

        // Offline only: the basic foods that came inside the app need no network, so when this phone was the
        // reason (room, a write, the database) they can be tried again. Nothing else can.
        fun offline(kind: PackKind, reason: PackFailure, installed: InstalledPack? = null) =
            row(pack(kind, entry(kind), installed, activity = PackActivity.Failed(reason)), FoodMode.OFFLINE_ONLY).actions
        assertEquals(listOf(PackAction.RETRY), offline(PackKind.GENERIC, PackFailure.NO_SPACE))
        assertEquals(listOf(PackAction.RETRY), offline(PackKind.GENERIC, PackFailure.STORAGE))
        assertEquals(listOf(PackAction.RETRY), offline(PackKind.GENERIC, PackFailure.NOT_SAVED))
        assertEquals(emptyList(), offline(PackKind.GENERIC, PackFailure.UNREACHABLE))
        assertEquals(emptyList(), offline(PackKind.GENERIC, PackFailure.DAMAGED))
        assertEquals(emptyList(), offline(PackKind.BRANDED, PackFailure.NO_SPACE))
        assertEquals(listOf(PackAction.DELETE), offline(PackKind.GENERIC, PackFailure.NO_SPACE, installed(PackKind.GENERIC)))
        assertEquals(listOf(PackAction.DELETE), failed(PackFailure.NEEDS_NEWER_APP, installed(PackKind.GENERIC)))
    }

    @Test
    fun inOfflineOnlyModeNothingCanBeDownloadedButPacksCanBeDeleted() {
        val available = entry(PackKind.GENERIC)
        val newer = entry(PackKind.GENERIC, "2026-12-20.1")
        val here = installed(PackKind.GENERIC)
        val offline = FoodMode.OFFLINE_ONLY
        assertEquals(emptyList(), row(pack(available = available), offline).actions)
        assertEquals(listOf(PackAction.DELETE), row(pack(available = available, installed = here), offline).actions)
        // The update is still shown as available, it just cannot be started.
        val update = row(pack(available = newer, installed = here), offline)
        assertEquals(PackStatus.UpdateAvailable("2026-12-20.1"), update.status)
        assertEquals(listOf(PackAction.DELETE), update.actions)
        assertEquals(listOf(PackAction.DELETE), row(pack(available = available, installed = here, activity = PackActivity.Failed(PackFailure.UNREACHABLE)), offline).actions)
        assertEquals(emptyList(), row(pack(available = available, activity = PackActivity.Failed(PackFailure.UNREACHABLE)), offline).actions)
    }

    // --- Wi-Fi only, sizes, counts ---------------------------------------------------------------------------

    @Test
    fun wifiOnlyIsOnForTheLargePacksUntilTheUserChangesIt() {
        val defaults = state()
        assertEquals(listOf(false, true, true), defaults.packs.map { it.wifiOnly })
        val changed = state(packs = packs(pack(PackKind.GENERIC, wifiOnly = true), pack(PackKind.BRANDED, wifiOnly = false)))
        assertEquals(listOf(true, false, true), changed.packs.map { it.wifiOnly })
    }

    @Test
    fun aDownloadThatWaitsOrRunsIsQueuedAgainWhenWifiOnlyChanges() {
        fun requeue(activity: PackActivity) = FoodDatabasesState.requeueOnWifiOnly(activity)
        assertTrue(requeue(PackActivity.Waiting(forWifi = true)))
        assertTrue(requeue(PackActivity.Waiting(forWifi = false)))
        // It runs on mobile data and the user turns "Wi-Fi only" on: it must stop there and wait for Wi-Fi.
        assertTrue(requeue(PackActivity.Downloading(1, 2)))
        // The file is here: checking and importing use no network, so they are left alone.
        assertFalse(requeue(PackActivity.Verifying))
        assertFalse(requeue(PackActivity.Installing(10, 20)))
        assertFalse(requeue(PackActivity.Removing))
        assertFalse(requeue(PackActivity.Idle))
        assertFalse(requeue(PackActivity.Failed(PackFailure.UNREACHABLE)))
    }

    @Test
    fun sizeAndCountComeFromTheServerOrFromWhatIsInstalled() {
        val generic = row(pack(available = entry(PackKind.GENERIC, size = 4_100_000, rows = mapOf("food" to 14_312L, "food_portion" to 41_877L))))
        assertEquals(4_100_000, generic.sizeBytes)
        assertEquals(14_312, generic.items) // foods, not portions
        val off = row(pack(PackKind.OFF_US, available = entry(PackKind.OFF_US, rows = mapOf("off_product" to 812_450L))))
        assertEquals(812_450, off.items)
        assertEquals("© Open Food Facts contributors", off.attribution)
        // Not offered any more: what was installed.
        val kept = row(pack(installed = installed(PackKind.GENERIC)))
        assertEquals(4_000_000, kept.sizeBytes)
        assertEquals(14_000, kept.items)
        assertNull(kept.attribution) // an empty attribution is no line
        // Nothing known: nothing shown, never 0.
        val unknown = row(pack(), checkedAt = null)
        assertNull(unknown.sizeBytes)
        assertNull(unknown.items)
        assertEquals(1, state(packs = packs(pack(installed = installed(PackKind.GENERIC)))).installedCount)
        assertEquals(0, state().installedCount)
    }

    @Test
    fun sizesAreShownInTheUnitThatFits() {
        assertEquals(PackSize(1.0, PackSize.SizeUnit.KB, 0), PackSize.of(300))
        assertEquals(PackSize(850.0, PackSize.SizeUnit.KB, 0), PackSize.of(850_000))
        assertEquals(PackSize(4.1, PackSize.SizeUnit.MB, 1), PackSize.of(4_100_000))
        assertEquals(PackSize(148.0, PackSize.SizeUnit.MB, 0), PackSize.of(148_000_000))
        assertEquals(PackSize(1.4, PackSize.SizeUnit.GB, 1), PackSize.of(1_400_000_000))
    }

    @Test
    fun aVersionIsShownAsItsDate() {
        assertEquals(LocalDate(2026, 12, 13), FoodDatabasesState.versionDate("2026-12-13.1"))
        assertEquals(LocalDate(2026, 12, 13), FoodDatabasesState.versionDate("2026-12-13.12"))
        assertNull(FoodDatabasesState.versionDate("build-7"))
        assertNull(FoodDatabasesState.versionDate(""))
    }

    // --- Add food: the notes around the search results ----------------------------------------------------------

    @Test
    fun theSearchSaysOfflineQuietlyAndNothingFoundOnlyWhenNoAnswerIsOnTheWay() {
        fun notes(server: FoodSearchState.Server) = SearchNotes.of(FoodSearchState("rice", emptyList(), server))
        // The server is still asked: not "Nothing found" yet.
        assertEquals(SearchNotes(offline = false, searchingServer = true, nothingFound = false), notes(FoodSearchState.Server.LOADING))
        assertEquals(SearchNotes(offline = false, searchingServer = false, nothingFound = true), notes(FoodSearchState.Server.ANSWERED))
        assertEquals(SearchNotes(offline = true, searchingServer = false, nothingFound = true), notes(FoodSearchState.Server.UNREACHABLE))
        // The server needs a newer app: said as that, not as a missing connection.
        assertEquals(
            SearchNotes(offline = false, searchingServer = false, nothingFound = true, updateRequired = true),
            notes(FoodSearchState.Server.UPDATE_REQUIRED),
        )
        // Offline-only mode: no line about the server at all.
        assertEquals(SearchNotes(offline = false, searchingServer = false, nothingFound = true), notes(FoodSearchState.Server.NOT_ASKED))
    }

    @Test
    fun whileOpenFoodFactsIsAskedNothingFoundIsNotSaidAndItsFailureIsTheEndOfTheRoad() {
        val down = FoodSearchState("rice", emptyList(), FoodSearchState.Server.UNREACHABLE, serverDown = true)
        fun notes(direct: DirectSearch?, state: FoodSearchState = down) = SearchNotes.of(state, direct)
        val product = OffProduct("3017620422003", "Rice cakes", null, Nutrients(380.0, 8.0, 3.0, 80.0), null, null, null, null, "api", null)

        // Not asked (the switch is off, or the sheet is up): as before.
        assertEquals(SearchNotes(offline = true, searchingServer = false, nothingFound = true), notes(null))
        assertEquals(
            SearchNotes(offline = true, searchingServer = false, nothingFound = false, searchingDirect = true),
            notes(DirectSearch("rice", DirectSearch.State.LOADING)),
        )
        assertEquals(
            SearchNotes(offline = true, searchingServer = false, nothingFound = false),
            notes(DirectSearch("rice", DirectSearch.State.DONE, listOf(product))),
        )
        // Open Food Facts knows nothing either: nothing found.
        assertEquals(SearchNotes(offline = true, searchingServer = false, nothingFound = true), notes(DirectSearch("rice", DirectSearch.State.DONE)))
        assertEquals(
            SearchNotes(offline = true, searchingServer = false, nothingFound = true, directFailed = true),
            notes(DirectSearch("rice", DirectSearch.State.FAILED)),
        )
        // An answer for an older text, or left over after our server came back, is not this search's.
        assertEquals(SearchNotes(offline = true, searchingServer = false, nothingFound = true), notes(DirectSearch("ric", DirectSearch.State.DONE, listOf(product))))
        assertEquals(
            SearchNotes(offline = false, searchingServer = false, nothingFound = true),
            notes(DirectSearch("rice", DirectSearch.State.FAILED), FoodSearchState("rice", emptyList(), FoodSearchState.Server.ANSWERED)),
        )
    }

    @Test
    fun theAnswerOfADirectSearchBecomesTheStateOfTheScreen() {
        val product = OffProduct("3017620422003", "Rice cakes", null, Nutrients(380.0, 8.0, 3.0, 80.0), null, null, null, null, "api", null)
        assertEquals(DirectSearch("rice", DirectSearch.State.DONE, listOf(product)), DirectSearch.of("rice", DirectLookup.Search.Results(listOf(product))))
        assertEquals(DirectSearch("rice", DirectSearch.State.FAILED, tooOften = true), DirectSearch.of("rice", DirectLookup.Search.Failed(tooOften = true)))
        assertNull(DirectSearch.of("rice", DirectLookup.Search.NotAllowed))
    }

    @Test
    fun aResultFromTheServerSaysSoOnItsSecondLine() {
        assertEquals("Raw · Online", resultSupporting("Raw", "Online"))
        assertEquals("Online", resultSupporting(null, "Online"))
        assertEquals("Raw", resultSupporting("Raw", null))
        assertNull(resultSupporting(null, null))
    }
}
