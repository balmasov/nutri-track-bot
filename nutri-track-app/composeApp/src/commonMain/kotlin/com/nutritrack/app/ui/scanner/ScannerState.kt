package com.nutritrack.app.ui.scanner

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nutritrack.app.ui.fooddb.PackOfferReason
import com.nutritrack.shared.barcode.ScanOutcome
import com.nutritrack.shared.barcode.TypedBarcode
import com.nutritrack.shared.food.model.Gtin
import com.nutritrack.shared.food.product.Product
import com.nutritrack.shared.packs.PackOfferKind

/**
 * A barcode the scanner works on: [digits] as read or typed (for "We couldn't find 0 12345 67890 5."), and how to
 * look it up: a decoded symbol by its normalized [gtin], typed digits as typed (8 digits: EAN-8, then UPC-E).
 */
data class ScanCode(val digits: String, val gtin: String, val typed: Boolean) {
    companion object {
        /** A decoded symbol; null if its digits are no GTIN (a UPC-E with a wrong check digit). */
        fun of(symbol: ScannedSymbol): ScanCode? = Gtin.fromScan(symbol.text, symbol.upcE)?.let { ScanCode(symbol.text, it, typed = false) }

        fun of(typed: TypedBarcode.Valid): ScanCode =
            ScanCode(typed.digits, Gtin.normalize(typed.digits) ?: typed.digits, typed = true)
    }
}

/**
 * Accepts a code only when two frames in a row read it (UX foundation 3.4: no shutter, and no wrong digits from a
 * half-seen barcode). An accepted code is not accepted again while it stays in view, so the product that was just
 * logged is not opened a second time; it counts as gone after [framesToForget] frames without it.
 */
class StableRead(private val framesToForget: Int = FRAMES_TO_FORGET) {
    private var last: ScannedSymbol? = null
    private var accepted: ScannedSymbol? = null
    private var framesWithout = 0

    /**
     * @param accepting false while the scanner shows a result: frames only keep the last accepted code blocked
     * while it is in view, and nothing new is accepted (the next product is read once the scanner scans again)
     * @return the symbol when this frame confirms it, else null
     */
    fun offer(symbol: ScannedSymbol?, accepting: Boolean = true): ScannedSymbol? {
        if (symbol != null && symbol == accepted) {
            framesWithout = 0
        } else if (accepting) {
            // Only frames of the scanning screen count: while the sheet is up the camera points anywhere (the
            // user reads the sheet), and the code in front of it again after Log must still be the logged one.
            framesWithout++
            if (framesWithout >= framesToForget) accepted = null
        }
        if (symbol == null || !accepting) {
            last = null
            return null
        }
        if (symbol == accepted) return null
        if (symbol == last) {
            last = null
            accepted = symbol
            framesWithout = 0
            return symbol
        }
        last = symbol
        return null
    }

    /** "Scan again": the same code may be read again at once. */
    fun forget() {
        last = null
        accepted = null
        framesWithout = 0
    }

    companion object {
        /**
         * Frames of the scanning screen without the accepted code before it may be read again: about two thirds of
         * a second at a phone's analysis rate (a Pixel 10 re-opened a just-logged product with 10).
         */
        const val FRAMES_TO_FORGET = 20
    }
}

/** What the scanner shows (UX foundation 3.4 and 5.3). */
sealed interface ScannerStep {
    /** Before the first permission dialog: one line about why the camera is needed. */
    data object Explain : ScannerStep

    /** "Camera is off for this app": a way to the settings, and typing the code. */
    data object CameraOff : ScannerStep

    /** No camera scanner here: typing the code only. */
    data object NoCamera : ScannerStep

    /** "Point at the barcode". */
    data object Scanning : ScannerStep

    data class Looking(val code: ScanCode) : ScannerStep

    /** The amount sheet is up over the scanner. */
    data class Result(val code: ScanCode, val product: Product) : ScannerStep

    /** @param offerLine as for [Unreachable]: Open Food Facts, asked directly, does not know it, a database may */
    data class NotFound(val code: ScanCode, val gtin: String, val offerLine: Boolean = false) : ScannerStep

    /**
     * @param offerLine  "Download databases to search without internet" belongs under it: the server is not there
     *                   and the phone has no database with barcodes
     * @param serverDown our server is not there, as opposed to a server that refused: only then may the lookup go
     *                   on to Open Food Facts
     */
    data class Unreachable(val code: ScanCode, val gtin: String, val offerLine: Boolean = false, val serverDown: Boolean = false) : ScannerStep

    /**
     * Neither our server nor Open Food Facts answered: add from label, quick add, try again.
     *
     * @param tooOften Open Food Facts was not asked: too many lookups in the last minute
     */
    data class DirectFailed(val code: ScanCode, val gtin: String, val tooOften: Boolean = false, val offerLine: Boolean = false) : ScannerStep

    data class OfflineOnly(val code: ScanCode, val gtin: String) : ScannerStep

    /** Not on the phone, and the server needs a newer version of the app. */
    data class UpdateRequired(val code: ScanCode, val gtin: String) : ScannerStep

    /** "These values look wrong": enter them from the label, or use them anyway. */
    data class Implausible(val code: ScanCode, val gtin: String, val product: Product) : ScannerStep

    /** "Add from label" for [gtin], with what is known already (the name and values of a product). */
    data class Label(val code: ScanCode, val gtin: String, val prefill: Product?) : ScannerStep
}

/**
 * The scanner as a state machine, without the camera, the database or the network: the screen feeds it the
 * permission, the frames and the lookup results, and runs the lookup it asks for. Tested in `ScannerStateTest`.
 */
@Stable
class ScannerState(access: CameraAccess) {
    /** The camera permission as last told; a typed code works without it. */
    var access by mutableStateOf(access)
        private set

    var step: ScannerStep by mutableStateOf(stepFor(access))
        private set

    /** The one-time notice about sending the barcode to our server, shown inline from the first network lookup on. */
    var notice by mutableStateOf(false)
        private set

    /**
     * The code whose lookup was the first that went to Open Food Facts directly: the one-time line about it is shown
     * with that lookup, and goes when the user goes on to the next product ("this lookup went directly" is about this
     * one, and under large fonts a card that stays pushes the buttons of the next result off the screen). The result
     * sheet says the line too: it comes up by itself and covers the scanner's own.
     */
    var directNoticeFor: ScanCode? by mutableStateOf(null)
        private set

    /** The line about the first direct lookup is on the screen. */
    val directNotice: Boolean get() = directNoticeFor != null

    /** The "123" dialog is open. */
    var typing by mutableStateOf(false)
        private set

    /** The offer sheet that waits for its turn or is up; see [offer]. */
    private var offerWaiting: PackOfferReason? by mutableStateOf(null)

    /**
     * The sheet that offers the databases, when it is up. It never covers a lookup, the amount sheet, the label form
     * or the "123" dialog: an offer that falls due with a product on the screen comes up when the product is dealt
     * with.
     */
    val offer: PackOfferReason?
        get() = offerWaiting?.takeIf {
            !typing && when (step) {
                is ScannerStep.Looking, is ScannerStep.Result, is ScannerStep.Label, is ScannerStep.Implausible -> false
                else -> true
            }
        }

    private val reads = StableRead()

    /**
     * The camera runs (and torch and frames matter) when it is allowed, in every step but the permission ones and
     * the label form. A code typed without the camera shows its result over an empty screen.
     */
    val cameraOn: Boolean
        get() = access == CameraAccess.GRANTED && when (step) {
            ScannerStep.Explain, ScannerStep.CameraOff, ScannerStep.NoCamera, is ScannerStep.Label -> false
            else -> true
        }

    /**
     * The permission changed (granted after the dialog, denied, or turned on in the settings). A result on screen
     * stays; the next scan starts from the new permission.
     */
    fun onAccess(access: CameraAccess) {
        this.access = access
        when (step) {
            ScannerStep.Explain, ScannerStep.CameraOff, ScannerStep.NoCamera, ScannerStep.Scanning -> step = stepFor(access)
            else -> Unit
        }
    }

    /**
     * A frame of the camera. Only while scanning; a code is accepted when read twice in a row.
     *
     * @return the code to look up now, or null
     */
    fun onFrame(symbol: ScannedSymbol?): ScanCode? {
        // Nothing is read under the offer sheet: the next product would open over it.
        val confirmed = reads.offer(symbol, accepting = step == ScannerStep.Scanning && offer == null) ?: return null
        val code = ScanCode.of(confirmed) ?: return null
        step = ScannerStep.Looking(code)
        return code
    }

    fun openTyping() {
        typing = true
    }

    fun closeTyping() {
        typing = false
    }

    /** A typed code: looked up like a scanned one. @return the code to look up */
    fun onTyped(code: TypedBarcode.Valid): ScanCode {
        typing = false
        val scan = ScanCode.of(code)
        step = ScannerStep.Looking(scan)
        return scan
    }

    /** Our server is being asked; [firstTime]: show the notice (it stays until the scanner is closed). */
    fun onNetwork(firstTime: Boolean) {
        if (firstTime) notice = true
    }

    /** Open Food Facts is being asked directly; [firstTime]: show the line about it. */
    fun onDirect(firstTime: Boolean) {
        if (firstTime) directNoticeFor = (step as? ScannerStep.Looking)?.code
    }

    /**
     * The lookup of [code] answered. An answer for a code the user has left already is dropped.
     *
     * @param packOffer how the databases are offered after this lookup (`LookupFallback.afterScan`); after a direct
     *                  lookup, whether the line belongs under its result
     */
    fun onOutcome(code: ScanCode, outcome: ScanOutcome, packOffer: PackOfferKind = PackOfferKind.NONE) {
        if ((step as? ScannerStep.Looking)?.code != code) return
        val serverDown = (outcome as? ScanOutcome.Unreachable)?.serverDown == true
        if (packOffer == PackOfferKind.SHEET) {
            offerWaiting = if (serverDown) PackOfferReason.SERVER_DOWN else PackOfferReason.FIRST_SCAN
        }
        step = when (outcome) {
            is ScanOutcome.Found -> when {
                outcome.implausible -> ScannerStep.Implausible(code, outcome.gtin, outcome.product)
                else -> ScannerStep.Result(code, outcome.product)
            }
            is ScanOutcome.NotFound -> ScannerStep.NotFound(code, outcome.gtin, offerLine = packOffer == PackOfferKind.LINE)
            is ScanOutcome.Unreachable ->
                ScannerStep.Unreachable(code, outcome.gtin, offerLine = serverDown && packOffer != PackOfferKind.NONE, serverDown = serverDown)
            is ScanOutcome.DirectFailed ->
                ScannerStep.DirectFailed(code, outcome.gtin, outcome.tooOften, offerLine = packOffer != PackOfferKind.NONE)
            is ScanOutcome.OfflineOnly -> ScannerStep.OfflineOnly(code, outcome.gtin)
            is ScanOutcome.UpdateRequired -> ScannerStep.UpdateRequired(code, outcome.gtin)
        }
    }

    /** The line under "couldn't reach the server" was tapped: the sheet opens. */
    fun openOffer() {
        offerWaiting = PackOfferReason.ASKED
    }

    /** The offer sheet was closed, whatever the user chose in it. */
    fun closeOffer() {
        offerWaiting = null
    }

    /**
     * The same code is looked up again from the start, the phone first: the databases were downloaded while the
     * scanner waited with "couldn't reach the server", or "Try again" was tapped.
     *
     * @return the code to look up, or null when the user has moved on
     */
    fun retry(): ScanCode? {
        val code = when (val current = step) {
            is ScannerStep.Unreachable -> current.code
            is ScannerStep.DirectFailed -> current.code
            else -> return null
        }
        step = ScannerStep.Looking(code)
        return code
    }

    /**
     * The offer of the databases ended without them ("Not now", or the download cannot start): the lookup that
     * failed goes on to Open Food Facts. The sheet is taken down: the answer must not open under it.
     *
     * @return the code to ask Open Food Facts for, or null when the user has moved on or our server only refused
     */
    fun direct(): ScanCode? {
        val current = (step as? ScannerStep.Unreachable)?.takeIf { it.serverDown } ?: return null
        offerWaiting = null
        step = ScannerStep.Looking(current.code)
        return current.code
    }

    /** "Use anyway": the values that looked wrong go to the amount sheet as they are. */
    fun useAnyway() {
        val current = step as? ScannerStep.Implausible ?: return
        step = ScannerStep.Result(current.code, current.product)
    }

    /** "Add from label" / "Enter from label": the form for the code of the current step. */
    fun addFromLabel() {
        step = when (val current = step) {
            is ScannerStep.NotFound -> ScannerStep.Label(current.code, current.gtin, null)
            is ScannerStep.Unreachable -> ScannerStep.Label(current.code, current.gtin, null)
            is ScannerStep.DirectFailed -> ScannerStep.Label(current.code, current.gtin, null)
            is ScannerStep.OfflineOnly -> ScannerStep.Label(current.code, current.gtin, null)
            is ScannerStep.UpdateRequired -> ScannerStep.Label(current.code, current.gtin, null)
            is ScannerStep.Implausible -> ScannerStep.Label(current.code, current.gtin, current.product)
            else -> return
        }
    }

    /** The product was saved from its label: the amount sheet opens for it. */
    fun onSaved(product: Product) {
        val current = step as? ScannerStep.Label ?: return
        step = ScannerStep.Result(current.code, product)
    }

    /**
     * Logged (the snackbar says so), or the sheet or form was closed: the scanner stays open for the next product
     * (without the camera: back to "Camera is off" with "Type the barcode").
     */
    fun scanNext() {
        directNoticeFor = null
        step = stepFor(access)
    }

    /** "Scan again": the same code may be read again at once. */
    fun scanAgain() {
        reads.forget()
        directNoticeFor = null
        step = stepFor(access)
    }

    private companion object {
        fun stepFor(access: CameraAccess): ScannerStep = when (access) {
            CameraAccess.GRANTED -> ScannerStep.Scanning
            CameraAccess.ASK -> ScannerStep.Explain
            CameraAccess.DENIED -> ScannerStep.CameraOff
            CameraAccess.UNAVAILABLE -> ScannerStep.NoCamera
        }
    }
}
