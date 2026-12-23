package com.nutritrack.app.ui.fooddb

import com.nutritrack.shared.net.PackEntry
import com.nutritrack.shared.packs.InstalledPack
import com.nutritrack.shared.packs.PackActivity
import com.nutritrack.shared.packs.PackFailure
import com.nutritrack.shared.packs.PackKind
import com.nutritrack.shared.packs.PackOffers
import com.nutritrack.shared.packs.PackState
import com.nutritrack.shared.packs.PacksState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

/** The sheet that offers the databases (S5-02): what it lists, the sizes it shows, and when a download counts as stuck. */
class PackOfferStateTest {
    private val checked = Instant.parse("2026-12-13T09:05:00Z")

    private fun entry(kind: PackKind, size: Long) =
        PackEntry(name = kind.id, version = "2026-12-13.1", path = "", size = size, sha256 = "00", rowCounts = emptyMap(), attribution = "")

    private fun installed(kind: PackKind) = InstalledPack(kind, "2026-12-13.1", checked, checked, 4_000_000, emptyMap(), "CC0-1.0", "", "", "")

    private fun packs(vararg given: PackState, checkedAt: Instant? = checked) = PacksState(
        PackKind.entries.map { kind -> given.firstOrNull { it.kind == kind } ?: PackState(kind, null, null, kind.wifiOnlyByDefault) },
        checkedAt,
    )

    private fun pack(kind: PackKind, available: PackEntry? = null, installed: InstalledPack? = null, activity: PackActivity = PackActivity.Idle) =
        PackState(kind, available, installed, kind.wifiOnlyByDefault, activity)

    @Test
    fun aPhoneThatNeverSawAPackListIsOfferedEveryDatabaseItDoesNotHaveWithAboutSizes() {
        val state = packs(pack(PackKind.GENERIC, installed = installed(PackKind.GENERIC)), checkedAt = null)
        val offered = PackOffer.offered(state)
        assertEquals(listOf(PackKind.BRANDED, PackKind.OFF_US), offered)
        val rows = PackOffer.rows(state, offered)
        assertEquals(listOf(true, true), rows.map { it.approximate })
        assertEquals(PackOffers.APPROXIMATE_SIZE.getValue(PackKind.BRANDED), rows[0].sizeBytes)
        assertEquals(PackOffers.APPROXIMATE_SIZE.getValue(PackKind.OFF_US), rows[1].sizeBytes)
    }

    @Test
    fun withAPackListTheSizesAreItsOwnAndAPackItDoesNotHaveIsLeftOut() {
        val state = packs(
            pack(PackKind.GENERIC, available = entry(PackKind.GENERIC, 2_198_186)),
            pack(PackKind.BRANDED, available = entry(PackKind.BRANDED, 61_415_089)),
            // The server of this phone publishes no Open Food Facts pack.
        )
        val offered = PackOffer.offered(state)
        assertEquals(listOf(PackKind.GENERIC, PackKind.BRANDED), offered)
        val rows = PackOffer.rows(state, offered)
        assertEquals(listOf(2_198_186L, 61_415_089L), rows.map { it.sizeBytes })
        assertEquals(listOf(false, false), rows.map { it.approximate })
    }

    @Test
    fun nothingIsListedWhenEverythingIsOnThePhone() {
        val state = packs(*PackKind.entries.map { pack(it, installed = installed(it)) }.toTypedArray())
        assertEquals(emptyList(), PackOffer.offered(state))
    }

    @Test
    fun nothingIsTickedBeforehandAndTheRowsCarryWhatTheDownloadDoes() {
        val state = packs(
            pack(PackKind.BRANDED, entry(PackKind.BRANDED, 61_000_000), activity = PackActivity.Downloading(30_500_000, 61_000_000)),
            pack(PackKind.OFF_US, entry(PackKind.OFF_US, 34_000_000), activity = PackActivity.Waiting(forWifi = true)),
        )
        val rows = PackOffer.rows(state, listOf(PackKind.BRANDED, PackKind.OFF_US))
        assertEquals(PackStatus.Downloading(50), rows[0].status)
        assertEquals(0.5f, rows[0].progress)
        assertEquals(PackStatus.Waiting(forWifi = true), rows[1].status)
    }

    @Test
    fun theDownloadsAreDoneWhenEveryChosenDatabaseIsOnThePhone() {
        val chosen = setOf(PackKind.BRANDED, PackKind.OFF_US)
        val one = packs(
            pack(PackKind.BRANDED, installed = installed(PackKind.BRANDED)),
            pack(PackKind.OFF_US, activity = PackActivity.Installing(10, 100)),
        )
        assertEquals(PackOfferProgress.RUNNING, PackOffer.progress(one, chosen, waited = true))
        val both = packs(pack(PackKind.BRANDED, installed = installed(PackKind.BRANDED)), pack(PackKind.OFF_US, installed = installed(PackKind.OFF_US)))
        assertEquals(PackOfferProgress.DONE, PackOffer.progress(both, chosen, waited = false))
        // A database that was not chosen does not matter.
        assertEquals(PackOfferProgress.DONE, PackOffer.progress(one, setOf(PackKind.BRANDED), waited = false))
    }

    @Test
    fun aQueuedDownloadGetsAMomentToStartBeforeItCountsAsWaiting() {
        val chosen = setOf(PackKind.BRANDED)
        // Right after "Download" the pack is queued, also on Wi-Fi: that is not "cannot start" yet.
        val queued = packs(pack(PackKind.BRANDED, activity = PackActivity.Waiting(forWifi = true)))
        assertEquals(PackOfferProgress.STARTING, PackOffer.progress(queued, chosen, waited = false))
        assertEquals(PackOfferProgress.STALLED, PackOffer.progress(queued, chosen, waited = true))
        // No network at all: queued for any connection.
        val noNetwork = packs(pack(PackKind.BRANDED, activity = PackActivity.Waiting(forWifi = false)))
        assertEquals(PackOfferProgress.STALLED, PackOffer.progress(noNetwork, chosen, waited = true))
        // It has started in time.
        val running = packs(pack(PackKind.BRANDED, activity = PackActivity.Downloading(0, 0)))
        assertEquals(PackOfferProgress.RUNNING, PackOffer.progress(running, chosen, waited = true))
        val checking = packs(pack(PackKind.BRANDED, activity = PackActivity.Verifying))
        assertEquals(PackOfferProgress.RUNNING, PackOffer.progress(checking, chosen, waited = true))
    }

    @Test
    fun aFailedDownloadIsStuckAtOnce() {
        val chosen = setOf(PackKind.BRANDED, PackKind.OFF_US)
        for (reason in PackFailure.entries) {
            val failed = packs(pack(PackKind.BRANDED, activity = PackActivity.Failed(reason)))
            assertEquals(PackOfferProgress.STALLED, PackOffer.progress(failed, setOf(PackKind.BRANDED), waited = false), reason.name)
        }
        // One failed while the other still runs: the user is waiting for something real.
        val mixed = packs(
            pack(PackKind.BRANDED, activity = PackActivity.Failed(PackFailure.UNREACHABLE)),
            pack(PackKind.OFF_US, activity = PackActivity.Downloading(1, 10)),
        )
        assertEquals(PackOfferProgress.RUNNING, PackOffer.progress(mixed, chosen, waited = true))
        // Before "Download" there is nothing to wait for.
        assertEquals(PackOfferProgress.STARTING, PackOffer.progress(mixed, emptySet(), waited = true))
        assertTrue(PackActivity.Waiting(false).busy)
        assertFalse(PackActivity.Failed(PackFailure.DAMAGED).busy)
    }
}
