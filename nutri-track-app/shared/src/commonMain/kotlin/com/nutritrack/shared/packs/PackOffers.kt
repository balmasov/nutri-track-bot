package com.nutritrack.shared.packs

import com.nutritrack.shared.db.NutriDatabase
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/** What a lookup was for, and so which databases could have answered it from the phone. */
enum class PackOfferFor(val kinds: List<PackKind>) {
    /** A search by name: the basic foods and the packaged products. */
    SEARCH(listOf(PackKind.GENERIC, PackKind.BRANDED)),

    /** A barcode: the two databases that have barcodes. */
    BARCODE(listOf(PackKind.BRANDED, PackKind.OFF_US)),
}

/** How the sheet that offers the databases ended. */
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

/** How the offer to download databases is made after a lookup that our server could not answer. */
enum class PackOfferKind {
    /** Not at all: the databases are on the phone, or nothing can be downloaded (offline-only mode, no server). */
    NONE,

    /** A small line under the result, which opens the sheet when it is tapped. */
    LINE,

    /** The sheet comes up by itself. The line is there too, for when the sheet is closed. */
    SHEET,
}

/**
 * What the phone remembers about the offer.
 *
 * @param times       how often the sheet came up by itself
 * @param lastAt      when it last did
 * @param firstScanAt when the one offer of the first scan was made; null: not yet
 */
data class PackOfferMemory(val times: Int = 0, val lastAt: Instant? = null, val firstScanAt: Instant? = null)

/**
 * The offer to download food databases, made where a lookup fails because our server cannot be reached (search, the
 * scanner, the ingredient picker), and once on the first scan when no database with barcodes is on the phone.
 *
 * The sheet comes up by itself at most once in [EVERY] and at most [MAX_TIMES] times in all, whatever the user did
 * with it; every time it does counts, the one of the first scan too. After that only the line is shown. A sheet the
 * user opened (the line, or the Food databases screen) is never counted.
 *
 * Nothing is offered when nothing can be downloaded: in offline-only mode, in a build without a server, and when the
 * server needs a newer app.
 *
 * @param canDownload a download could start now: the build has a server and the mode is online
 * @param installed   whether the pack is on this phone
 * @param published   false when the last pack list the phone saw does not have the pack: it cannot be downloaded
 */
class PackOffers(
    private val db: NutriDatabase,
    private val clock: Clock,
    private val canDownload: () -> Boolean,
    private val installed: (PackKind) -> Boolean,
    private val published: (PackKind) -> Boolean = { true },
) {
    private val q get() = db.packQueries

    fun memory(): PackOfferMemory = q.packOffer().executeAsOneOrNull()?.let {
        PackOfferMemory(
            times = it.times.toInt(),
            lastAt = it.last_at?.let(Instant::fromEpochMilliseconds),
            firstScanAt = it.first_scan_at?.let(Instant::fromEpochMilliseconds),
        )
    } ?: PackOfferMemory()

    /** The databases that could have answered [lookup] and can be downloaded: not on the phone, and published. */
    fun missing(lookup: PackOfferFor): List<PackKind> = lookup.kinds.filter { !installed(it) && published(it) }

    /** True when the line that opens the sheet belongs under a failed [lookup]: there is something to download. */
    fun canOffer(lookup: PackOfferFor): Boolean = canDownload() && missing(lookup).isNotEmpty()

    /**
     * Our server could not be reached for [lookup], and the phone did not have the answer.
     *
     * @param deadEnd the user is left with nothing: no result at all. With results on the screen the sheet does not
     *                come up by itself (it would cover the list the user is about to tap); the line is enough.
     * @return how to offer the databases. [PackOfferKind.SHEET] is counted here: the caller must show the sheet.
     */
    fun whenServerDown(lookup: PackOfferFor, deadEnd: Boolean = true): PackOfferKind = when {
        !canDownload() || missing(lookup).isEmpty() -> PackOfferKind.NONE
        deadEnd && mayComeUp(memory(), clock.now()) -> {
            shown()
            PackOfferKind.SHEET
        }
        else -> PackOfferKind.LINE
    }

    /**
     * A barcode was looked up (scanned or typed). True once, the first time this happens while no database with
     * barcodes is on the phone and one can be downloaded: the caller shows the sheet. It counts like every other time
     * the sheet comes up by itself, but it does not wait for [EVERY] and is not held back by [MAX_TIMES].
     */
    fun onFirstScan(): Boolean {
        if (!canDownload() || memory().firstScanAt != null) return false
        if (PackOfferFor.BARCODE.kinds.any(installed) || missing(PackOfferFor.BARCODE).isEmpty()) return false
        db.transaction {
            q.ensurePackOffer()
            q.packOfferFirstScan(clock.now().toEpochMilliseconds())
        }
        shown()
        return true
    }

    /**
     * A barcode lookup has ended, whatever it found.
     *
     * @param serverDown the phone did not have the product and our server could not be reached
     * @return how to offer the databases now; [PackOfferKind.SHEET] is counted here
     */
    fun afterScan(serverDown: Boolean): PackOfferKind = when {
        onFirstScan() -> PackOfferKind.SHEET
        serverDown -> whenServerDown(PackOfferFor.BARCODE)
        else -> PackOfferKind.NONE
    }

    private fun shown() {
        db.transaction {
            q.ensurePackOffer()
            q.packOfferShown(clock.now().toEpochMilliseconds())
        }
    }

    companion object {
        /** The sheet comes back by itself no sooner than this after the last time. */
        val EVERY = 14.days

        /** How often the sheet comes up by itself in all. */
        const val MAX_TIMES = 3

        /**
         * Sizes of the downloads for a phone that has never seen a pack list, shown as "about 61 MB": the files of
         * the first build on GitHub (2026-12-23). They change by a few percent a year.
         */
        val APPROXIMATE_SIZE: Map<PackKind, Long> = mapOf(
            PackKind.GENERIC to 2_200_000L,
            PackKind.BRANDED to 61_000_000L,
            PackKind.OFF_US to 34_000_000L,
        )

        /** The rule of "Not now": at most [MAX_TIMES] times, and not within [EVERY] of the last time. */
        fun mayComeUp(memory: PackOfferMemory, now: Instant): Boolean =
            memory.times < MAX_TIMES && (memory.lastAt == null || now - memory.lastAt >= EVERY)
    }
}
