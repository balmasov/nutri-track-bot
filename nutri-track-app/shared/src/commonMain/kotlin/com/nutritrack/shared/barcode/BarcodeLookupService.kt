package com.nutritrack.shared.barcode

import com.nutritrack.shared.data.OffProductRepository
import com.nutritrack.shared.food.model.FoodItem
import com.nutritrack.shared.food.model.Gtin
import com.nutritrack.shared.food.model.OffProduct
import com.nutritrack.shared.food.source.BarcodeHit
import com.nutritrack.shared.food.source.FoodDataSource
import com.nutritrack.shared.net.RemoteException
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

/**
 * Barcode lookup: the phone first (the user's own products added from the label → `food_barcode` of FDC Branded →
 * `off_product`), then our server (online mode only; its answer is stored on the phone), then not found. This
 * class asks no other host. When our server is not there, the caller may go on to Open Food Facts
 * (`direct/DirectLookup`, through `ScanLookup.direct`). A typed 8-digit code is tried as EAN-8 and then as UPC-E
 * expanded to UPC-A.
 *
 * @param remote       null: this build has no server
 * @param offlineOnly  the mode, read for every lookup
 * @param recheckAfter how long a barcode the server does not know is not asked again
 */
class BarcodeLookupService(
    private val local: FoodDataSource,
    private val remote: FoodDataSource?,
    private val requests: OffProductRepository,
    private val clock: Clock,
    private val offlineOnly: () -> Boolean = { false },
    private val recheckAfter: Duration = RECHECK_AFTER,
) {
    sealed interface Result {
        val gtin: String
    }

    data class FoundFood(override val gtin: String, val food: FoodItem) : Result
    data class FoundOff(override val gtin: String, val product: OffProduct) : Result

    /** A product the user added from its label (food.source = user). */
    data class FoundUserProduct(override val gtin: String, val food: FoodItem) : Result

    /**
     * @param serverDown with [NotFoundReason.UNREACHABLE]: our server is not there (no connection to it, a timeout,
     *                   a 5xx answer), as opposed to a server that answered with a refusal
     */
    data class NotFound(
        override val gtin: String,
        val reason: NotFoundReason = NotFoundReason.NOT_FOUND,
        val serverDown: Boolean = false,
    ) : Result

    /** Why a code was not found, for the scanner's not-found, unreachable and offline-only states. */
    enum class NotFoundReason {
        /** Not on the phone, and our server knows no product for it (or said so recently). */
        NOT_FOUND,

        /** Not on the phone, and the server is not asked: offline-only mode (or a build without a server). */
        OFFLINE_ONLY,

        /** Not on the phone, and the server gave no answer (no connection, busy, or its own lookup failed). */
        UNREACHABLE,

        /** Not on the phone, and the server no longer supports this version of the app: it was not asked. */
        UPDATE_REQUIRED,
    }

    /**
     * @param barcode digits as typed; leading zeros do not matter
     * @param beforeServer called right before our server is asked (not when the phone has the product, nor in
     * offline-only mode): the scanner's notice about the network lookup
     */
    suspend fun lookup(barcode: String, beforeServer: () -> Unit = {}): Result {
        val candidates = Gtin.candidates(barcode)
        require(candidates.isNotEmpty()) { "Not a barcode: $barcode" }
        val typed = barcode.trim().replace(" ", "").replace("-", "")
        // The server takes the digits as typed (8 or 12 to 14 of them) and tries EAN-8 and UPC-E itself.
        return lookup(barcode, exact = false, candidates[0], beforeServer) {
            if (SERVER_DIGITS.matches(typed)) it.barcode(typed, exact = false) else it.barcode(candidates[0], exact = true)
        }
    }

    /** A decoded symbol, already normalized (UPC-E expanded): exactly this GTIN. [beforeServer]: as in [lookup]. */
    suspend fun lookupGtin(normalizedGtin: String, beforeServer: () -> Unit = {}): Result =
        lookup(normalizedGtin, exact = true, normalizedGtin, beforeServer) { it.barcode(normalizedGtin, exact = true) }

    private suspend fun lookup(
        code: String,
        exact: Boolean,
        gtin: String,
        beforeServer: () -> Unit,
        ask: suspend (FoodDataSource) -> FoodDataSource.Found?,
    ): Result {
        local.barcode(code, exact)?.let {
            requests.recordRequest(it.gtin)
            return result(it)
        }
        val unknownSince = requests.recordRequest(gtin)
        val server = remote
        if (server == null || offlineOnly()) return NotFound(gtin, NotFoundReason.OFFLINE_ONLY)
        if (unknownSince != null && unknownSince + recheckAfter > clock.now()) return NotFound(gtin) // asked recently
        return try {
            beforeServer()
            val found = ask(server)
            if (found == null) {
                requests.markServerUnknown(gtin)
                NotFound(gtin)
            } else {
                result(found)
            }
        } catch (e: RemoteException) {
            // The user can still add the product from its label.
            val reason = when (e.reason) {
                RemoteException.Reason.OFFLINE_ONLY -> NotFoundReason.OFFLINE_ONLY
                RemoteException.Reason.UPDATE_REQUIRED -> NotFoundReason.UPDATE_REQUIRED
                else -> NotFoundReason.UNREACHABLE
            }
            NotFound(gtin, reason, serverDown = reason == NotFoundReason.UNREACHABLE && e.serverDown)
        }
    }

    private fun result(found: FoodDataSource.Found): Result = when (val hit = found.hit) {
        is BarcodeHit.Reference -> FoundFood(found.gtin, hit.food)
        is BarcodeHit.UserProduct -> FoundUserProduct(found.gtin, hit.food)
        is BarcodeHit.Off -> FoundOff(found.gtin, hit.product)
    }

    companion object {
        /** The server's data changes weekly at most; a day keeps repeated scans of an unknown product off the network. */
        val RECHECK_AFTER = 24.hours

        private val SERVER_DIGITS = Regex("\\d{8}|\\d{12,14}")
    }
}
