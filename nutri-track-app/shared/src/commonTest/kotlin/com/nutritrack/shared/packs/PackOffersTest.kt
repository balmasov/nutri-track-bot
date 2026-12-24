package com.nutritrack.shared.packs

import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.testCore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/**
 * "Not now" is remembered (S5-02 part 3): the sheet that offers the databases comes up by itself at most once in 14
 * days and at most 3 times in all; after that only the line is shown. And once on the first scan.
 */
class PackOffersTest {
    private val clock = MutableClock()
    private val database = testCore(clock).database
    private val onPhone = mutableSetOf<PackKind>()
    private val notPublished = mutableSetOf<PackKind>()
    private var canDownload = true
    private val offers = PackOffers(database, clock, { canDownload }, { it in onPhone }, { it !in notPublished })

    @Test
    fun theSheetComesUpOnceThenOnlyTheLineForFourteenDays() {
        assertEquals(PackOfferMemory(), offers.memory())
        assertEquals(PackOfferKind.SHEET, offers.whenServerDown(PackOfferFor.BARCODE))
        assertEquals(PackOfferMemory(times = 1, lastAt = clock.now()), offers.memory())

        assertEquals(PackOfferKind.LINE, offers.whenServerDown(PackOfferFor.BARCODE))
        assertEquals(PackOfferKind.LINE, offers.whenServerDown(PackOfferFor.SEARCH)) // one memory for every screen
        clock.advance(14.days - 1.minutes)
        assertEquals(PackOfferKind.LINE, offers.whenServerDown(PackOfferFor.BARCODE))
        assertEquals(1, offers.memory().times) // the line is not counted

        clock.advance(1.minutes)
        assertEquals(PackOfferKind.SHEET, offers.whenServerDown(PackOfferFor.SEARCH))
        assertEquals(2, offers.memory().times)
    }

    @Test
    fun neverMoreThanThreeTimesInAll() {
        repeat(PackOffers.MAX_TIMES) {
            assertEquals(PackOfferKind.SHEET, offers.whenServerDown(PackOfferFor.BARCODE), "time ${it + 1}")
            clock.advance(15.days)
        }
        clock.advance(365.days)
        assertEquals(PackOfferKind.LINE, offers.whenServerDown(PackOfferFor.BARCODE))
        assertEquals(PackOfferKind.LINE, offers.whenServerDown(PackOfferFor.SEARCH))
        assertEquals(3, offers.memory().times)
        // The line still opens the sheet: there is something to download.
        assertTrue(offers.canOffer(PackOfferFor.BARCODE))
    }

    @Test
    fun theRuleItself() {
        val now = clock.now()
        assertTrue(PackOffers.mayComeUp(PackOfferMemory(), now))
        assertTrue(PackOffers.mayComeUp(PackOfferMemory(2, now - 14.days), now))
        assertFalse(PackOffers.mayComeUp(PackOfferMemory(2, now - 14.days + 1.minutes), now))
        assertFalse(PackOffers.mayComeUp(PackOfferMemory(3, now - 400.days), now))
        assertFalse(PackOffers.mayComeUp(PackOfferMemory(1, now), now))
    }

    @Test
    fun nothingIsOfferedWhenTheDatabasesThatCouldAnswerAreOnThePhone() {
        // A barcode: the two databases with barcodes. The basic foods have none.
        onPhone += setOf(PackKind.BRANDED, PackKind.OFF_US)
        assertEquals(PackOfferKind.NONE, offers.whenServerDown(PackOfferFor.BARCODE))
        assertFalse(offers.canOffer(PackOfferFor.BARCODE))
        // A search by name: the basic foods and the packaged products.
        assertEquals(PackOfferKind.SHEET, offers.whenServerDown(PackOfferFor.SEARCH))
        assertEquals(listOf(PackKind.GENERIC), offers.missing(PackOfferFor.SEARCH))
        onPhone += PackKind.GENERIC
        assertEquals(PackOfferKind.NONE, offers.whenServerDown(PackOfferFor.SEARCH))

        // One of the two is enough to offer the other.
        onPhone -= PackKind.OFF_US
        assertEquals(listOf(PackKind.OFF_US), offers.missing(PackOfferFor.BARCODE))
        assertEquals(PackOfferKind.LINE, offers.whenServerDown(PackOfferFor.BARCODE)) // the sheet was up a moment ago
    }

    @Test
    fun aDatabaseTheServerDoesNotPublishIsNotOffered() {
        onPhone += PackKind.BRANDED
        notPublished += PackKind.OFF_US
        assertEquals(emptyList(), offers.missing(PackOfferFor.BARCODE))
        assertEquals(PackOfferKind.NONE, offers.whenServerDown(PackOfferFor.BARCODE))
        assertEquals(PackOfferMemory(), offers.memory())
    }

    @Test
    fun nothingIsOfferedWhenNothingCanBeDownloaded() {
        // Offline-only mode, a build without a server, a server that needs a newer app.
        canDownload = false
        assertEquals(PackOfferKind.NONE, offers.whenServerDown(PackOfferFor.BARCODE))
        assertEquals(PackOfferKind.NONE, offers.whenServerDown(PackOfferFor.SEARCH))
        assertFalse(offers.canOffer(PackOfferFor.SEARCH))
        assertFalse(offers.onFirstScan())
        assertEquals(PackOfferKind.NONE, offers.afterScan(serverDown = true))
        assertEquals(PackOfferMemory(), offers.memory()) // nothing was used up: the offers are still to come

        canDownload = true
        assertEquals(PackOfferKind.SHEET, offers.afterScan(serverDown = false))
    }

    @Test
    fun withResultsOnTheScreenTheSheetDoesNotComeUpByItself() {
        assertEquals(PackOfferKind.LINE, offers.whenServerDown(PackOfferFor.SEARCH, deadEnd = false))
        assertEquals(PackOfferMemory(), offers.memory())
        assertEquals(PackOfferKind.SHEET, offers.whenServerDown(PackOfferFor.SEARCH, deadEnd = true))
    }

    @Test
    fun theFirstScanWithoutABarcodeDatabaseOffersThemOnce() {
        assertEquals(PackOfferKind.SHEET, offers.afterScan(serverDown = false))
        assertEquals(PackOfferMemory(1, clock.now(), clock.now()), offers.memory())
        // Once: not at the next scan, not a year later.
        assertEquals(PackOfferKind.NONE, offers.afterScan(serverDown = false))
        clock.advance(365.days)
        assertEquals(PackOfferKind.NONE, offers.afterScan(serverDown = false))
        assertEquals(1, offers.memory().times)
    }

    @Test
    fun theFirstScanCountsAsOneOfTheThreeTimesAndStartsTheFourteenDays() {
        assertEquals(PackOfferKind.SHEET, offers.afterScan(serverDown = true)) // one sheet for both reasons
        assertEquals(1, offers.memory().times)
        clock.advance(2.hours)
        assertEquals(PackOfferKind.LINE, offers.afterScan(serverDown = true))
        clock.advance(14.days)
        assertEquals(PackOfferKind.SHEET, offers.afterScan(serverDown = true))
        clock.advance(14.days)
        assertEquals(PackOfferKind.SHEET, offers.afterScan(serverDown = true))
        clock.advance(14.days)
        assertEquals(PackOfferKind.LINE, offers.afterScan(serverDown = true)) // three times were it
    }

    @Test
    fun theFirstScanOfferIsNotHeldBackByAnEarlierSheet() {
        // The search offered the databases a minute ago and the user said "Not now": the first scan still asks once.
        assertEquals(PackOfferKind.SHEET, offers.whenServerDown(PackOfferFor.SEARCH))
        clock.advance(1.minutes)
        assertTrue(offers.onFirstScan())
        assertEquals(2, offers.memory().times)
    }

    @Test
    fun aPhoneThatHasABarcodeDatabaseAtItsFirstScanIsNotAsked() {
        onPhone += PackKind.BRANDED
        assertFalse(offers.onFirstScan())
        assertNull(offers.memory().firstScanAt)
        // If that database is deleted later, the next scan is the first one without it.
        onPhone -= PackKind.BRANDED
        assertTrue(offers.onFirstScan())
    }

    @Test
    fun theSizesThatComeWithTheAppCoverEveryDatabase() {
        assertEquals(PackKind.entries.toSet(), PackOffers.APPROXIMATE_SIZE.keys)
    }
}
