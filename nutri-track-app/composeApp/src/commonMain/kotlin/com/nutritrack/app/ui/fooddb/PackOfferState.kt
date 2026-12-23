package com.nutritrack.app.ui.fooddb

import com.nutritrack.shared.app.FoodMode
import com.nutritrack.shared.packs.PackActivity
import com.nutritrack.shared.packs.PackKind
import com.nutritrack.shared.packs.PackOffers
import com.nutritrack.shared.packs.PacksState

/** Why the sheet that offers the databases is up. */
enum class PackOfferReason {
    /** A lookup failed because our server cannot be reached, and the phone does not have the databases. */
    SERVER_DOWN,

    /** The first barcode lookup while no database with barcodes is on the phone. */
    FIRST_SCAN,

    /** The user tapped "Download databases to search without internet". */
    ASKED,
}

/** How the sheet ended. */
enum class PackOfferEnd {
    /** "Not now", or closed before anything was chosen. */
    NOT_NOW,

    /** "Download" was tapped, but nothing runs: the download waits for a network, or it failed. It stays queued. */
    CANNOT_START,

    /** Everything that was chosen is on the phone now: the lookup that failed can be tried again. */
    DOWNLOADED,

    /** Closed while the download runs; it goes on in the background. */
    HIDDEN,
}

/**
 * One database in the offer sheet.
 *
 * @param approximate [sizeBytes] is the size that came with the app, not the one of a pack list: "about 61 MB"
 */
data class PackOfferRow(val kind: PackKind, val sizeBytes: Long, val approximate: Boolean, val status: PackStatus, val progress: Float?)

/** What the downloads the sheet started are doing, taken together. */
enum class PackOfferProgress {
    /** Queued a moment ago; nothing is known yet. */
    STARTING,

    RUNNING,

    /** Every chosen database is on the phone. */
    DONE,

    /** Nothing runs and nothing will soon: the downloads wait for a network (Wi-Fi), or they failed. */
    STALLED,
}

/** The rules of the offer sheet as plain functions (tested in `PackOfferStateTest`). */
object PackOffer {
    /**
     * The databases the sheet lists: those that are not on the phone and can be downloaded. A pack the last pack list
     * does not have is left out; before the first list every pack is offered.
     */
    fun offered(packs: PacksState): List<PackKind> =
        packs.packs.filter { it.installed == null && (it.available != null || packs.checkedAt == null) }.map { it.kind }

    /** The rows for [kinds], with the size of the last pack list or, without one, the size that came with the app. */
    fun rows(packs: PacksState, kinds: List<PackKind>): List<PackOfferRow> {
        val state = FoodDatabasesState.of(FoodMode.ONLINE, serverAvailable = true, packs)
        return kinds.map { kind ->
            val row = state.pack(kind)
            val listed = packs.of(kind).available?.size
            PackOfferRow(kind, listed ?: row.sizeBytes ?: PackOffers.APPROXIMATE_SIZE.getValue(kind), approximate = listed == null && row.sizeBytes == null, row.status, row.progress)
        }
    }

    /**
     * @param started the databases whose download the sheet queued
     * @param waited  enough time has passed for a queued download to have started if the network allowed it
     */
    fun progress(packs: PacksState, started: Set<PackKind>, waited: Boolean): PackOfferProgress {
        val states = started.map { packs.of(it) }
        return when {
            states.isEmpty() -> PackOfferProgress.STARTING
            states.all { it.installed != null && !it.activity.busy } -> PackOfferProgress.DONE
            states.any { it.activity.running } -> PackOfferProgress.RUNNING
            states.any { it.activity is PackActivity.Failed } || waited -> PackOfferProgress.STALLED
            else -> PackOfferProgress.STARTING
        }
    }

    private val PackActivity.running: Boolean
        get() = this is PackActivity.Downloading || this is PackActivity.Verifying || this is PackActivity.Installing
}
