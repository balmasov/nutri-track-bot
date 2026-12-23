package com.nutritrack.app.ui.scanner

import com.nutritrack.app.ui.fooddb.PackOfferReason
import com.nutritrack.shared.barcode.ScanOutcome
import com.nutritrack.shared.barcode.TypedBarcode
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.food.product.Product
import com.nutritrack.shared.food.product.ProductRef
import com.nutritrack.shared.packs.PackOfferKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The scanner's states: permission, reading a code twice, the lookup's answers, and staying open after Log. */
class ScannerStateTest {
    private val raisins = product(ProductRef.food(21), "Raisins", Nutrients(300.0, 3.0, 0.5, 79.0))
    private val oatBites = product(ProductRef.off("70000000031"), "Oat bites", Nutrients(400.0, 10.0, 15.0, 60.0))
    private val upcA = ScannedSymbol("041143051603", upcE = false)
    private val other = ScannedSymbol("4006381333931", upcE = false)

    private fun product(ref: ProductRef, name: String, per100: Nutrients) =
        Product(ref, name, null, FoodSource.FDC_BRANDED, 4, PrepState.AS_SOLD, "g", per100, null, null)

    /** Reads [symbol] twice in a row, as the camera does: the second frame confirms it. */
    private fun ScannerState.read(symbol: ScannedSymbol): ScanCode? {
        assertNull(onFrame(symbol))
        return onFrame(symbol)
    }

    @Test
    fun theFirstOpenExplainsThenAsks() {
        val state = ScannerState(CameraAccess.ASK)
        assertEquals(ScannerStep.Explain, state.step)
        assertFalse(state.cameraOn)
        state.onAccess(CameraAccess.GRANTED)
        assertEquals(ScannerStep.Scanning, state.step)
        assertTrue(state.cameraOn)
    }

    @Test
    fun deniedIsNotAnErrorTheCodeCanBeTyped() {
        val state = ScannerState(CameraAccess.ASK)
        state.onAccess(CameraAccess.DENIED)
        assertEquals(ScannerStep.CameraOff, state.step)
        assertFalse(state.cameraOn)
        state.openTyping()
        assertTrue(state.typing)
        val code = state.onTyped(TypedBarcode.Valid("012345678905"))
        assertFalse(state.typing)
        assertEquals(ScanCode("012345678905", "12345678905", typed = true), code)
        assertEquals(ScannerStep.Looking(code), state.step)
        assertFalse(state.cameraOn) // no camera view without the permission, also while the code is looked up
        state.onOutcome(code, ScanOutcome.NotFound("12345678905"))
        assertFalse(state.cameraOn)
        // "Scan again" without the camera: back to "Camera is off", where the code can be typed.
        state.scanAgain()
        assertEquals(ScannerStep.CameraOff, state.step)
        // Turned on in the settings later: the scanner scans.
        state.onAccess(CameraAccess.GRANTED)
        assertEquals(ScannerStep.Scanning, state.step)
        assertTrue(state.cameraOn)
    }

    @Test
    fun withoutACameraOnlyTyping() {
        val state = ScannerState(CameraAccess.UNAVAILABLE)
        assertEquals(ScannerStep.NoCamera, state.step)
        assertFalse(state.cameraOn)
    }

    @Test
    fun aCodeIsAcceptedWhenReadTwiceInARow() {
        val state = ScannerState(CameraAccess.GRANTED)
        assertNull(state.onFrame(upcA))
        assertNull(state.onFrame(other)) // a different reading in between: start again
        assertNull(state.onFrame(upcA))
        val code = assertNotNull(state.onFrame(upcA))
        assertEquals(ScanCode("041143051603", "41143051603", typed = false), code)
        assertEquals(ScannerStep.Looking(code), state.step)
        // While it is looked up, nothing else starts.
        assertNull(state.read(other))
    }

    @Test
    fun aUpcESymbolIsExpanded() {
        val state = ScannerState(CameraAccess.GRANTED)
        val code = assertNotNull(state.read(ScannedSymbol("04252614", upcE = true)))
        assertEquals("42100005264", code.gtin)
        assertEquals("04252614", code.digits)
    }

    @Test
    fun foundOpensTheSheetAndAfterLogTheScannerStaysOpenForTheNextProduct() {
        val state = ScannerState(CameraAccess.GRANTED)
        val code = assertNotNull(state.read(upcA))
        state.onNetwork(firstTime = true)
        assertTrue(state.notice)
        state.onOutcome(code, ScanOutcome.Found("41143051603", raisins, onPhone = false, implausible = false))
        assertEquals(ScannerStep.Result(code, raisins), state.step)
        assertTrue(state.cameraOn)

        state.scanNext() // Logged
        assertEquals(ScannerStep.Scanning, state.step)
        // The product just logged is still in front of the camera: it is not opened again...
        repeat(5) { assertNull(state.onFrame(upcA)) }
        // ...but the next product is.
        val next = assertNotNull(state.read(other))
        assertEquals("4006381333931", next.gtin)
    }

    @Test
    fun theNextProductIsReadAfterTheSheetClosesNotWhileItIsUp() {
        val state = ScannerState(CameraAccess.GRANTED)
        val code = assertNotNull(state.read(upcA))
        state.onOutcome(code, ScanOutcome.Found("41143051603", raisins, onPhone = true, implausible = false))
        repeat(3) { assertNull(state.onFrame(other)) } // the sheet is up
        state.scanNext()
        assertNotNull(state.read(other))
    }

    @Test
    fun theLoggedProductIsNotOpenedAgainWhenTheCameraLookedAwayWhileTheSheetWasUp() {
        // Found on a Pixel 10: the user reads the sheet, the camera drifts off the barcode, Log, and the barcode
        // is in view again. Frames while the sheet is up must not count as "the code left the view".
        val state = ScannerState(CameraAccess.GRANTED)
        val code = assertNotNull(state.read(upcA))
        state.onOutcome(code, ScanOutcome.Found("41143051603", raisins, onPhone = false, implausible = false))
        repeat(StableRead.FRAMES_TO_FORGET * 5) { assertNull(state.onFrame(null)) } // the sheet is up
        state.scanNext() // Logged
        repeat(StableRead.FRAMES_TO_FORGET * 2) { assertNull(state.onFrame(upcA)) }
        assertEquals(ScannerStep.Scanning, state.step)
    }

    @Test
    fun theSameProductCanBeScannedAgainOnceItLeftTheView() {
        val state = ScannerState(CameraAccess.GRANTED)
        val code = assertNotNull(state.read(upcA))
        state.onOutcome(code, ScanOutcome.Found("41143051603", raisins, onPhone = true, implausible = false))
        state.scanNext()
        repeat(StableRead.FRAMES_TO_FORGET) { state.onFrame(null) }
        assertNotNull(state.read(upcA))
    }

    @Test
    fun everyWayOfNotFindingItLeadsToTheLabel() {
        for (outcome in listOf(
            ScanOutcome.NotFound("41143051603"),
            ScanOutcome.Unreachable("41143051603"),
            ScanOutcome.OfflineOnly("41143051603"),
            ScanOutcome.UpdateRequired("41143051603"),
        )) {
            val state = ScannerState(CameraAccess.GRANTED)
            val code = assertNotNull(state.read(upcA))
            state.onOutcome(code, outcome)
            when (outcome) {
                is ScanOutcome.NotFound -> assertEquals(ScannerStep.NotFound(code, "41143051603"), state.step)
                is ScanOutcome.Unreachable -> assertEquals(ScannerStep.Unreachable(code, "41143051603"), state.step)
                is ScanOutcome.OfflineOnly -> assertEquals(ScannerStep.OfflineOnly(code, "41143051603"), state.step)
                is ScanOutcome.UpdateRequired -> assertEquals(ScannerStep.UpdateRequired(code, "41143051603"), state.step)
                else -> error("not used")
            }
            state.addFromLabel()
            assertEquals(ScannerStep.Label(code, "41143051603", null), state.step)
            assertFalse(state.cameraOn)
            // Saved: the amount sheet for the new product.
            state.onSaved(raisins)
            assertEquals(ScannerStep.Result(code, raisins), state.step)
        }
    }

    // --- the offer to download the databases (S5-02) --------------------------------------------------------

    @Test
    fun whenTheServerIsNotThereTheSheetComesUpOverTheResultAndTheLineStaysUnderIt() {
        val state = ScannerState(CameraAccess.GRANTED)
        val code = assertNotNull(state.read(upcA))
        assertNull(state.offer)
        state.onOutcome(code, ScanOutcome.Unreachable("41143051603", serverDown = true), PackOfferKind.SHEET)
        // The sheet shows the lookup that failed: the card is under it, with its line.
        assertEquals(ScannerStep.Unreachable(code, "41143051603", offerLine = true, serverDown = true), state.step)
        assertEquals(PackOfferReason.SERVER_DOWN, state.offer)
        // Nothing is read under the sheet.
        assertNull(state.read(other))
        assertEquals(ScannerStep.Unreachable(code, "41143051603", offerLine = true, serverDown = true), state.step)

        // "Not now": the card stays, and its line opens the sheet again.
        state.closeOffer()
        assertNull(state.offer)
        assertEquals(ScannerStep.Unreachable(code, "41143051603", offerLine = true, serverDown = true), state.step)
        state.openOffer()
        assertEquals(PackOfferReason.ASKED, state.offer)
    }

    @Test
    fun afterNotNowOnlyTheLineIsShownAndAServerThatRefusesGetsNeither() {
        val state = ScannerState(CameraAccess.GRANTED)
        var code = assertNotNull(state.read(upcA))
        state.onOutcome(code, ScanOutcome.Unreachable("41143051603", serverDown = true), PackOfferKind.LINE)
        assertEquals(ScannerStep.Unreachable(code, "41143051603", offerLine = true, serverDown = true), state.step)
        assertNull(state.offer)

        // The databases are on the phone (nothing to offer), or the server answered with a refusal.
        state.scanAgain()
        code = assertNotNull(state.read(upcA))
        state.onOutcome(code, ScanOutcome.Unreachable("41143051603", serverDown = true), PackOfferKind.NONE)
        assertEquals(ScannerStep.Unreachable(code, "41143051603", offerLine = false, serverDown = true), state.step)
        state.scanAgain()
        code = assertNotNull(state.read(upcA))
        state.onOutcome(code, ScanOutcome.Unreachable("41143051603", serverDown = false), PackOfferKind.NONE)
        assertEquals(ScannerStep.Unreachable(code, "41143051603"), state.step)
        assertNull(state.offer)
    }

    @Test
    fun whenTheDatabasesHaveArrivedTheSameCodeIsLookedUpAgain() {
        val state = ScannerState(CameraAccess.GRANTED)
        val code = assertNotNull(state.read(upcA))
        state.onOutcome(code, ScanOutcome.Unreachable("41143051603", serverDown = true), PackOfferKind.SHEET)
        // "Download", and the user waits: the sheet closes itself and the lookup goes on.
        assertEquals(code, state.retry())
        state.closeOffer()
        assertEquals(ScannerStep.Looking(code), state.step)
        state.onOutcome(code, ScanOutcome.Found("41143051603", raisins, onPhone = true, implausible = false))
        assertEquals(ScannerStep.Result(code, raisins), state.step)
        assertNull(state.offer)

        // The user has moved on in the meantime: nothing is looked up behind their back.
        state.scanNext()
        assertNull(state.retry())
        assertEquals(ScannerStep.Scanning, state.step)
    }

    // --- Open Food Facts asked directly, the step after the offer (S5-02 part 4) ---------------------------------

    @Test
    fun afterNotNowInTheSheetTheSameCodeGoesOnToOpenFoodFacts() {
        val state = ScannerState(CameraAccess.GRANTED)
        val code = assertNotNull(state.read(upcA))
        state.onOutcome(code, ScanOutcome.Unreachable("41143051603", serverDown = true), PackOfferKind.SHEET)
        assertEquals(PackOfferReason.SERVER_DOWN, state.offer)

        // "Not now": the sheet is taken down and the scanner looks the code up again, now directly.
        assertEquals(code, state.direct())
        assertNull(state.offer)
        assertEquals(ScannerStep.Looking(code), state.step)
        assertFalse(state.directNotice)
        assertNull(state.directNoticeFor)
        state.onDirect(firstTime = true)
        assertTrue(state.directNotice)
        state.onDirect(firstTime = false)
        assertTrue(state.directNotice, "the line stays while this lookup is on the screen")
        state.onOutcome(code, ScanOutcome.Found("41143051603", oatBites, onPhone = false, implausible = false))
        assertEquals(ScannerStep.Result(code, oatBites), state.step)
        // The product's sheet opens by itself over the scanner's line, so the sheet of this lookup says it too.
        assertEquals(code, state.directNoticeFor)

        // The sheet does not come back when the product is dealt with.
        state.scanNext()
        assertNull(state.offer)
        assertNull(state.direct(), "nothing to go on with: the user has moved on")

        // The next product: the line was about the lookup before, and is gone from the scanner and from the sheet.
        assertFalse(state.directNotice)
        val again = assertNotNull(state.read(other))
        state.onDirect(firstTime = false)
        state.onOutcome(again, ScanOutcome.Found("4006381333931", oatBites, onPhone = true, implausible = false))
        assertNull(state.directNoticeFor)
        assertFalse(state.directNotice)
    }

    @Test
    fun theLineAboutTheFirstDirectLookupStaysThroughTryAgainAndGoesWithScanAgain() {
        val state = ScannerState(CameraAccess.GRANTED)
        val code = assertNotNull(state.read(upcA))
        state.onDirect(firstTime = true)
        state.onOutcome(code, ScanOutcome.DirectFailed("41143051603"))
        assertTrue(state.directNotice)
        assertEquals(code, state.retry())
        assertTrue(state.directNotice, "the same lookup again")
        state.onOutcome(code, ScanOutcome.NotFound("41143051603"))
        assertTrue(state.directNotice)
        state.scanAgain()
        assertFalse(state.directNotice)
    }

    @Test
    fun aServerThatOnlyRefusedIsNotAReasonToAskOpenFoodFacts() {
        val state = ScannerState(CameraAccess.GRANTED)
        val code = assertNotNull(state.read(upcA))
        // Too many requests: our server is there. The offer of the first scan may still come up over it.
        state.onOutcome(code, ScanOutcome.Unreachable("41143051603", serverDown = false), PackOfferKind.SHEET)
        assertEquals(PackOfferReason.FIRST_SCAN, state.offer)
        assertNull(state.direct())
        assertEquals(ScannerStep.Unreachable(code, "41143051603"), state.step)
        assertEquals(PackOfferReason.FIRST_SCAN, state.offer)
    }

    @Test
    fun whenOpenFoodFactsGivesNoAnswerEitherTheFinalStateOffersTheLabelAndTryAgain() {
        val state = ScannerState(CameraAccess.GRANTED)
        val code = assertNotNull(state.read(upcA))
        state.onOutcome(code, ScanOutcome.DirectFailed("41143051603"), PackOfferKind.LINE)
        assertEquals(ScannerStep.DirectFailed(code, "41143051603", tooOften = false, offerLine = true), state.step)
        assertNull(state.offer)
        // Nothing is read meanwhile only under a sheet: the camera goes on, the card stays until the user acts.
        assertTrue(state.cameraOn)

        // "Try again": the whole lookup once more, the phone first.
        assertEquals(code, state.retry())
        assertEquals(ScannerStep.Looking(code), state.step)
        state.onOutcome(code, ScanOutcome.DirectFailed("41143051603", tooOften = true))
        assertEquals(ScannerStep.DirectFailed(code, "41143051603", tooOften = true, offerLine = false), state.step)

        // "Add from label": the form for this barcode.
        state.addFromLabel()
        assertEquals(ScannerStep.Label(code, "41143051603", null), state.step)
        state.onSaved(raisins)
        assertEquals(ScannerStep.Result(code, raisins), state.step)

        // The line under the final state opens the sheet like under "couldn't reach the server".
        state.scanAgain()
        val again = assertNotNull(state.read(upcA))
        state.onOutcome(again, ScanOutcome.DirectFailed("41143051603"), PackOfferKind.LINE)
        state.openOffer()
        assertEquals(PackOfferReason.ASKED, state.offer)
    }

    @Test
    fun aProductOpenFoodFactsDoesNotKnowIsNotFoundWithTheLineWhenADatabaseMayKnowIt() {
        val state = ScannerState(CameraAccess.GRANTED)
        val code = assertNotNull(state.read(upcA))
        state.onOutcome(code, ScanOutcome.NotFound("41143051603"), PackOfferKind.LINE)
        assertEquals(ScannerStep.NotFound(code, "41143051603", offerLine = true), state.step)
        state.addFromLabel()
        assertEquals(ScannerStep.Label(code, "41143051603", null), state.step)

        // Our server said "not found": an answer, no line (and the offer of the first scan is a sheet, not a line).
        state.scanAgain()
        val again = assertNotNull(state.read(upcA))
        state.onOutcome(again, ScanOutcome.NotFound("41143051603"), PackOfferKind.SHEET)
        assertEquals(ScannerStep.NotFound(again, "41143051603"), state.step)
        assertEquals(PackOfferReason.FIRST_SCAN, state.offer)
    }

    @Test
    fun theOfferOfTheFirstScanWaitsUntilTheProductIsDealtWith() {
        val state = ScannerState(CameraAccess.GRANTED)
        val code = assertNotNull(state.read(upcA))
        state.onOutcome(code, ScanOutcome.Found("41143051603", raisins, onPhone = false, implausible = false), PackOfferKind.SHEET)
        // The amount sheet is up: the offer does not cover it.
        assertEquals(ScannerStep.Result(code, raisins), state.step)
        assertNull(state.offer)

        state.scanNext() // logged
        assertEquals(PackOfferReason.FIRST_SCAN, state.offer)
        assertNull(state.read(other)) // the camera reads nothing under the sheet
        state.closeOffer()
        assertNull(state.offer)
        assertNotNull(state.read(other))
    }

    @Test
    fun theOfferOfTheFirstScanAlsoWaitsForTheLabelFormAndTheValuesCard() {
        val state = ScannerState(CameraAccess.GRANTED)
        var code = assertNotNull(state.read(upcA))
        state.onOutcome(code, ScanOutcome.NotFound("41143051603"), PackOfferKind.SHEET)
        // Not found: the card and the sheet together; the card has no line (the server was there).
        assertEquals(ScannerStep.NotFound(code, "41143051603"), state.step)
        assertEquals(PackOfferReason.FIRST_SCAN, state.offer)
        state.closeOffer()

        val wrong = ScannerState(CameraAccess.GRANTED)
        code = assertNotNull(wrong.read(upcA))
        wrong.onOutcome(code, ScanOutcome.Found("41143051603", oatBites, onPhone = false, implausible = true), PackOfferKind.SHEET)
        assertIs<ScannerStep.Implausible>(wrong.step)
        assertNull(wrong.offer)
        wrong.addFromLabel()
        assertNull(wrong.offer)
        wrong.onSaved(oatBites)
        assertNull(wrong.offer)
        wrong.scanNext()
        assertEquals(PackOfferReason.FIRST_SCAN, wrong.offer)

        // The "123" dialog is not covered either.
        wrong.openTyping()
        assertNull(wrong.offer)
        wrong.closeTyping()
        assertEquals(PackOfferReason.FIRST_SCAN, wrong.offer)
    }

    @Test
    fun implausibleValuesEnterFromLabelOrUseAnyway() {
        val state = ScannerState(CameraAccess.GRANTED)
        val code = assertNotNull(state.read(upcA))
        state.onOutcome(code, ScanOutcome.Found("41143051603", raisins, onPhone = false, implausible = true))
        assertEquals(ScannerStep.Implausible(code, "41143051603", raisins), state.step)
        state.useAnyway()
        assertEquals(ScannerStep.Result(code, raisins), state.step)

        state.scanAgain()
        val again = assertNotNull(state.read(upcA))
        state.onOutcome(again, ScanOutcome.Found("41143051603", raisins, onPhone = true, implausible = true))
        state.addFromLabel()
        assertEquals(ScannerStep.Label(again, "41143051603", raisins), state.step)
        state.scanNext() // back from the form
        assertEquals(ScannerStep.Scanning, state.step)
    }

    @Test
    fun anOpenFoodFactsProductOpensItsSheetLikeAFood() {
        // S3-01 part 3: for a recipe too; adding it copies it into the user's products (UserProductService).
        val state = ScannerState(CameraAccess.GRANTED)
        val code = assertNotNull(state.read(ScannedSymbol("070000000031", upcE = false)))
        state.onOutcome(code, ScanOutcome.Found("70000000031", oatBites, onPhone = false, implausible = false))
        assertEquals(ScannerStep.Result(code, oatBites), state.step)

        // Values that look wrong: "Use anyway" opens the sheet as well.
        state.scanAgain()
        val again = assertNotNull(state.read(ScannedSymbol("070000000031", upcE = false)))
        state.onOutcome(again, ScanOutcome.Found("70000000031", oatBites, onPhone = true, implausible = true))
        state.useAnyway()
        assertIs<ScannerStep.Result>(state.step)
    }

    @Test
    fun anAnswerForACodeTheUserHasLeftIsDropped() {
        val state = ScannerState(CameraAccess.GRANTED)
        val first = assertNotNull(state.read(upcA))
        val typed = state.onTyped(TypedBarcode.Valid("4006381333931"))
        state.onOutcome(first, ScanOutcome.NotFound("41143051603"))
        assertEquals(ScannerStep.Looking(typed), state.step)
    }

    @Test
    fun theNoticeIsOnlyForTheFirstNetworkLookup() {
        val state = ScannerState(CameraAccess.GRANTED)
        state.onNetwork(firstTime = false)
        assertFalse(state.notice)
        state.onNetwork(firstTime = true)
        assertTrue(state.notice)
    }

    @Test
    fun cameraTurnedOffWhileScanning() {
        val state = ScannerState(CameraAccess.GRANTED)
        state.onAccess(CameraAccess.DENIED)
        assertEquals(ScannerStep.CameraOff, state.step)
    }

    @Test
    fun aResultStaysWhenThePermissionChangesAndTheNextScanFollowsIt() {
        val state = ScannerState(CameraAccess.GRANTED)
        val code = assertNotNull(state.read(upcA))
        state.onOutcome(code, ScanOutcome.Found("41143051603", raisins, onPhone = true, implausible = false))
        state.onAccess(CameraAccess.DENIED)
        assertEquals(ScannerStep.Result(code, raisins), state.step)
        assertFalse(state.cameraOn)
        state.scanNext()
        assertEquals(ScannerStep.CameraOff, state.step)
    }
}
