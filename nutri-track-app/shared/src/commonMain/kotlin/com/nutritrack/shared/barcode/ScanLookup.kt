package com.nutritrack.shared.barcode

import com.nutritrack.shared.app.AppStateRepository
import com.nutritrack.shared.barcode.BarcodeLookupService.NotFoundReason
import com.nutritrack.shared.direct.DirectLookup
import com.nutritrack.shared.food.model.Gtin
import com.nutritrack.shared.food.product.ImplausibleValues
import com.nutritrack.shared.food.product.Product
import com.nutritrack.shared.food.product.ProductCatalog
import com.nutritrack.shared.food.product.ProductRef

/** What the scanner shows for a barcode (UX foundation 3.4). [gtin] is normalized (no leading zeros). */
sealed interface ScanOutcome {
    val gtin: String

    /**
     * A product to log. [onPhone]: it was on the phone and nothing was sent. [implausible]: the values break
     * physical limits or, for Open Food Facts data, the Atwater check ([ImplausibleValues]); never for the user's
     * own products, which hold what the user typed.
     */
    data class Found(override val gtin: String, val product: Product, val onPhone: Boolean, val implausible: Boolean) : ScanOutcome

    /** Neither the phone nor our server knows it: add it from the label. */
    data class NotFound(override val gtin: String) : ScanOutcome

    /**
     * Not on the phone, and our server gave no answer.
     *
     * @param serverDown it is not there (no connection to it, a timeout, a 5xx answer): the databases are offered for
     *                   download. False for a server that answered with a refusal (too many requests).
     */
    data class Unreachable(override val gtin: String, val serverDown: Boolean = false) : ScanOutcome

    /**
     * Not on the phone, our server is not there, and Open Food Facts, asked by the phone itself, gave no answer
     * either: the end of the road (add it from the label, quick add, try again).
     *
     * @param tooOften nothing was asked: the lookups of the last minute used up what the app allows itself
     */
    data class DirectFailed(override val gtin: String, val tooOften: Boolean = false) : ScanOutcome

    /** Not on the phone, and the app is offline-only (or the build has no server): nothing was sent. */
    data class OfflineOnly(override val gtin: String) : ScanOutcome

    /** Not on the phone; the server is asked again when the app is updated. */
    data class UpdateRequired(override val gtin: String) : ScanOutcome
}

/**
 * The scanner's lookup: [BarcodeLookupService] (the phone, then our server in online mode) mapped to the states of
 * the scanner, with the product loaded for the amount sheet and checked for plausible values. [direct] is the step
 * after those two, for when our server is not there.
 *
 * The one-time notice about the network lookup ("the app sends the barcode number to the NutriTrack server"): the
 * `onNetwork` callback is told right before our server is asked, with `firstTime = true` only the first time ever
 * (it is remembered in `app_state`). A product found on the phone, and every lookup in offline-only mode, never
 * call it.
 */
class ScanLookup(
    private val barcodes: BarcodeLookupService,
    private val catalog: ProductCatalog,
    private val appState: AppStateRepository,
    private val direct: DirectLookup? = null,
) {
    /** A decoded symbol: [gtin] normalized, UPC-E already expanded (`Gtin.fromScan`). */
    suspend fun scanned(gtin: String, onNetwork: (firstTime: Boolean) -> Unit = {}): ScanOutcome {
        val asked = AskedServer(onNetwork)
        return outcome(barcodes.lookupGtin(gtin, asked::before), asked.asked)
    }

    /** Digits typed with "123": checked by [TypedBarcode.parse]; 8 digits are tried as EAN-8, then as UPC-E. */
    suspend fun typed(code: TypedBarcode.Valid, onNetwork: (firstTime: Boolean) -> Unit = {}): ScanOutcome {
        val asked = AskedServer(onNetwork)
        return outcome(barcodes.lookup(code.digits, asked::before), asked.asked)
    }

    /**
     * The last step, when our server is not there (`LookupFallback` says when): the same code asked of Open Food
     * Facts by the phone itself. A product it knows is stored on the phone and opens like any other.
     *
     * @param gtin        the normalized code of the lookup that failed
     * @param typedDigits the digits as typed with "123", when they were typed: 8 of them are tried as EAN-8, then as UPC-E
     * @param onDirect    told right before Open Food Facts is asked, with `firstTime = true` only the first time ever
     */
    suspend fun direct(gtin: String, typedDigits: String? = null, onDirect: (firstTime: Boolean) -> Unit = {}): ScanOutcome {
        val candidates = typedDigits?.let(Gtin::candidates)?.takeIf { it.isNotEmpty() } ?: listOf(gtin)
        return when (val answer = direct?.barcode(candidates, onDirect) ?: DirectLookup.Barcode.NotAllowed) {
            is DirectLookup.Barcode.Found -> found(answer.gtin, ProductRef.off(answer.product.code), askedServer = true)
            DirectLookup.Barcode.NotFound -> ScanOutcome.NotFound(gtin)
            is DirectLookup.Barcode.Failed -> ScanOutcome.DirectFailed(gtin, answer.tooOften)
            DirectLookup.Barcode.NotAllowed -> ScanOutcome.Unreachable(gtin, serverDown = true)
        }
    }

    private inner class AskedServer(private val onNetwork: (Boolean) -> Unit) {
        var asked = false
            private set

        fun before() {
            asked = true
            val firstTime = appState.get().offNoticeShownAt == null
            if (firstTime) appState.markOffNoticeShown()
            onNetwork(firstTime)
        }
    }

    private fun outcome(result: BarcodeLookupService.Result, askedServer: Boolean): ScanOutcome = when (result) {
        is BarcodeLookupService.NotFound -> when (result.reason) {
            NotFoundReason.NOT_FOUND -> ScanOutcome.NotFound(result.gtin)
            NotFoundReason.UNREACHABLE -> ScanOutcome.Unreachable(result.gtin, result.serverDown)
            NotFoundReason.OFFLINE_ONLY -> ScanOutcome.OfflineOnly(result.gtin)
            NotFoundReason.UPDATE_REQUIRED -> ScanOutcome.UpdateRequired(result.gtin)
        }
        is BarcodeLookupService.FoundFood -> found(result.gtin, ProductRef.food(result.food.id), askedServer)
        is BarcodeLookupService.FoundUserProduct -> found(result.gtin, ProductRef.food(result.food.id), askedServer)
        is BarcodeLookupService.FoundOff -> found(result.gtin, ProductRef.off(result.product.code), askedServer)
    }

    private fun found(gtin: String, ref: ProductRef, askedServer: Boolean): ScanOutcome {
        // A server answer is stored on the phone before the lookup returns, so the catalog has it either way.
        val product = catalog.find(ref) ?: return ScanOutcome.NotFound(gtin)
        return ScanOutcome.Found(gtin, product, onPhone = !askedServer, implausible = implausible(product))
    }

    companion object {
        /** "These values look wrong" ([ImplausibleValues]). The user's own products never do. */
        fun implausible(product: Product): Boolean = ImplausibleValues.of(product)
    }
}

/**
 * A barcode typed with "123" (the camera is off, or the code does not read): 8, 12 or 13 digits with a valid check
 * digit; spaces and dashes are ignored. An 8-digit code may be an EAN-8 or a UPC-E.
 */
object TypedBarcode {
    sealed interface Parsed

    /** [digits] as typed, without separators. */
    data class Valid(val digits: String) : Parsed

    /** Not 8, 12 or 13 digits (letters, too short, too long). */
    data object WrongLength : Parsed

    /** The right length, but the last digit does not match: a digit is mistyped. */
    data object WrongCheckDigit : Parsed

    private val SEPARATORS = Regex("[\\s-]")
    private val LENGTHS = setOf(8, 12, 13)

    fun parse(text: String): Parsed {
        val digits = text.replace(SEPARATORS, "")
        if (digits.length !in LENGTHS || !digits.all { it in '0'..'9' }) return WrongLength
        val valid = Gtin.hasValidCheckDigit(digits) || (digits.length == 8 && Gtin.expandUpcE(digits) != null)
        return if (valid) Valid(digits) else WrongCheckDigit
    }
}

/** A barcode as printed under the bars, for messages: "0 12345 67890 5" (UPC-A), "4 006381 333931" (EAN-13). */
object BarcodeText {
    fun spaced(digits: String): String = when (digits.length) {
        12 -> "${digits[0]} ${digits.substring(1, 6)} ${digits.substring(6, 11)} ${digits[11]}"
        13 -> "${digits[0]} ${digits.substring(1, 7)} ${digits.substring(7)}"
        8 -> "${digits.substring(0, 4)} ${digits.substring(4)}"
        else -> digits
    }

    /**
     * A stored (normalized, leading zeros dropped) code as printed on the pack: 8 digits stay EAN-8, up to 12 are
     * UPC-A, 13 are EAN-13. Spaced as in [spaced].
     */
    fun printed(normalized: String): String = spaced(
        when {
            normalized.length == 8 || normalized.length >= 13 -> normalized
            else -> normalized.padStart(12, '0')
        },
    )
}
